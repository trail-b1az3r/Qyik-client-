package com.qyik.optimize.chunk;

import com.qyik.optimize.QyikOptimize;
import com.qyik.optimize.config.OptimizeConfig;
import net.minecraft.util.math.ChunkPos;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * LRU chunk data cache with memory bounds and movement-based preloading.
 *
 * Optimization technique:
 *   When chunks are unloaded (player moves away), their data is discarded.
 *   If the player returns, the chunk must be fully re-loaded from disk and re-meshed.
 *   This cache retains recently-used chunk data in memory so returning to an area
 *   is nearly instant.
 *
 *   Additionally, it predicts the player's movement direction and preloads chunks
 *   ahead of the player to eliminate loading pauses.
 */
public class ChunkCache {

    private final OptimizeConfig config;

    /**
     * Cached chunk data entry.
     */
    public static class CacheEntry {
        public final ChunkPos pos;
        public final byte[] blockData;       // compressed block state data
        public final byte[] lightData;       // compressed light data
        public final long cachedAtMs;
        public final int estimatedSizeBytes;

        // LRU tracking
        volatile long lastAccessMs;

        public CacheEntry(ChunkPos pos, byte[] blockData, byte[] lightData) {
            this.pos = pos;
            this.blockData = blockData;
            this.lightData = lightData;
            this.cachedAtMs = System.currentTimeMillis();
            this.lastAccessMs = this.cachedAtMs;
            this.estimatedSizeBytes = (blockData != null ? blockData.length : 0)
                                    + (lightData != null ? lightData.length : 0)
                                    + 64; // object overhead
        }
    }

    // Main cache storage
    private final Map<ChunkPos, CacheEntry> cache = new ConcurrentHashMap<>();

    // LRU eviction tracking - ordered by last access time
    private final LinkedList<ChunkPos> accessOrder = new LinkedList<>();
    private final ReentrantReadWriteLock orderLock = new ReentrantReadWriteLock();

    // Memory tracking
    private volatile long currentMemoryBytes = 0;
    private long memoryLimitBytes;

    // Movement prediction for preloading
    private double lastPlayerX, lastPlayerZ;
    private double velocityX, velocityZ;
    private double smoothedVelX, smoothedVelZ; // exponential moving average

    // Stats
    private long cacheHits = 0;
    private long cacheMisses = 0;

    public ChunkCache(OptimizeConfig config) {
        this.config = config;
        this.memoryLimitBytes = config.getChunkCacheMemoryLimitMb() * 1024L * 1024L;
    }

    /**
     * Store chunk data in the cache.
     * Evicts oldest entries if memory limit is exceeded.
     */
    public void put(ChunkPos pos, byte[] blockData, byte[] lightData) {
        CacheEntry entry = new CacheEntry(pos, blockData, lightData);

        // Remove existing entry if present
        CacheEntry old = cache.put(pos, entry);
        if (old != null) {
            currentMemoryBytes -= old.estimatedSizeBytes;
        }
        currentMemoryBytes += entry.estimatedSizeBytes;

        // Update LRU order
        orderLock.writeLock().lock();
        try {
            accessOrder.remove(pos);
            accessOrder.addLast(pos);
        } finally {
            orderLock.writeLock().unlock();
        }

        // Evict if over limits
        evictIfNeeded();
    }

    /**
     * Retrieve cached chunk data.
     * Returns null on cache miss.
     */
    public CacheEntry get(ChunkPos pos) {
        CacheEntry entry = cache.get(pos);
        if (entry == null) {
            cacheMisses++;
            return null;
        }

        // Update last access for LRU
        entry.lastAccessMs = System.currentTimeMillis();
        cacheHits++;

        // Move to end of LRU list
        orderLock.writeLock().lock();
        try {
            accessOrder.remove(pos);
            accessOrder.addLast(pos);
        } finally {
            orderLock.writeLock().unlock();
        }

        return entry;
    }

    /**
     * Check if a chunk is in the cache.
     */
    public boolean contains(ChunkPos pos) {
        return cache.containsKey(pos);
    }

