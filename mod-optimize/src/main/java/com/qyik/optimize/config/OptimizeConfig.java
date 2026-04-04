package com.qyik.optimize.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.qyik.optimize.QyikOptimize;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Configuration for all QyikOptimize subsystems.
 * Supports performance presets and fine-grained toggles.
 * Persisted as JSON in the Fabric config directory.
 */
public class OptimizeConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String CONFIG_FILE = "qyik-optimize.json";

    // --- General ---
    private String preset = "balanced"; // "minimal", "balanced", "aggressive", "ultra"
    private boolean debugOverlay = false;

    // --- Chunk Rendering ---
    private boolean greedyMeshingEnabled = true;
    private boolean faceCullingEnabled = true;
    private boolean occlusionCullingEnabled = true;
    private boolean frustumCullingEnabled = true;

    // --- LOD ---
    private boolean lodEnabled = true;
    private double lodFullDistance = 64.0;       // blocks - full detail
    private double lodHalfDistance = 128.0;      // blocks - half detail (skip every other face)
    private double lodQuarterDistance = 256.0;   // blocks - quarter detail (simplified geometry)
    private double lodMinimalDistance = 512.0;   // blocks - minimal (flat colored quads)
    private boolean lodSmoothTransitions = true;

    // --- Render Batching ---
    private boolean renderBatchingEnabled = true;
    private int maxBatchSize = 65536;            // max vertices per draw call
    private boolean indirectDrawEnabled = true;

    // --- Async Chunk Loading ---
    private boolean asyncChunkLoadingEnabled = true;
    private int chunkLoadThreads = 4;
    private int maxChunkLoadsPerTick = 8;
    private int chunkLoadPriorityRadius = 4;     // chunks within this radius get highest priority

    // --- Chunk Cache ---
    private int chunkCacheSize = 512;            // max cached chunks
    private long chunkCacheMemoryLimitMb = 256;  // memory cap in MB
    private boolean chunkPreloadEnabled = true;
    private int chunkPreloadAhead = 3;           // chunks to preload in movement direction

    // --- Entity Optimization ---
    private boolean entityCullingEnabled = true;
    private double entityRenderDistance = 128.0;
    private double entityBehindCullAngle = 110.0; // degrees from forward direction
    private boolean entityLodEnabled = true;
    private double entityLodSimplifiedDistance = 48.0;
    private boolean entityTickReduction = true;
    private int distantEntityTickInterval = 4;    // tick every Nth tick for distant entities

    // --- Particles ---
    private boolean particleCullingEnabled = true;
    private int maxParticles = 2048;
    private double particleCullDistance = 64.0;
    private boolean particleLodEnabled = true;

    // --- Lighting ---
    private boolean deferredLightingEnabled = true;
    private int lightBatchSize = 256;
    private int maxLightUpdatesPerTick = 512;

    // --- Block Models ---
    private boolean modelCacheEnabled = true;
    private int modelCacheSize = 4096;
    private boolean distantModelSimplification = true;

    /**
     * Load config from disk, or create a default one if none exists.
     */
    public static OptimizeConfig load() {
        Path configDir = FabricLoader.getInstance().getConfigDir();
        Path configPath = configDir.resolve(CONFIG_FILE);

        if (Files.exists(configPath)) {
            try {
                String json = Files.readString(configPath);
                OptimizeConfig config = GSON.fromJson(json, OptimizeConfig.class);
                if (config != null) {
                    QyikOptimize.LOGGER.info("[QyikOptimize] Loaded config from {}", configPath);
                    return config;
                }
            } catch (IOException | com.google.gson.JsonSyntaxException e) {
                QyikOptimize.LOGGER.warn("[QyikOptimize] Failed to load config, using defaults", e);
            }
        }

        // Create default config and save it
        OptimizeConfig config = new OptimizeConfig();
        config.save();
        return config;
    }

    /**
     * Persist current configuration to disk.
     */
    public void save() {
        try {
            Path configDir = FabricLoader.getInstance().getConfigDir();
            Files.createDirectories(configDir);
            Path configPath = configDir.resolve(CONFIG_FILE);
            Files.writeString(configPath, GSON.toJson(this));
            QyikOptimize.LOGGER.info("[QyikOptimize] Config saved to {}", configPath);
        } catch (IOException e) {
            QyikOptimize.LOGGER.error("[QyikOptimize] Failed to save config", e);
        }
    }

    /**
     * Apply a named preset, overriding individual settings.
     */
    public void applyPreset(String presetName) {
        this.preset = presetName;
        switch (presetName.toLowerCase()) {
            case "minimal":
                // Minimal optimizations - maximum compatibility
                greedyMeshingEnabled = false;
                occlusionCullingEnabled = false;
                lodEnabled = false;
                renderBatchingEnabled = true;
                asyncChunkLoadingEnabled = true;
                chunkLoadThreads = 2;
                entityCullingEnabled = true;
                entityRenderDistance = 192.0;
                particleCullingEnabled = false;
                deferredLightingEnabled = false;
                maxParticles = 4096;
                break;

            case "balanced":
                // Good balance of performance and quality
                greedyMeshingEnabled = true;
                occlusionCullingEnabled = true;
                lodEnabled = true;
                lodFullDistance = 64.0;
                lodHalfDistance = 128.0;
                lodQuarterDistance = 256.0;
                lodMinimalDistance = 512.0;
                renderBatchingEnabled = true;
                asyncChunkLoadingEnabled = true;
                chunkLoadThreads = 4;
                entityCullingEnabled = true;
                entityRenderDistance = 128.0;
                particleCullingEnabled = true;
                maxParticles = 2048;
                deferredLightingEnabled = true;
                break;

            case "aggressive":
                // Aggressive optimization for lower-end hardware
                greedyMeshingEnabled = true;
                occlusionCullingEnabled = true;
                lodEnabled = true;
                lodFullDistance = 48.0;
                lodHalfDistance = 96.0;
                lodQuarterDistance = 192.0;
                lodMinimalDistance = 384.0;
                renderBatchingEnabled = true;
                asyncChunkLoadingEnabled = true;
                chunkLoadThreads = 2;
                entityCullingEnabled = true;
                entityRenderDistance = 80.0;
                entityBehindCullAngle = 90.0;
                particleCullingEnabled = true;
                maxParticles = 1024;
                particleCullDistance = 32.0;
                deferredLightingEnabled = true;
                maxLightUpdatesPerTick = 256;
                break;

            case "ultra":
                // Maximum performance, reduced visual quality
                greedyMeshingEnabled = true;
                occlusionCullingEnabled = true;
                lodEnabled = true;
                lodFullDistance = 32.0;
                lodHalfDistance = 64.0;
                lodQuarterDistance = 128.0;
                lodMinimalDistance = 256.0;
                lodSmoothTransitions = false;
                renderBatchingEnabled = true;
                indirectDrawEnabled = true;
                asyncChunkLoadingEnabled = true;
                chunkLoadThreads = 2;
                maxChunkLoadsPerTick = 4;
                entityCullingEnabled = true;
                entityRenderDistance = 48.0;
                entityBehindCullAngle = 80.0;
                entityLodEnabled = true;
                entityLodSimplifiedDistance = 24.0;
                entityTickReduction = true;
                distantEntityTickInterval = 8;
                particleCullingEnabled = true;
                maxParticles = 512;
                particleCullDistance = 24.0;
                deferredLightingEnabled = true;
                maxLightUpdatesPerTick = 128;
                lightBatchSize = 128;
                distantModelSimplification = true;
                break;

            default:
                QyikOptimize.LOGGER.warn("[QyikOptimize] Unknown preset: {}", presetName);
        }
    }

    // --- Getters ---

    public String getPreset() { return preset; }
    public boolean isDebugOverlay() { return debugOverlay; }

    public boolean isGreedyMeshingEnabled() { return greedyMeshingEnabled; }
    public boolean isFaceCullingEnabled() { return faceCullingEnabled; }
    public boolean isOcclusionCullingEnabled() { return occlusionCullingEnabled; }
    public boolean isFrustumCullingEnabled() { return frustumCullingEnabled; }

    public boolean isLodEnabled() { return lodEnabled; }
    public double getLodFullDistance() { return lodFullDistance; }
    public double getLodHalfDistance() { return lodHalfDistance; }
    public double getLodQuarterDistance() { return lodQuarterDistance; }
    public double getLodMinimalDistance() { return lodMinimalDistance; }
    public boolean isLodSmoothTransitions() { return lodSmoothTransitions; }

    public boolean isRenderBatchingEnabled() { return renderBatchingEnabled; }
    public int getMaxBatchSize() { return maxBatchSize; }
    public boolean isIndirectDrawEnabled() { return indirectDrawEnabled; }

    public boolean isAsyncChunkLoadingEnabled() { return asyncChunkLoadingEnabled; }
    public int getChunkLoadThreads() { return chunkLoadThreads; }
    public int getMaxChunkLoadsPerTick() { return maxChunkLoadsPerTick; }
    public int getChunkLoadPriorityRadius() { return chunkLoadPriorityRadius; }

    public int getChunkCacheSize() { return chunkCacheSize; }
    public long getChunkCacheMemoryLimitMb() { return chunkCacheMemoryLimitMb; }
    public boolean isChunkPreloadEnabled() { return chunkPreloadEnabled; }
    public int getChunkPreloadAhead() { return chunkPreloadAhead; }

    public boolean isEntityCullingEnabled() { return entityCullingEnabled; }
    public double getEntityRenderDistance() { return entityRenderDistance; }
    public double getEntityBehindCullAngle() { return entityBehindCullAngle; }
    public boolean isEntityLodEnabled() { return entityLodEnabled; }
    public double getEntityLodSimplifiedDistance() { return entityLodSimplifiedDistance; }
    public boolean isEntityTickReduction() { return entityTickReduction; }
    public int getDistantEntityTickInterval() { return distantEntityTickInterval; }

    public boolean isParticleCullingEnabled() { return particleCullingEnabled; }
    public int getMaxParticles() { return maxParticles; }
    public double getParticleCullDistance() { return particleCullDistance; }
    public boolean isParticleLodEnabled() { return particleLodEnabled; }

    public boolean isDeferredLightingEnabled() { return deferredLightingEnabled; }
    public int getLightBatchSize() { return lightBatchSize; }
    public int getMaxLightUpdatesPerTick() { return maxLightUpdatesPerTick; }

    public boolean isModelCacheEnabled() { return modelCacheEnabled; }
    public int getModelCacheSize() { return modelCacheSize; }
    public boolean isDistantModelSimplification() { return distantModelSimplification; }

    // --- Setters ---

    public void setPreset(String preset) { this.preset = preset; }
    public void setDebugOverlay(boolean debugOverlay) { this.debugOverlay = debugOverlay; }
    public void setGreedyMeshingEnabled(boolean v) { this.greedyMeshingEnabled = v; }
    public void setOcclusionCullingEnabled(boolean v) { this.occlusionCullingEnabled = v; }
    public void setLodEnabled(boolean v) { this.lodEnabled = v; }
    public void setEntityCullingEnabled(boolean v) { this.entityCullingEnabled = v; }
    public void setParticleCullingEnabled(boolean v) { this.particleCullingEnabled = v; }
    public void setDeferredLightingEnabled(boolean v) { this.deferredLightingEnabled = v; }
    public void setChunkLoadThreads(int v) { this.chunkLoadThreads = Math.max(1, Math.min(v, 16)); }
    public void setMaxParticles(int v) { this.maxParticles = Math.max(64, v); }
    public void setEntityRenderDistance(double v) { this.entityRenderDistance = Math.max(16.0, v); }
}
