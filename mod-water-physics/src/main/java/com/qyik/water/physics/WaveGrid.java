package com.qyik.water.physics;

import com.qyik.water.config.WaterConfig;

/**
 * Single wave simulation grid representing one water body.
 * Uses the 2D wave equation with finite differences:
 *   h(t+1) = 2*h(t) - h(t-1) + c^2 * dt^2 * (Laplacian(h))
 *   Laplacian(h) = h(x+1,z) + h(x-1,z) + h(x,z+1) + h(x,z-1) - 4*h(x,z)
 *
 * Damping is applied multiplicatively each step to dissipate energy.
 * Boundary conditions: reflective at edges (Neumann), absorbing at coastlines.
 */
public class WaveGrid {

    private final int originX;
    private final int originZ;
    private final int surfaceY;
    private final int width;
    private final int depth;
    private final WaterConfig config;

    // Wave state buffers
    private final double[] currentHeight;
    private final double[] previousHeight;
    private final double[] velocity;

    // Boundary mask: true = water, false = solid (absorbing boundary)
    private final boolean[] waterMask;

    // Snapshot for rendering (thread-safe copy)
    private volatile double[] renderSnapshot;
    private volatile double[] prevRenderSnapshot;

    public WaveGrid(int originX, int originZ, int surfaceY, int width, int depth, WaterConfig config) {
        this.originX = originX;
        this.originZ = originZ;
        this.surfaceY = surfaceY;
        this.width = width;
        this.depth = depth;
        this.config = config;

        int size = width * depth;
        this.currentHeight = new double[size];
        this.previousHeight = new double[size];
        this.velocity = new double[size];
        this.waterMask = new boolean[size];
        this.renderSnapshot = new double[size];
        this.prevRenderSnapshot = new double[size];

        // Default: all cells are water
        java.util.Arrays.fill(waterMask, true);
    }