    /**
     * Remove a specific chunk from the cache.
     */
    public void remove(ChunkPos pos) {
        CacheEntry removed = cache.remove(pos);
        if (removed != null) {
            currentMemoryBytes -= removed.estimatedSizeBytes;
            orderLock.writeLock().lock();
            try {
                accessOrder.remove(pos);
            } finally {
                orderLock.writeLock().unlock();
            }
        }
    }

    /**
     * Evict least-recently-used entries until within limits.
     */
    private void evictIfNeeded() {
        int maxSize = config.getChunkCacheSize();

        while (cache.size() > maxSize || currentMemoryBytes > memoryLimitBytes) {
            ChunkPos evictPos = null;

            orderLock.writeLock().lock();
            try {
                if (!accessOrder.isEmpty()) {
                    evictPos = accessOrder.removeFirst();
                }
            } finally {
                orderLock.writeLock().unlock();
            }

            if (evictPos == null) break;

            CacheEntry evicted = cache.remove(evictPos);
            if (evicted != null) {
                currentMemoryBytes -= evicted.estimatedSizeBytes;
            }
        }
    }

    /**
     * Update movement prediction based on current player position and velocity.
     * Uses exponential moving average for smooth prediction.
     */
    public void updateMovementPrediction(double playerX, double playerZ,
                                          double velX, double velZ) {
        this.velocityX = velX;
        this.velocityZ = velZ;

        // Exponential moving average (alpha = 0.3)
        smoothedVelX = smoothedVelX * 0.7 + velX * 0.3;
        smoothedVelZ = smoothedVelZ * 0.7 + velZ * 0.3;

        lastPlayerX = playerX;
        lastPlayerZ = playerZ;

        // Preload chunks in predicted movement direction
        if (config.isChunkPreloadEnabled()) {
            preloadAhead();
        }
    }

    /**
     * Preload chunks in the predicted movement direction.
     * Requests loads for chunks the player is likely to enter soon.
     */
    private void preloadAhead() {
        // Only preload if moving at meaningful speed
        double speed = Math.sqrt(smoothedVelX * smoothedVelX + smoothedVelZ * smoothedVelZ);
        if (speed < 0.05) return; // Essentially stationary

        // Normalize direction
        double dirX = smoothedVelX / speed;
        double dirZ = smoothedVelZ / speed;

        int aheadChunks = config.getChunkPreloadAhead();
        AsyncChunkLoader loader = QyikOptimize.getInstance().getAsyncChunkLoader();

        for (int i = 1; i <= aheadChunks; i++) {
            // Predict position i chunks ahead
            double predX = lastPlayerX + dirX * i * 16;
            double predZ = lastPlayerZ + dirZ * i * 16;
            ChunkPos chunkPos = new ChunkPos((int)Math.floor(predX) >> 4,
                                              (int)Math.floor(predZ) >> 4);

            // Also preload neighbors of predicted chunks
            if (!contains(chunkPos)) {
                loader.requestChunkLoad(chunkPos, false);
            }
            // Adjacent chunks (fan out slightly)
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    ChunkPos adj = new ChunkPos(chunkPos.x + dx, chunkPos.z + dz);
                    if (!contains(adj)) {
                        loader.requestChunkLoad(adj, false);
                    }
                }
            }
        }
    }

    /**
     * Clear the entire cache.
     */
    public void clear() {
        cache.clear();
        orderLock.writeLock().lock();
        try {
            accessOrder.clear();
        } finally {
            orderLock.writeLock().unlock();
        }
        currentMemoryBytes = 0;
        cacheHits = 0;
        cacheMisses = 0;
    }

    // --- Stats ---

    public int size() {
        return cache.size();
    }

    public long getCurrentMemoryBytes() {
        return currentMemoryBytes;
    }

    public double getCurrentMemoryMb() {
        return currentMemoryBytes / (1024.0 * 1024.0);
    }

    public double getHitRate() {
        long total = cacheHits + cacheMisses;
        if (total == 0) return 0.0;
        return (double) cacheHits / total;
    }

    public long getCacheHits() { return cacheHits; }
    public long getCacheMisses() { return cacheMisses; }
}
