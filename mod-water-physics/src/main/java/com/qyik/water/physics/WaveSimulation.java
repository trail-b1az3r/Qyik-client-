package com.qyik.water.physics;

import com.qyik.water.config.WaterConfig;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 2D wave equation solver using finite difference method.
 * Manages multiple WaveGrid instances for different water bodies.
 * Simulation runs on a dedicated thread for thread safety.
 *
 * Wave equation: h(t+1) = 2*h(t) - h(t-1) + c^2 * (h(x+1) + h(x-1) + h(z+1) + h(z-1) - 4*h(x,z))
 * with configurable damping to dissipate energy over time.
 */
public class WaveSimulation {

    private final WaterConfig config;
    private final Map<Long, WaveGrid> grids = new ConcurrentHashMap<>();
    private final List<WaveSource> activeSources = new ArrayList<>();
    private final Object sourceLock = new Object();

    private final ExecutorService simulationExecutor;
    private final AtomicBoolean running = new AtomicBoolean(true);
    private Future<?> currentStep;

    // Interpolation factor for smooth rendering between simulation steps
    private double interpolationAlpha = 0.0;

    public WaveSimulation(WaterConfig config) {
        this.config = config;
        this.simulationExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "QyikWater-Simulation");
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        });
    }

    /**
     * Registers or retrieves a wave grid for a water body at the given origin.
     *
     * @param waterBodyId unique ID for the water body
     * @param originX     world X origin of the grid
     * @param originZ     world Z origin of the grid
     * @param surfaceY    Y level of the water surface
     * @param width       grid width in blocks
     * @param depth       grid depth in blocks
     * @return the WaveGrid for this water body
     */
    public WaveGrid getOrCreateGrid(long waterBodyId, int originX, int originZ, int surfaceY, int width, int depth) {
        return grids.computeIfAbsent(waterBodyId, id -> {
            int clampedW = Math.min(width, 256);
            int clampedD = Math.min(depth, 256);
            return new WaveGrid(originX, originZ, surfaceY, clampedW, clampedD, config);
        });
    }

    /**
     * Removes a wave grid when the water body is no longer in range.
     */
    public void removeGrid(long waterBodyId) {
        grids.remove(waterBodyId);
    }

    /**
     * Steps all wave grids forward by dt seconds.
     * This is called from the client tick loop and dispatches work to the simulation thread.
     */
    public void step(double dt) {
        if (currentStep != null && !currentStep.isDone()) {
            return; // previous step still running, skip
        }

        // Snapshot active sources to avoid holding the lock during simulation
        List<WaveSource> sourceSnapshot;
        synchronized (sourceLock) {
            sourceSnapshot = new ArrayList<>(activeSources);
            // Remove expired one-shot sources
            activeSources.removeIf(WaveSource::isExpired);
        }

        final List<WaveSource> sources = sourceSnapshot;
        currentStep = simulationExecutor.submit(() -> {
            if (!running.get()) return;

            // Apply wave sources to their respective grids
            for (WaveSource source : sources) {
                applySource(source, dt);
            }

            // Step each grid
            for (WaveGrid grid : grids.values()) {
                grid.step(dt);
            }
        });

        interpolationAlpha = 0.0;
    }

    /**
     * Applies a wave source disturbance to the appropriate grid.
     */
    private void applySource(WaveSource source, double dt) {
        for (WaveGrid grid : grids.values()) {
            if (grid.containsWorldPos(source.getX(), source.getZ())) {
                switch (source.getType()) {
                    case SPLASH -> {
                        grid.disturb(
                                source.getX() - grid.getOriginX(),
                                source.getZ() - grid.getOriginZ(),
                                source.getAmplitude()
                        );
                        source.markExpired();
                    }
                    case RIPPLE -> {
                        double phase = source.getAge() * source.getFrequency() * Math.PI * 2.0;
                        double amp = source.getAmplitude() * Math.sin(phase) * source.getDecayFactor();
                        grid.disturb(
                                source.getX() - grid.getOriginX(),
                                source.getZ() - grid.getOriginZ(),
                                amp
                        );
                        source.age(dt);
                    }
                    case WAKE -> {
                        // Moving wake: disturb along a V-shaped pattern behind the source
                        double localX = source.getX() - grid.getOriginX();
                        double localZ = source.getZ() - grid.getOriginZ();
                        double vx = source.getVelocityX();
                        double vz = source.getVelocityZ();
                        double speed = Math.sqrt(vx * vx + vz * vz);
                        if (speed > 0.01) {
                            double dirX = vx / speed;
                            double dirZ = vz / speed;
                            // Kelvin wake half-angle ~ 19.47 degrees
                            double halfAngle = Math.toRadians(19.47);
                            double amp = source.getAmplitude() * Math.min(speed, 1.0);
                            for (int i = 1; i <= 6; i++) {
                                double dist = i * 0.8;
                                // Left arm of wake
                                double lx = localX - dist * (dirX * Math.cos(halfAngle) - dirZ * Math.sin(halfAngle));
                                double lz = localZ - dist * (dirZ * Math.cos(halfAngle) + dirX * Math.sin(halfAngle));
                                grid.disturb(lx, lz, amp * (1.0 - i * 0.12));
                                // Right arm of wake
                                double rx = localX - dist * (dirX * Math.cos(halfAngle) + dirZ * Math.sin(halfAngle));
                                double rz = localZ - dist * (dirZ * Math.cos(halfAngle) - dirX * Math.sin(halfAngle));
                                grid.disturb(rx, rz, amp * (1.0 - i * 0.12));
                            }
                        }
                        source.age(dt);
                    }
                    case FLOW -> {
                        // Continuous disturbance (waterfalls, flowing water)
                        double amp = source.getAmplitude() * (0.8 + 0.2 * Math.sin(source.getAge() * 5.0));
                        grid.disturb(
                                source.getX() - grid.getOriginX(),
                                source.getZ() - grid.getOriginZ(),
                                amp
                        );
                        source.age(dt);
                    }
                }
                break; // source belongs to at most one grid
            }
        }
    }

    /**
     * Adds a wave source to the simulation.
     */
    public void addSource(WaveSource source) {
        synchronized (sourceLock) {
            activeSources.add(source);
        }
    }

    /**
     * Creates a splash at the given world coordinates.
     */
    public void splash(double worldX, double worldZ, double amplitude) {
        addSource(WaveSource.splash(worldX, worldZ, amplitude));
    }

    /**
     * Creates a continuous wake source for a moving entity.
     */
    public WaveSource createWake(double worldX, double worldZ, double vx, double vz, double amplitude) {
        WaveSource wake = WaveSource.wake(worldX, worldZ, vx, vz, amplitude);
        addSource(wake);
        return wake;
    }

    /**
     * Generates rain ripples around the player position.
     */
    public void generateRainRipples(BlockPos playerPos, int maxDistance, Random random) {
        int chunkDist = maxDistance * 16;
        for (int i = 0; i < 3; i++) {
            double rx = playerPos.getX() + random.nextBetween(-chunkDist, chunkDist);
            double rz = playerPos.getZ() + random.nextBetween(-chunkDist, chunkDist);
            addSource(WaveSource.ripple(rx, rz, 0.02 + random.nextDouble() * 0.03, 4.0, 0.5));
        }
    }

    /**
     * Gets interpolated wave height at a world position for rendering.
     * Uses bilinear interpolation from the appropriate grid.
     */
    public double getHeightAt(double worldX, double worldZ) {
        for (WaveGrid grid : grids.values()) {
            if (grid.containsWorldPos(worldX, worldZ)) {
                return grid.getHeightAt(
                        worldX - grid.getOriginX(),
                        worldZ - grid.getOriginZ()
                );
            }
        }
        return 0.0;
    }

    /**
     * Gets the interpolation alpha for smooth rendering between simulation steps.
     */
    public double getInterpolationAlpha() {
        return interpolationAlpha;
    }

    public void setInterpolationAlpha(double alpha) {
        this.interpolationAlpha = alpha;
    }

    public Map<Long, WaveGrid> getGrids() {
        return grids;
    }

    public void shutdown() {
        running.set(false);
        simulationExecutor.shutdownNow();
    }
}
