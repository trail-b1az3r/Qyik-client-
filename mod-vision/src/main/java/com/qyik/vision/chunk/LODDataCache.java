package com.qyik.vision.chunk;

import com.qyik.vision.QyikVision;
import com.qyik.vision.config.VisionConfig;
import com.qyik.vision.lod.LODRegion;
import com.qyik.vision.util.MathUtil;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Disk cache for LOD data.
 * Stores LOD region files at ~/.minecraft/qyik-vision/<world>/<dimension>/
 * with background save threads and cache size eviction.
 */
public class LODDataCache {

    private final VisionConfig config;
    private final Path baseCacheDir;

    /** Current world's cache directory. */
    private volatile Path worldCacheDir;

    /** Background save scheduler. */
    private final ScheduledExecutorService saveExecutor;

    /** Whether the cache is active. */
    private final AtomicBoolean active;

    /** Tracked total cache size in bytes. */
    private final AtomicLong totalCacheBytes;

    /** Regions pending save. */
    private final ConcurrentLinkedQueue<SaveTask> pendingSaves;

    public LODDataCache(VisionConfig config) {
        this.config = config;
        this.baseCacheDir = getDefaultCacheDir();
        this.active = new AtomicBoolean(true);
        this.totalCacheBytes = new AtomicLong(0);
        this.pendingSaves = new ConcurrentLinkedQueue<>();

        this.saveExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "QyikVision-DiskCache");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });

        // Process pending saves every 5 seconds
        saveExecutor.scheduleAtFixedRate(this::processPendingSaves, 10, 5, TimeUnit.SECONDS);

        // Evict old cache entries every 5 minutes
        saveExecutor.scheduleAtFixedRate(this::evictIfNeeded, 300, 300, TimeUnit.SECONDS);
    }

    /**
     * Set the current world for cache operations.
     *
     * @param worldName   Sanitized world/server name
     * @param dimensionId Dimension identifier
     */
    public void setWorld(String worldName, String dimensionId) {
        String dimFolder = dimensionId.replace(':', '_').replace('/', '_');
        this.worldCacheDir = baseCacheDir.resolve(worldName).resolve(dimFolder);

        try {
            Files.createDirectories(worldCacheDir);
            calculateTotalSize();
        } catch (IOException e) {
            QyikVision.LOGGER.error("[QyikVision] Failed to create cache directory: {}", worldCacheDir, e);
        }
    }

    /**
     * Get the cache directory for the current world.
     */
    public Path getWorldCacheDir() {
        return worldCacheDir;
    }

    /**
     * Schedule a region for background save.
     */
    public void scheduleSave(LODRegion region) {
        if (!active.get() || worldCacheDir == null) return;
        pendingSaves.offer(new SaveTask(region, worldCacheDir));
    }

    /**
     * Load a region from disk cache.
     *
     * @param regionX Region X coordinate
     * @param regionZ Region Z coordinate
     * @return The loaded region, or null if not cached
     */
    public LODRegion loadRegion(int regionX, int regionZ) {
        if (worldCacheDir == null) return null;

        LODRegion region = new LODRegion(regionX, regionZ);
        if (region.loadFromDisk(worldCacheDir)) {
            return region;
        }
        return null;
    }

    /**
     * Check if a region exists on disk.
     */
    public boolean hasRegion(int regionX, int regionZ) {
        if (worldCacheDir == null) return false;
        String fileName = "r." + regionX + "." + regionZ + LODRegion.FILE_EXTENSION;
        return Files.exists(worldCacheDir.resolve(fileName));
    }

    /**
     * Get the total cache size in megabytes.
     */
    public long getCacheSizeMB() {
        return totalCacheBytes.get() / (1024 * 1024);
    }

    /**
     * Force save all pending regions immediately (blocking).
     */
    public void flushAll() {
        processPendingSaves();
    }

    /**
     * Shut down the cache system.
     */
    public void shutdown() {
        active.set(false);
        processPendingSaves(); // Final flush
        saveExecutor.shutdown();
        try {
            if (!saveExecutor.awaitTermination(10, TimeUnit.SECONDS)) {
                saveExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            saveExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
        QyikVision.LOGGER.info("[QyikVision] Disk cache shut down. Total size: {} MB", getCacheSizeMB());
    }

    // --- Internal ---

    private void processPendingSaves() {
        SaveTask task;
        int saved = 0;
        while ((task = pendingSaves.poll()) != null) {
            if (task.region.isDirty()) {
                task.region.saveToDisk(task.directory);
                saved++;
            }
        }
        if (saved > 0) {
            QyikVision.LOGGER.debug("[QyikVision] Disk cache: saved {} regions", saved);
            calculateTotalSize();
        }
    }

    private void evictIfNeeded() {
        long maxBytes = (long) config.getDiskCacheSizeMB() * 1024 * 1024;
        if (totalCacheBytes.get() <= maxBytes) return;

        QyikVision.LOGGER.info("[QyikVision] Cache eviction: {} MB / {} MB limit",
            getCacheSizeMB(), config.getDiskCacheSizeMB());

        try {
            // Collect all .qvision files with their sizes and modification times
            List<FileInfo> files = new ArrayList<>();
            if (baseCacheDir != null && Files.exists(baseCacheDir)) {
                Files.walkFileTree(baseCacheDir, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                        if (file.toString().endsWith(LODRegion.FILE_EXTENSION)) {
                            files.add(new FileInfo(file, attrs.size(), attrs.lastModifiedTime().toMillis()));
                        }
                        return FileVisitResult.CONTINUE;
                    }
                });
            }

            // Sort by last modified time (oldest first) for eviction
            files.sort(Comparator.comparingLong(f -> f.lastModified));

            long currentSize = totalCacheBytes.get();
            long targetSize = (long) (maxBytes * 0.8); // Evict down to 80% of limit
            int deleted = 0;

            for (FileInfo file : files) {
                if (currentSize <= targetSize) break;
                try {
                    Files.deleteIfExists(file.path);
                    currentSize -= file.size;
                    deleted++;
                } catch (IOException e) {
                    QyikVision.LOGGER.warn("[QyikVision] Failed to evict cache file: {}", file.path);
                }
            }

            totalCacheBytes.set(Math.max(0, currentSize));
            QyikVision.LOGGER.info("[QyikVision] Evicted {} files, new size: {} MB", deleted, getCacheSizeMB());

        } catch (IOException e) {
            QyikVision.LOGGER.error("[QyikVision] Cache eviction failed", e);
        }
    }

    private void calculateTotalSize() {
        if (baseCacheDir == null || !Files.exists(baseCacheDir)) {
            totalCacheBytes.set(0);
            return;
        }

        try {
            final AtomicLong size = new AtomicLong(0);
            Files.walkFileTree(baseCacheDir, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (file.toString().endsWith(LODRegion.FILE_EXTENSION)) {
                        size.addAndGet(attrs.size());
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
            totalCacheBytes.set(size.get());
        } catch (IOException e) {
            QyikVision.LOGGER.warn("[QyikVision] Failed to calculate cache size", e);
        }
    }

    private static Path getDefaultCacheDir() {
        // Use Minecraft's game directory / qyik-vision
        String gameDir = System.getProperty("user.home");
        return Path.of(gameDir, ".minecraft", "qyik-vision");
    }

    private record SaveTask(LODRegion region, Path directory) {}
    private record FileInfo(Path path, long size, long lastModified) {}
}
