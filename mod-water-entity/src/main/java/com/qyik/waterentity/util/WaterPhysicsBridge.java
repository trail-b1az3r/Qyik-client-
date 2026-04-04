package com.qyik.waterentity.util;

import com.qyik.waterentity.QyikWaterEntity;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.fluid.FluidState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;

/**
 * Bridge class that interfaces with the qyik-water mod's WaveSimulation.
 *
 * Uses Fabric mod loader to discover the QyikWaterPhysics instance and
 * access its WaveSimulation for wave height queries and disturbance injection.
 *
 * If qyik-water is not loaded, all methods gracefully fall back to flat
 * water behavior (height = water surface Y, no disturbances).
 *
 * The bridge uses reflection to avoid a hard compile-time dependency on
 * internal wave simulation classes, though the mod declares qyik-water
 * as a required dependency in fabric.mod.json.
 */
public final class WaterPhysicsBridge {

    private static final Logger LOGGER = LoggerFactory.getLogger("qyik-water-entity");

    private static boolean initialized = false;
    private static boolean available = false;

    // Cached reflection handles for QyikWaterPhysics
    private static Object waterPhysicsInstance;
    private static Object waveSimulationInstance;
    private static Method getWaveHeightMethod;
    private static Method disturbMethod;
    private static Method getInstanceMethod;
    private static Method getWaveSimulationMethod;

    private WaterPhysicsBridge() {}

    /**
     * Initialize the bridge by discovering and caching reflection handles
     * to the qyik-water mod's WaveSimulation.
     *
     * Called once during mod initialization. Safe to call multiple times
     * (subsequent calls are no-ops).
     */
    public static void initialize() {
        if (initialized) return;
        initialized = true;

        if (!FabricLoader.getInstance().isModLoaded("qyik-water")) {
            LOGGER.warn("qyik-water mod not found! Water entity physics will use flat water fallback.");
            available = false;
            return;
        }

        try {
            // Discover QyikWaterPhysics class and getInstance()
            Class<?> waterPhysicsClass = Class.forName("com.qyik.water.QyikWaterPhysics");
            getInstanceMethod = waterPhysicsClass.getMethod("getInstance");
            getWaveSimulationMethod = waterPhysicsClass.getMethod("getWaveSimulation");

            // Discover WaveSimulation methods
            Class<?> waveSimClass = Class.forName("com.qyik.water.physics.WaveSimulation");

            // getHeightAt(double x, double z) -> double
            // We try multiple method signatures since the API might vary
            try {
                getWaveHeightMethod = waveSimClass.getMethod("getHeightAt", double.class, double.class);
            } catch (NoSuchMethodException e) {
                // Try alternate name
                getWaveHeightMethod = waveSimClass.getMethod("sampleHeight", double.class, double.class);
            }

            // disturb(double x, double z, double amplitude)
            try {
                disturbMethod = waveSimClass.getMethod("disturb", double.class, double.class, double.class);
            } catch (NoSuchMethodException e) {
                try {
                    disturbMethod = waveSimClass.getMethod("addDisturbance", double.class, double.class, double.class);
                } catch (NoSuchMethodException e2) {
                    LOGGER.warn("Could not find wave disturbance method. Splash generation disabled.");
                }
            }

            available = true;
            LOGGER.info("qyik-water bridge initialized successfully.");
        } catch (Exception e) {
            LOGGER.error("Failed to initialize qyik-water bridge: {}", e.getMessage());
            available = false;
        }
    }

    /**
     * Refresh the cached WaveSimulation instance.
     * Called each tick in case the world changed and the instance was recreated.
     */
    private static boolean refreshInstances() {
        if (!available) return false;
        try {
            waterPhysicsInstance = getInstanceMethod.invoke(null);
            if (waterPhysicsInstance == null) return false;
            waveSimulationInstance = getWaveSimulationMethod.invoke(waterPhysicsInstance);
            return waveSimulationInstance != null;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Query the wave height at the given world XZ coordinates.
     *
     * The returned value is the Y-offset from the base water surface level.
     * Positive = wave crest above base, negative = wave trough below base.
     *
     * @param x world X coordinate
     * @param z world Z coordinate
     * @return wave height offset in blocks, or 0.0 if unavailable
     */
    public static double getWaveHeight(double x, double z) {
        if (!available || !refreshInstances()) {
            return 0.0;
        }
        try {
            Object result = getWaveHeightMethod.invoke(waveSimulationInstance, x, z);
            if (result instanceof Number) {
                return ((Number) result).doubleValue();
            }
        } catch (Exception e) {
            // Silently fail - high frequency call, don't spam logs
        }
        return 0.0;
    }

    /**
     * Create a disturbance (splash) in the wave simulation at the given position.
     *
     * @param x         world X coordinate
     * @param z         world Z coordinate
     * @param amplitude disturbance amplitude in blocks (positive = upward push)
     */
    public static void disturb(double x, double z, double amplitude) {
        if (!available || disturbMethod == null || !refreshInstances()) {
            return;
        }
        try {
            disturbMethod.invoke(waveSimulationInstance, x, z, amplitude);
        } catch (Exception e) {
            // Silently fail
        }
    }

    /**
     * Check if there is a water block at the given position in the world.
     *
     * @param world the client world
     * @param x     block X
     * @param y     block Y
     * @param z     block Z
     * @return true if the block at (x,y,z) contains water
     */
    public static boolean isWaterAt(World world, int x, int y, int z) {
        if (world == null) return false;
        BlockPos pos = new BlockPos(x, y, z);
        BlockState state = world.getBlockState(pos);
        if (state.isOf(Blocks.WATER)) {
            return true;
        }
        FluidState fluidState = state.getFluidState();
        return !fluidState.isEmpty() && fluidState.isOf(net.minecraft.fluid.Fluids.WATER);
    }

    /**
     * Check if water is present at the given world coordinates.
     * Uses block-aligned check.
     *
     * @param world the client world
     * @param x     world X (will be floored to block pos)
     * @param y     world Y (will be floored to block pos)
     * @param z     world Z (will be floored to block pos)
     * @return true if water is at this position
     */
    public static boolean isWaterAt(World world, double x, double y, double z) {
        return isWaterAt(world, (int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
    }

    /**
     * Get the base water surface Y level at the given XZ position.
     * Scans downward from entity Y to find the topmost water block surface.
     *
     * @param world  the client world
     * @param x      world X
     * @param startY Y to start scanning from
     * @param z      world Z
     * @return the Y level of the water surface, or Double.NaN if no water found
     */
    public static double getWaterSurfaceY(World world, double x, double startY, double z) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int sy = (int) Math.floor(startY) + 2; // start a bit above

        for (int y = sy; y > sy - 16; y--) {
            if (isWaterAt(world, bx, y, bz) && !isWaterAt(world, bx, y + 1, bz)) {
                // Found the top water block: surface is at y + 1
                // Adjust for fluid level (vanilla water source = full block)
                FluidState fluidState = world.getFluidState(new BlockPos(bx, y, bz));
                float fluidHeight = fluidState.getHeight();
                return y + fluidHeight;
            }
        }

        return Double.NaN;
    }

    /**
     * @return true if the qyik-water mod bridge is operational
     */
    public static boolean isAvailable() {
        return available;
    }
}
