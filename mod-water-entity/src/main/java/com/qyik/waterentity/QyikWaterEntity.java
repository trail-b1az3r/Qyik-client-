package com.qyik.waterentity;

import com.qyik.waterentity.config.WaterEntityConfig;
import com.qyik.waterentity.physics.BuoyancySystem;
import com.qyik.waterentity.util.WaterPhysicsBridge;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Qyik Water Entity Physics - A client-side Fabric mod that makes water
 * waves from the qyik-water mod actually move entities around.
 *
 * <p>Boats bob on waves, items float and drift, mobs get pushed by currents.
 * An open-source, Linux-native alternative to Physics Mod Pro.</p>
 *
 * <h3>Architecture</h3>
 * <ul>
 *   <li>{@link BuoyancySystem}: Main tick loop, applies forces to all entities
 *       in water within simulation distance.</li>
 *   <li>{@link com.qyik.waterentity.physics.BoatPhysics}: Specialized hull
 *       dynamics with multi-point wave sampling, pitch/roll, wake generation.</li>
 *   <li>{@link com.qyik.waterentity.physics.FloatingItemPhysics}: Items float,
 *       drift with currents, cluster together, and eventually waterlog.</li>
 *   <li>{@link com.qyik.waterentity.physics.MobWaterPhysics}: Living entities
 *       get pushed by waves with type-dependent force scaling.</li>
 *   <li>{@link com.qyik.waterentity.physics.SplashGenerator}: Creates wave
 *       disturbances and particles when entities enter/exit/swim in water.</li>
 *   <li>{@link WaterPhysicsBridge}: Reflection-based bridge to qyik-water's
 *       WaveSimulation for wave height queries and disturbance injection.</li>
 * </ul>
 *
 * <h3>Mod Dependencies</h3>
 * <ul>
 *   <li><b>qyik-water</b> (required): Provides the wave simulation that this
 *       mod queries for wave heights and injects disturbances into.</li>
 *   <li><b>qyik-optimize</b> (suggested): Performance optimizations that
 *       complement the entity processing workload.</li>
 * </ul>
 */
public class QyikWaterEntity implements ClientModInitializer {

    public static final String MOD_ID = "qyik-water-entity";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static QyikWaterEntity instance;

    private WaterEntityConfig config;
    private BuoyancySystem buoyancySystem;
    private boolean initialized = false;

    /**
     * Get the singleton instance of the mod.
     *
     * @return the mod instance, or null if not yet initialized
     */
    public static QyikWaterEntity getInstance() {
        return instance;
    }

    @Override
    public void onInitializeClient() {
        instance = this;
        LOGGER.info("Qyik Water Entity Physics initializing...");

        // --- Dependency check ---
        if (!FabricLoader.getInstance().isModLoaded("qyik-water")) {
            LOGGER.error("==========================================================");
            LOGGER.error(" qyik-water mod is NOT loaded!");
            LOGGER.error(" Qyik Water Entity Physics requires qyik-water to function.");
            LOGGER.error(" Entity water physics will be DISABLED.");
            LOGGER.error("==========================================================");
            // Don't initialize - mod will be inert.
            // Mixins will check isInitialized() and skip.
            return;
        }

        // --- Initialize bridge to qyik-water ---
        WaterPhysicsBridge.initialize();
        if (!WaterPhysicsBridge.isAvailable()) {
            LOGGER.warn("WaterPhysicsBridge failed to connect to qyik-water WaveSimulation.");
            LOGGER.warn("Entity physics will use flat water fallback (reduced functionality).");
        }

        // --- Load configuration ---
        config = WaterEntityConfig.load();

        // --- Initialize physics systems ---
        buoyancySystem = new BuoyancySystem();

        // --- Register tick event ---
        // The buoyancy system runs every client tick, processing all entities
        // within simulation distance that are in or near water.
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (!initialized) return;
            if (client.world == null || client.player == null) return;

            buoyancySystem.tick(client);
        });

        // --- World change cleanup ---
        // Reset tracking data when the player changes worlds (dimension change,
        // server disconnect, etc.) to prevent stale entity data.
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (client.world == null && buoyancySystem != null) {
                buoyancySystem.reset();
            }
        });

        initialized = true;

        LOGGER.info("Qyik Water Entity Physics initialized successfully.");
        LOGGER.info("  Wave bridge: {}", WaterPhysicsBridge.isAvailable() ? "CONNECTED" : "FALLBACK");
        LOGGER.info("  Boat physics: {}", config.isBoatPhysicsEnabled() ? "ON" : "OFF");
        LOGGER.info("  Item physics: {}", config.isItemPhysicsEnabled() ? "ON" : "OFF");
        LOGGER.info("  Mob physics: {}", config.isMobPhysicsEnabled() ? "ON" : "OFF");
        LOGGER.info("  Max entities: {}", config.getMaxAffectedEntities());
        LOGGER.info("  Sim distance: {} chunks", config.getSimulationDistance());
    }

    /**
     * @return true if the mod is fully initialized and ready to process entities
     */
    public boolean isInitialized() {
        return initialized;
    }

    /**
     * @return the mod configuration
     */
    public WaterEntityConfig getConfig() {
        return config;
    }

    /**
     * @return the main buoyancy/physics system
     */
    public BuoyancySystem getBuoyancySystem() {
        return buoyancySystem;
    }
}
