package com.qyik.optimize;

import com.qyik.optimize.chunk.AsyncChunkLoader;
import com.qyik.optimize.chunk.ChunkCache;
import com.qyik.optimize.config.OptimizeConfig;
import com.qyik.optimize.entity.EntityCuller;
import com.qyik.optimize.render.ChunkMeshBuilder;
import com.qyik.optimize.render.LODManager;
import com.qyik.optimize.render.OcclusionCuller;
import com.qyik.optimize.render.RenderBatcher;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * QyikOptimize - A Sodium-like Fabric optimization mod for Minecraft.
 *
 * Aggressively optimizes rendering, chunk loading, and entity processing
 * through mixins and custom rendering pipelines.
 *
 * Key optimizations:
 *  - Greedy meshing to reduce vertex count by 60-80%
 *  - BFS occlusion culling to skip hidden chunks
 *  - Level-of-detail rendering for distant geometry
 *  - Async chunk loading with priority queue
 *  - Entity culling and tick-rate reduction
 *  - Batched render calls to minimize GPU state changes
 *  - Deferred lighting with batch recalculation
 */
public class QyikOptimize implements ClientModInitializer {

    public static final String MOD_ID = "qyik-optimize";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static QyikOptimize instance;

    private OptimizeConfig config;
    private ChunkMeshBuilder chunkMeshBuilder;
    private OcclusionCuller occlusionCuller;
    private RenderBatcher renderBatcher;
    private LODManager lodManager;
    private AsyncChunkLoader asyncChunkLoader;
    private ChunkCache chunkCache;
    private EntityCuller entityCuller;

    // Performance counters (reset each second)
    private long frameTimeAccumulator = 0;
    private int frameCount = 0;
    private long lastStatsTime = 0;
    private double averageFrameTimeMs = 0.0;
    private int chunksRendered = 0;
    private int chunksCulled = 0;
    private int entitiesRendered = 0;
    private int entitiesCulled = 0;

    @Override
    public void onInitializeClient() {
        instance = this;
        LOGGER.info("[QyikOptimize] Initializing optimization systems...");

        // Load configuration from disk (or create defaults)
        config = OptimizeConfig.load();
        LOGGER.info("[QyikOptimize] Config loaded - preset: {}", config.getPreset());

        // Initialize render optimization subsystems
        chunkMeshBuilder = new ChunkMeshBuilder(config);
        occlusionCuller = new OcclusionCuller(config);
        renderBatcher = new RenderBatcher(config);
        lodManager = new LODManager(config);

        // Initialize chunk subsystems
        asyncChunkLoader = new AsyncChunkLoader(config);
        chunkCache = new ChunkCache(config);

        // Initialize entity subsystems
        entityCuller = new EntityCuller(config);

        // Register tick event for per-tick maintenance
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.world == null) return;

            // Update LOD distances based on camera position
            if (client.player != null) {
                lodManager.updateCameraPosition(
                    client.player.getX(),
                    client.player.getY(),
                    client.player.getZ()
                );
                // Predict movement direction for chunk preloading
                chunkCache.updateMovementPrediction(
                    client.player.getX(),
                    client.player.getZ(),
                    client.player.getVelocity().x,
                    client.player.getVelocity().z
                );
            }

            // Update async chunk loader priorities
            asyncChunkLoader.tick();

            // Periodic stats logging
            long now = System.nanoTime();
            if (now - lastStatsTime >= 1_000_000_000L) {
                if (frameCount > 0) {
                    averageFrameTimeMs = (frameTimeAccumulator / (double) frameCount) / 1_000_000.0;
                }
                if (config.isDebugOverlay()) {
                    LOGGER.debug("[QyikOptimize] avg frame: {}ms | chunks: {}/{} rendered/culled | entities: {}/{} rendered/culled",
                        String.format("%.2f", averageFrameTimeMs), chunksRendered, chunksCulled, entitiesRendered, entitiesCulled);
                }
                frameTimeAccumulator = 0;
                frameCount = 0;
                chunksRendered = 0;
                chunksCulled = 0;
                entitiesRendered = 0;
                entitiesCulled = 0;
                lastStatsTime = now;
            }
        });

        // Register world render events for timing and batching
        WorldRenderEvents.START.register(context -> {
            long frameStart = System.nanoTime();
            renderBatcher.beginFrame();
            // Store frame start time in thread-local for END event
            FRAME_START_NANOS.set(frameStart);
        });

        WorldRenderEvents.END.register(context -> {
            renderBatcher.endFrame();
            Long start = FRAME_START_NANOS.get();
            if (start != null) {
                frameTimeAccumulator += (System.nanoTime() - start);
                frameCount++;
            }
        });

        LOGGER.info("[QyikOptimize] All systems initialized. Rendering optimizations active.");
    }

    private static final ThreadLocal<Long> FRAME_START_NANOS = new ThreadLocal<>();

    // --- Accessors for mixin classes ---

    public static QyikOptimize getInstance() {
        return instance;
    }

    public OptimizeConfig getConfig() {
        return config;
    }

    public ChunkMeshBuilder getChunkMeshBuilder() {
        return chunkMeshBuilder;
    }

    public OcclusionCuller getOcclusionCuller() {
        return occlusionCuller;
    }

    public RenderBatcher getRenderBatcher() {
        return renderBatcher;
    }

    public LODManager getLodManager() {
        return lodManager;
    }

    public AsyncChunkLoader getAsyncChunkLoader() {
        return asyncChunkLoader;
    }

    public ChunkCache getChunkCache() {
        return chunkCache;
    }

    public EntityCuller getEntityCuller() {
        return entityCuller;
    }

    // --- Stats mutators for mixins ---

    public void addChunksRendered(int count) {
        chunksRendered += count;
    }

    public void addChunksCulled(int count) {
        chunksCulled += count;
    }

    public void addEntitiesRendered(int count) {
        entitiesRendered += count;
    }

    public void addEntitiesCulled(int count) {
        entitiesCulled += count;
    }

    public void shutdown() {
        LOGGER.info("[QyikOptimize] Shutting down...");
        asyncChunkLoader.shutdown();
        chunkCache.clear();
        config.save();
    }
}
