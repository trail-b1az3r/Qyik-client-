package com.qyik.vision.lod;

import com.qyik.vision.QyikVision;
import com.qyik.vision.config.VisionConfig;
import com.qyik.vision.util.MathUtil;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Manages all LOD regions for the current world.
 * Coordinates background LOD generation, distance-based LOD level selection,
 * and region loading/unloading.
 */
public class LODWorld {

    private final VisionConfig config;

    /** All loaded regions, keyed by packed (regionX, regionZ). */
    private final ConcurrentHashMap<Long, LODRegion> regions;

    /** Thread pool for background LOD generation and I/O. */
    private final ExecutorService generationPool;

    /** Scheduled executor for periodic saves. */
    private final ScheduledExecutorService saveScheduler;

    /** Path to the LOD data directory for this world. */
    private Path dataDirectory;

    /** Current dimension identifier. */
    private String dimensionId;

    /** Camera position for LOD level calculations. */
    private volatile double cameraX, cameraY, cameraZ;

    /** Whether this world manager is active. */
    private final AtomicBoolean active;

    /** Pending generation tasks to avoid duplicate work. */
    private final ConcurrentHashMap<Long, Future<?>> pendingTasks;

    public LODWorld(VisionConfig config) {
        this.config = config;
        this.regions = new ConcurrentHashMap<>(256);
        this.pendingTasks = new ConcurrentHashMap<>();
        this.active = new AtomicBoolean(true);

        int threads = config.getGenerationThreads();
        this.generationPool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "QyikVision-LODGen");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY + 1);
            return t;
        });

        this.saveScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "QyikVision-Save");
            t.setDaemon(true);
            return t;
        });

        // Auto-save every 60 seconds
        saveScheduler.scheduleAtFixedRate(this::saveAllDirty, 60, 60, TimeUnit.SECONDS);
    }

    /**
     * Set the world data directory and dimension.
     * Called when joining a world or changing dimensions.
     *
     * @param baseDirectory Base LOD cache directory (e.g., ~/.minecraft/qyik-vision/)
     * @param worldName     World/server identifier
     * @param dimensionId   Dimension ID (e.g., "minecraft:overworld")
     */
    public void setWorld(Path baseDirectory, String worldName, String dimensionId) {
        // Save current data before switching
        if (this.dataDirectory != null) {
            saveAllDirty();
        }

        this.dimensionId = dimensionId;
        String dimFolder = dimensionId.replace(':', '_').replace('/', '_');
        this.dataDirectory = baseDirectory.resolve(worldName).resolve(dimFolder);

        // Clear existing regions
        regions.clear();
        pendingTasks.clear();

        QyikVision.LOGGER.info("[QyikVision] World set: {} / {} -> {}", worldName, dimensionId, dataDirectory);
    }

    /**
     * Update camera position for LOD level calculations.
     */
    public void updateCameraPosition(double x, double y, double z) {
        this.cameraX = x;
        this.cameraY = y;
        this.cameraZ = z;
    }

    /**
     * Get the appropriate LOD level for a chunk at the given position.
     *
     * @param chunkX Chunk X coordinate
     * @param chunkZ Chunk Z coordinate
     * @return The LOD level appropriate for the distance from camera
     */
    public LODLevel getLevelForChunk(int chunkX, int chunkZ) {
        double blockX = MathUtil.chunkToBlockCenter(chunkX);
        double blockZ = MathUtil.chunkToBlockCenter(chunkZ);
        double dist = Math.sqrt(MathUtil.horizontalDistanceSquared(cameraX, cameraZ, blockX, blockZ));
        return LODLevel.forDistance(dist, config.getLodRenderDistanceBlocks());
    }

    /**
     * Get or create the region at the given region coordinates.
     */
    public LODRegion getOrCreateRegion(int regionX, int regionZ) {
        long key = MathUtil.packLong(regionX, regionZ);
        return regions.computeIfAbsent(key, k -> {
            LODRegion region = new LODRegion(regionX, regionZ);
            // Try to load from disk in background
            if (dataDirectory != null) {
                region.loadFromDisk(dataDirectory);
            }
            return region;
        });
    }

    /**
     * Get the region at the given coordinates, or null if not loaded.
     */
    public LODRegion getRegion(int regionX, int regionZ) {
        return regions.get(MathUtil.packLong(regionX, regionZ));
    }

    /**
     * Get the LOD chunk at the given chunk coordinates, at the appropriate LOD level.
     */
    public LODChunk getChunk(int chunkX, int chunkZ) {
        int regionX = MathUtil.chunkToRegion(chunkX);
        int regionZ = MathUtil.chunkToRegion(chunkZ);
        LODRegion region = getRegion(regionX, regionZ);
        if (region == null) return null;

        int localX = chunkX & 31;
        int localZ = chunkZ & 31;
        return region.getChunk(localX, localZ);
    }

    /**
     * Submit a chunk for LOD data generation/update.
     * Runs on the background thread pool.
     *
     * @param chunkX       Chunk X coordinate
     * @param chunkZ       Chunk Z coordinate
     * @param heightmap    Full 16x16 heightmap
     * @param colormap     Full 16x16 colormap
     * @param biomeData    Full 16x16 biome data
     * @param lightmap     Full 16x16 light data
     * @param waterLevel   Full 16x16 water level data
     */
    public void submitChunkData(int chunkX, int chunkZ,
                                short[] heightmap, int[] colormap,
                                int[] biomeData, byte[] lightmap,
                                short[] waterLevel) {
        if (!active.get()) return;

        long taskKey = MathUtil.packLong(chunkX, chunkZ);

        // Cancel existing task for this chunk if any
        Future<?> existing = pendingTasks.get(taskKey);
        if (existing != null && !existing.isDone()) {
            existing.cancel(false);
        }

        Future<?> task = generationPool.submit(() -> {
            try {
                processChunkData(chunkX, chunkZ, heightmap, colormap, biomeData, lightmap, waterLevel);
            } catch (Exception e) {
                QyikVision.LOGGER.error("[QyikVision] Error processing chunk ({}, {})", chunkX, chunkZ, e);
            } finally {
                pendingTasks.remove(taskKey);
            }
        });

        pendingTasks.put(taskKey, task);
    }

    private void processChunkData(int chunkX, int chunkZ,
                                  short[] heightmap, int[] colormap,
                                  int[] biomeData, byte[] lightmap,
                                  short[] waterLevel) {
        int regionX = MathUtil.chunkToRegion(chunkX);
        int regionZ = MathUtil.chunkToRegion(chunkZ);
        int localX = chunkX & 31;
        int localZ = chunkZ & 31;

        LODRegion region = getOrCreateRegion(regionX, regionZ);

        // Build LOD chunk at the appropriate detail level
        LODLevel level = getLevelForChunk(chunkX, chunkZ);
        LODChunk lodChunk = new LODChunk(chunkX, chunkZ, level);
        lodChunk.buildFromFullChunk(heightmap, colormap, biomeData, lightmap, waterLevel);

        region.putChunk(localX, localZ, lodChunk);
    }

    /**
     * Get all LOD chunks that should be rendered, sorted by distance.
     * Only returns chunks within the LOD render distance and outside vanilla render distance.
     *
     * @param vanillaRenderDistChunks Vanilla render distance in chunks
     * @return List of LOD chunks to render
     */
    public List<LODChunk> getVisibleChunks(int vanillaRenderDistChunks) {
        List<LODChunk> visible = new ArrayList<>();
        int lodDistChunks = config.getLodRenderDistance();
        int camChunkX = MathUtil.blockToChunk((int) cameraX);
        int camChunkZ = MathUtil.blockToChunk((int) cameraZ);

        for (LODRegion region : regions.values()) {
            region.forEachChunk((localX, localZ, chunk) -> {
                if (!chunk.isPopulated()) return;

                int chunkX = region.getRegionX() * 32 + localX;
                int chunkZ = region.getRegionZ() * 32 + localZ;
                int dx = chunkX - camChunkX;
                int dz = chunkZ - camChunkZ;
                int distSq = dx * dx + dz * dz;

                // Only render between vanilla distance and LOD distance
                int vanDistSq = vanillaRenderDistChunks * vanillaRenderDistChunks;
                int lodDistSq = lodDistChunks * lodDistChunks;

                if (distSq > vanDistSq && distSq <= lodDistSq) {
                    chunk.touch();
                    visible.add(chunk);
                }
            });
        }

        return visible;
    }

    /**
     * Unload regions that are too far from the camera to save memory.
     */
    public void unloadDistantRegions() {
        int maxRegionDist = (config.getLodRenderDistance() / 32) + 2;
        int camRegionX = MathUtil.chunkToRegion(MathUtil.blockToChunk((int) cameraX));
        int camRegionZ = MathUtil.chunkToRegion(MathUtil.blockToChunk((int) cameraZ));

        List<Long> toRemove = new ArrayList<>();
        regions.forEach((key, region) -> {
            int dx = region.getRegionX() - camRegionX;
            int dz = region.getRegionZ() - camRegionZ;
            if (dx * dx + dz * dz > maxRegionDist * maxRegionDist) {
                // Save before unloading
                if (region.isDirty() && dataDirectory != null) {
                    region.saveToDisk(dataDirectory);
                }
                toRemove.add(key);
            }
        });

        for (Long key : toRemove) {
            regions.remove(key);
        }

        if (!toRemove.isEmpty()) {
            QyikVision.LOGGER.debug("[QyikVision] Unloaded {} distant regions", toRemove.size());
        }
    }

    /**
     * Save all dirty regions to disk.
     */
    public void saveAllDirty() {
        if (dataDirectory == null) return;

        int saved = 0;
        for (LODRegion region : regions.values()) {
            if (region.isDirty()) {
                if (region.saveToDisk(dataDirectory)) {
                    saved++;
                }
            }
        }

        if (saved > 0) {
            QyikVision.LOGGER.debug("[QyikVision] Saved {} dirty regions", saved);
        }
    }

    /**
     * Handle dimension change - save current and prepare for new dimension.
     */
    public void onDimensionChange(String newDimensionId) {
        QyikVision.LOGGER.info("[QyikVision] Dimension change: {} -> {}", dimensionId, newDimensionId);
        saveAllDirty();
        regions.clear();
        pendingTasks.values().forEach(f -> f.cancel(false));
        pendingTasks.clear();
        this.dimensionId = newDimensionId;

        if (dataDirectory != null) {
            Path parent = dataDirectory.getParent();
            String dimFolder = newDimensionId.replace(':', '_').replace('/', '_');
            this.dataDirectory = parent.resolve(dimFolder);
        }
    }

    /**
     * Shut down all background threads and save data.
     */
    public void shutdown() {
        active.set(false);
        QyikVision.LOGGER.info("[QyikVision] Shutting down LOD world...");

        // Cancel pending tasks
        pendingTasks.values().forEach(f -> f.cancel(true));
        pendingTasks.clear();

        // Save all data
        saveAllDirty();

        // Shut down thread pools
        generationPool.shutdown();
        saveScheduler.shutdown();
        try {
            if (!generationPool.awaitTermination(5, TimeUnit.SECONDS)) {
                generationPool.shutdownNow();
            }
            if (!saveScheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                saveScheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            generationPool.shutdownNow();
            saveScheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }

        regions.clear();
        QyikVision.LOGGER.info("[QyikVision] LOD world shut down");
    }

    // --- Getters ---

    public double getCameraX() { return cameraX; }
    public double getCameraY() { return cameraY; }
    public double getCameraZ() { return cameraZ; }
    public String getDimensionId() { return dimensionId; }
    public int getRegionCount() { return regions.size(); }
    public Path getDataDirectory() { return dataDirectory; }
}
