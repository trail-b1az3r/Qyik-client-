package com.qyik.vision;

import com.qyik.vision.config.VisionConfig;
import com.qyik.vision.lod.LODWorld;
import com.qyik.vision.render.LODRenderer;
import com.qyik.vision.render.LODShaderProgram;
import com.qyik.vision.chunk.LODDataCache;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * Qyik 20:20 Vision - a client-side Fabric LOD mod for beautiful distant terrain rendering.
 * Renders simplified terrain beyond vanilla render distance up to 512 chunks away
 * with atmospheric scattering, biome color blending, and smooth LOD transitions.
 */
public class QyikVision implements ClientModInitializer {

    public static final String MOD_ID = "qyik-vision";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static QyikVision instance;

    private VisionConfig config;
    private LODWorld lodWorld;
    private LODRenderer lodRenderer;
    private LODShaderProgram shaderProgram;
    private LODDataCache dataCache;

    private boolean initialized = false;
    private int tickCounter = 0;

    /** Ticks between LOD world updates (region load/unload checks). */
    private static final int LOD_UPDATE_INTERVAL = 20;

    @Override
    public void onInitializeClient() {
        instance = this;
        LOGGER.info("[Qyik Vision] Initializing 20:20 Vision LOD system...");

        // Load configuration
        config = VisionConfig.load();
        config.save();

        // Initialize disk cache
        dataCache = new LODDataCache(config);

        // Initialize LOD world (manages regions, chunk data, background threads)
        lodWorld = new LODWorld(config);

        // Initialize renderer (VBOs, shader compilation deferred until GL context ready)
        lodRenderer = new LODRenderer(config, lodWorld);

        // Register client tick event - periodic LOD world updates
        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);

        // Register world render event - draw LOD terrain after vanilla chunks
        WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> {
            if (!initialized) {
                // First render pass: compile shaders, allocate GPU resources
                initializeRendering();
            }
            lodRenderer.render(context);
        });

        // Register world render event for start - update camera position
        WorldRenderEvents.START.register(context -> {
            if (initialized) {
                lodRenderer.updateCamera(context);
            }
        });

        // Register disconnect event - save LOD data when leaving server/world
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            LOGGER.info("[Qyik Vision] Client disconnecting, saving LOD data...");
            if (lodWorld != null) {
                lodWorld.saveAllDirty();
            }
        });

        // Register chunk load event - extract LOD data from newly loaded chunks
        ClientChunkEvents.CHUNK_LOAD.register((world, chunk) -> {
            if (lodWorld != null) {
                try {
                    var extractor = new com.qyik.vision.chunk.ChunkDataExtractor(lodWorld);
                    extractor.extractChunkData(world, chunk);
                } catch (Exception e) {
                    LOGGER.error("[Qyik Vision] Failed to extract chunk data at ({}, {})",
                        chunk.getPos().x, chunk.getPos().z, e);
                }
            }
        });

        LOGGER.info("[Qyik Vision] LOD system initialized. Render distance: {} chunks (max {})",
                config.getLodRenderDistance(), config.getMaxLodRenderDistance());
    }

    private void initializeRendering() {
        try {
            shaderProgram = new LODShaderProgram();
            shaderProgram.compile();
            lodRenderer.setShaderProgram(shaderProgram);
            initialized = true;
            LOGGER.info("[Qyik Vision] Rendering pipeline initialized successfully.");
        } catch (Exception e) {
            LOGGER.error("[Qyik Vision] Failed to initialize rendering pipeline", e);
        }
    }

    private void onClientTick(MinecraftClient client) {
        if (client.world == null || client.player == null) {
            return;
        }

        tickCounter++;

        // Update LOD world periodically (check for new regions to load/unload)
        if (tickCounter % LOD_UPDATE_INTERVAL == 0) {
            double playerX = client.player.getX();
            double playerY = client.player.getY();
            double playerZ = client.player.getZ();
            lodWorld.updateCameraPosition(playerX, playerY, playerZ);
            lodWorld.unloadDistantRegions();
        }
    }

    /**
     * Called when the client world changes (dimension switch, server join/leave).
     * Triggers LOD world swap and cache flush.
     */
    public void onWorldChanged(String dimensionId) {
        LOGGER.info("[Qyik Vision] World changed to: {}", dimensionId);

        // Set up the LOD world for the new dimension
        Path cacheBase = FabricLoader.getInstance().getGameDir().resolve("qyik-vision");
        MinecraftClient client = MinecraftClient.getInstance();
        String worldName = client.isInSingleplayer() ? "singleplayer" : "multiplayer";
        if (client.getCurrentServerEntry() != null) {
            worldName = client.getCurrentServerEntry().address
                .replace(':', '_').replace('/', '_');
        }
        lodWorld.setWorld(cacheBase, worldName, dimensionId);
        dataCache.setWorld(worldName, dimensionId);

        if (lodRenderer != null) {
            lodRenderer.invalidateAll();
        }
    }

    public void shutdown() {
        LOGGER.info("[Qyik Vision] Shutting down LOD system...");
        if (lodWorld != null) {
            lodWorld.shutdown();
        }
        if (lodRenderer != null) {
            lodRenderer.cleanup();
        }
        if (shaderProgram != null) {
            shaderProgram.cleanup();
        }
        if (dataCache != null) {
            dataCache.shutdown();
        }
        initialized = false;
    }

    public static QyikVision getInstance() {
        return instance;
    }

    public VisionConfig getConfig() {
        return config;
    }

    public LODWorld getLodWorld() {
        return lodWorld;
    }

    public LODRenderer getLodRenderer() {
        return lodRenderer;
    }

    public LODDataCache getDataCache() {
        return dataCache;
    }

    public boolean isInitialized() {
        return initialized;
    }
}