    /**
     * Steps the wave simulation forward by dt seconds.
     * Implements the discrete wave equation with damping.
     */
    public void step(double dt) {
        double c = config.getWaveSpeed();
        double damping = config.getDampingFactor();
        double maxAmp = config.getMaxWaveAmplitude();
        double c2dt2 = c * c * dt * dt;

        // Clamp to CFL stability condition: c*dt/dx <= 1 (dx=1 for block grid)
        if (c2dt2 > 0.25) {
            c2dt2 = 0.25;
        }

        // Save previous render snapshot
        System.arraycopy(renderSnapshot, 0, prevRenderSnapshot, 0, renderSnapshot.length);

        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) {
                int idx = z * width + x;

                if (!waterMask[idx]) {
                    // Solid boundary: zero height
                    currentHeight[idx] = 0.0;
                    previousHeight[idx] = 0.0;
                    velocity[idx] = 0.0;
                    continue;
                }

                // Gather neighbors with boundary handling
                double hCenter = currentHeight[idx];
                double hLeft = getNeighborHeight(x - 1, z);
                double hRight = getNeighborHeight(x + 1, z);
                double hUp = getNeighborHeight(x, z - 1);
                double hDown = getNeighborHeight(x, z + 1);

                // Discrete Laplacian
                double laplacian = hLeft + hRight + hUp + hDown - 4.0 * hCenter;

                // Wave equation: h_new = 2*h - h_prev + c^2*dt^2*laplacian
                double hNew = 2.0 * hCenter - previousHeight[idx] + c2dt2 * laplacian;

                // Apply damping
                hNew *= damping;

                // Clamp amplitude
                hNew = Math.max(-maxAmp, Math.min(maxAmp, hNew));

                // Shift buffers
                previousHeight[idx] = hCenter;
                velocity[idx] = (hNew - hCenter) / dt;
                currentHeight[idx] = hNew;
            }
        }

        // Update render snapshot atomically
        double[] snap = new double[currentHeight.length];
        System.arraycopy(currentHeight, 0, snap, 0, currentHeight.length);
        this.renderSnapshot = snap;
    }

    /**
     * Gets height of a neighboring cell, applying boundary conditions.
     * Reflective at grid edges (Neumann BC), zero at solid boundaries.
     */
    private double getNeighborHeight(int x, int z) {
        // Reflective boundary at grid edges
        if (x < 0) x = 0;
        if (x >= width) x = width - 1;
        if (z < 0) z = 0;
        if (z >= depth) z = depth - 1;

        int idx = z * width + x;

        // Absorbing boundary at coastlines
        if (!waterMask[idx]) {
            return 0.0;
        }

        return currentHeight[idx];
    }

    /**
     * Applies a point disturbance at the given local grid coordinates.
     * The disturbance spreads to a small radius for smoother circular waves.
     */
    public void disturb(double localX, double localZ, double amplitude) {
        int cx = (int) Math.floor(localX);
        int cz = (int) Math.floor(localZ);

        // Apply disturbance with a small Gaussian kernel for smooth circular propagation
        int radius = 2;
        for (int dz = -radius; dz <= radius; dz++) {
            for (int dx = -radius; dx <= radius; dx++) {
                int gx = cx + dx;
                int gz = cz + dz;
                if (gx < 0 || gx >= width || gz < 0 || gz >= depth) continue;
                int idx = gz * width + gx;
                if (!waterMask[idx]) continue;

                double dist = Math.sqrt(dx * dx + dz * dz);
                // Gaussian falloff: sigma = 1.0
                double weight = Math.exp(-dist * dist / 2.0);
                currentHeight[idx] += amplitude * weight;
            }
        }
    }

    /**
     * Gets the interpolated wave height at a sub-grid local position.
     * Uses bilinear interpolation between the four nearest grid cells.
     */
    public double getHeightAt(double localX, double localZ) {
        double[] snap = this.renderSnapshot;

        // Clamp to grid bounds
        double fx = Math.max(0, Math.min(localX, width - 1.001));
        double fz = Math.max(0, Math.min(localZ, depth - 1.001));

        int x0 = (int) Math.floor(fx);
        int z0 = (int) Math.floor(fz);
        int x1 = Math.min(x0 + 1, width - 1);
        int z1 = Math.min(z0 + 1, depth - 1);

        double fracX = fx - x0;
        double fracZ = fz - z0;

        // Bilinear interpolation
        double h00 = snap[z0 * width + x0];
        double h10 = snap[z0 * width + x1];
        double h01 = snap[z1 * width + x0];
        double h11 = snap[z1 * width + x1];

        double h0 = h00 + (h10 - h00) * fracX;
        double h1 = h01 + (h11 - h01) * fracX;

        return h0 + (h1 - h0) * fracZ;
    }

    /**
     * Gets the wave height gradient (normal) at a local position.
     * Returns [dh/dx, dh/dz] for normal calculation.
     */
    public double[] getGradientAt(double localX, double localZ) {
        double epsilon = 0.5;
        double hL = getHeightAt(localX - epsilon, localZ);
        double hR = getHeightAt(localX + epsilon, localZ);
        double hU = getHeightAt(localX, localZ - epsilon);
        double hD = getHeightAt(localX, localZ + epsilon);

        return new double[]{
                (hR - hL) / (2.0 * epsilon),
                (hD - hU) / (2.0 * epsilon)
        };
    }

    /**
     * Sets the water/solid mask for boundary detection.
     */
    public void setWaterMask(int localX, int localZ, boolean isWater) {
        if (localX >= 0 && localX < width && localZ >= 0 && localZ < depth) {
            waterMask[localZ * width + localX] = isWater;
        }
    }

    /**
     * Checks if a world position falls within this grid.
     */
    public boolean containsWorldPos(double worldX, double worldZ) {
        double lx = worldX - originX;
        double lz = worldZ - originZ;
        return lx >= 0 && lx < width && lz >= 0 && lz < depth;
    }

    /**
     * Returns the render snapshot for GPU upload.
     * Thread-safe: returns the latest completed simulation state.
     */
    public double[] getRenderSnapshot() {
        return renderSnapshot;
    }

    /**
     * Returns the previous render snapshot for interpolation.
     */
    public double[] getPrevRenderSnapshot() {
        return prevRenderSnapshot;
    }

    public int getOriginX() { return originX; }
    public int getOriginZ() { return originZ; }
    public int getSurfaceY() { return surfaceY; }
    public int getWidth() { return width; }
    public int getDepth() { return depth; }
    public double[] getCurrentHeight() { return currentHeight; }
    public double[] getVelocity() { return velocity; }
    public boolean[] getWaterMask() { return waterMask; }
}
