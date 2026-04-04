package com.qyik.water;

import com.qyik.water.config.WaterConfig;
import com.qyik.water.physics.CollisionDetector;
import com.qyik.water.physics.WaterBodyDetector;
import com.qyik.water.physics.WaveSimulation;
import com.qyik.water.render.CausticRenderer;
import com.qyik.water.render.FoamRenderer;
import com.qyik.water.render.WaterRenderer;
import com.qyik.water.shader.ReflectionRenderer;
import com.qyik.water.shader.WaterShaderManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Qyik Water Physics - A client-side Fabric mod that adds reactive water wave
 * physics with custom shaders. Water responds to player movement, block breaking,
 * entities falling in, and more with realistic wave propagation.
 */
public class QyikWaterPhysics implements ClientModInitializer {

    public static final String MOD_ID = "qyik-water";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static QyikWaterPhysics instance;

    private WaterConfig config;
    private WaveSimulation waveSimulation;
    private WaterBodyDetector waterBodyDetector;
    private CollisionDetector collisionDetector;
    private WaterShaderManager shaderManager;
    private WaterRenderer waterRenderer;
    private FoamRenderer foamRenderer;
    private CausticRenderer causticRenderer;
    private ReflectionRenderer reflectionRenderer;

    private long lastSimulationNano;
    private boolean initialized = false;

    public static QyikWaterPhysics getInstance() {
        return instance;
    }

    @Override
    public void onInitializeClient() {
        instance = this;
        LOGGER.info("Qyik Water Physics initializing...");

        config = WaterConfig.load();

        waveSimulation = new WaveSimulation(config);
        waterBodyDetector = new WaterBodyDetector();
        collisionDetector = new CollisionDetector(waveSimulation, waterBodyDetector);
        shaderManager = new WaterShaderManager(config);
        waterRenderer = new WaterRenderer(waveSimulation, shaderManager, config);
        foamRenderer = new FoamRenderer(waveSimulation, config);
        causticRenderer = new CausticRenderer(waveSimulation, shaderManager, config);
        reflectionRenderer = new ReflectionRenderer(config);

        registerTickEvents();
        registerRenderEvents();
        registerChunkEvents();

        lastSimulationNano = System.nanoTime();
        initialized = true;

        LOGGER.info("Qyik Water Physics initialized successfully.");
    }

    private void registerTickEvents() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.world == null || client.player == null) {
                return;
            }

            if (!initialized) {
                return;
            }

            // Update water body detection on chunk changes
            waterBodyDetector.update(client.world, client.player.getBlockPos(), config.getMaxSimulationDistance());

            // Step wave simulation at configured rate
            long now = System.nanoTime();
            double elapsedSec = (now - lastSimulationNano) / 1_000_000_000.0;
            double stepInterval = 1.0 / config.getSimulationRate();

            while (elapsedSec >= stepInterval) {
                waveSimulation.step(stepInterval);
                elapsedSec -= stepInterval;
                lastSimulationNano += (long) (stepInterval * 1_000_000_000L);
            }

            // Detect entity-water collisions and generate wave sources
            collisionDetector.tick(client.world, client.player);

            // Handle rain ripples
            if (config.isRainRipples() && client.world.isRaining()) {
                waveSimulation.generateRainRipples(
                        client.player.getBlockPos(),
                        config.getMaxSimulationDistance(),
                        client.world.getRandom()
                );
            }
        });
    }

    /**
     * Registers Fabric API chunk load/unload events as a fallback for the
     * ClientWorldMixin @Inject hooks, which target methods (onChunkLoaded,
     * resetChunkColor) that may not exist in 1.21.1 Yarn mappings.
     */
    private void registerChunkEvents() {
        ClientChunkEvents.CHUNK_LOAD.register((world, chunk) -> {
            if (!initialized) return;
            waterBodyDetector.invalidate();
        });

        ClientChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> {
            if (!initialized) return;
            waterBodyDetector.invalidate();
        });
    }

    private void registerRenderEvents() {
        // Render reflection pass before main world render
        WorldRenderEvents.START.register(context -> {
            if (!initialized) return;
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.world == null) return;
            reflectionRenderer.beginFrame(context);
        });

        // Inject water rendering after translucent terrain
        WorldRenderEvents.AFTER_TRANSLUCENT.register(context -> {
            if (!initialized) return;
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.world == null) return;

            float tickDelta = context.tickCounter().getTickDelta(true);

            // Upload wave heights to GPU
            shaderManager.updateWaveTexture(waveSimulation, tickDelta);

            // Render custom water surface
            waterRenderer.render(context, tickDelta);

            // Render foam overlays
            if (config.isFoamEnabled()) {
                foamRenderer.render(context, tickDelta);
            }

            // Render caustics on underwater surfaces
            if (config.isCausticsEnabled()) {
                causticRenderer.render(context, tickDelta);
            }
        });
    }

    public WaterConfig getConfig() {
        return config;
    }

    public WaveSimulation getWaveSimulation() {
        return waveSimulation;
    }

    public WaterBodyDetector getWaterBodyDetector() {
        return waterBodyDetector;
    }

    public CollisionDetector getCollisionDetector() {
        return collisionDetector;
    }

    public WaterShaderManager getShaderManager() {
        return shaderManager;
    }

    public WaterRenderer getWaterRenderer() {
        return waterRenderer;
    }

    public ReflectionRenderer getReflectionRenderer() {
        return reflectionRenderer;
    }
}
