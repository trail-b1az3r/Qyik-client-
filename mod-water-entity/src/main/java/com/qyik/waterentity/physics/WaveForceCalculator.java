package com.qyik.waterentity.physics;

import com.qyik.waterentity.util.PhysicsConstants;
import com.qyik.waterentity.util.WaterPhysicsBridge;
import net.minecraft.util.math.Vec3d;

/**
 * Core mathematics for computing forces exerted by waves on entities.
 *
 * Uses finite-difference sampling of the wave height field to compute
 * the gradient (slope) and Laplacian (concavity) of the water surface.
 * These drive the horizontal push force and vertical lift force respectively.
 *
 * Wave height data comes from the qyik-water mod's WaveSimulation via
 * {@link WaterPhysicsBridge}.
 *
 * <h3>Force Model</h3>
 * <ul>
 *   <li><b>Gradient force</b>: F_push = -grad(h) * magnitude * mass.
 *       Entities slide down wave slopes (pushed from crests toward troughs).</li>
 *   <li><b>Lift force</b>: F_lift = laplacian(h) * liftMultiplier.
 *       Concave regions (troughs) push entities up, convex regions (crests) push down.
 *       This creates the bobbing effect.</li>
 *   <li><b>Current force</b>: Derived from temporal wave gradient (how wave moves),
 *       this drags entities along with the wave propagation direction.</li>
 * </ul>
 */
public final class WaveForceCalculator {

    private WaveForceCalculator() {}

    /**
     * Sample the wave height at a position, returning 0 if the bridge is unavailable.
     *
     * @param x world X
     * @param z world Z
     * @return wave height offset in blocks
     */
    public static double sampleHeight(double x, double z) {
        return WaterPhysicsBridge.getWaveHeight(x, z);
    }

    /**
     * Compute the wave surface gradient (slope) at position (x, z)
     * using central finite differences.
     *
     * The gradient vector points in the direction of steepest ascent.
     * Entities are pushed in the opposite direction (downhill).
     *
     * @param x world X coordinate
     * @param z world Z coordinate
     * @return gradient as (dh/dx, dh/dz) packed into a Vec3d with y=0
     */
    public static Vec3d computeGradient(double x, double z) {
        double d = PhysicsConstants.GRADIENT_SAMPLE_DISTANCE;

        double hPosX = sampleHeight(x + d, z);
        double hNegX = sampleHeight(x - d, z);
        double hPosZ = sampleHeight(x, z + d);
        double hNegZ = sampleHeight(x, z - d);

        // Central finite difference: dh/dx = (h(x+d) - h(x-d)) / (2*d)
        double dhdx = (hPosX - hNegX) / (2.0 * d);
        double dhdz = (hPosZ - hNegZ) / (2.0 * d);

        return new Vec3d(dhdx, 0.0, dhdz);
    }

    /**
     * Compute the Laplacian (second spatial derivative) of the wave surface
     * at position (x, z). This measures concavity.
     *
     * Positive Laplacian = trough (concave up) -> upward lift
     * Negative Laplacian = crest (concave down) -> downward push
     *
     * @param x world X coordinate
     * @param z world Z coordinate
     * @return scalar Laplacian value
     */
    public static double computeLaplacian(double x, double z) {
        double d = PhysicsConstants.GRADIENT_SAMPLE_DISTANCE;
        double hCenter = sampleHeight(x, z);

        double hPosX = sampleHeight(x + d, z);
        double hNegX = sampleHeight(x - d, z);
        double hPosZ = sampleHeight(x, z + d);
        double hNegZ = sampleHeight(x, z - d);

        // Discrete Laplacian: d2h/dx2 + d2h/dz2
        double d2hdx2 = (hPosX - 2.0 * hCenter + hNegX) / (d * d);
        double d2hdz2 = (hPosZ - 2.0 * hCenter + hNegZ) / (d * d);

        return d2hdx2 + d2hdz2;
    }

    /**
     * Calculate the total wave force acting on an entity at the given position.
     *
     * This combines the gradient push force and the lift force into a single
     * 3D force vector suitable for applying as entity motion.
     *
     * @param x             world X coordinate of the entity
     * @param z             world Z coordinate of the entity
     * @param entityMass    estimated mass of the entity in kg
     * @param forceMultiplier global force scaling factor
     * @return force vector in blocks/tick^2 (ready to add to entity velocity)
     */
    public static Vec3d calculateWaveForce(double x, double z, double entityMass, double forceMultiplier) {
        Vec3d gradient = computeGradient(x, z);
        double laplacian = computeLaplacian(x, z);

        // Gradient force: pushes entity downhill (opposite to gradient direction)
        // F = -grad(h) * waveForceMagnitude / mass (lighter = more affected)
        double inverseMass = 1.0 / Math.max(entityMass, 0.1);
        double gradientMagnitude = PhysicsConstants.WAVE_FORCE_BASE_MULTIPLIER * forceMultiplier;

        double pushX = -gradient.x * gradientMagnitude * inverseMass;
        double pushZ = -gradient.z * gradientMagnitude * inverseMass;

        // Lift force: based on concavity
        // Positive laplacian (trough) -> upward force, negative (crest) -> downward
        double liftY = laplacian * PhysicsConstants.WAVE_LIFT_MULTIPLIER * forceMultiplier * inverseMass;

        // Convert from m/s^2 to blocks/tick^2
        // 1 block/tick^2 = 1/(0.05^2) m/s^2 = 400 m/s^2
        // So multiply by TICK_SECONDS^2 to convert
        double tickSqFactor = PhysicsConstants.TICK_SECONDS * PhysicsConstants.TICK_SECONDS;

        return new Vec3d(
                pushX * tickSqFactor,
                liftY * tickSqFactor,
                pushZ * tickSqFactor
        );
    }

    /**
     * Calculate the wave height at multiple sample points relative to an entity center.
     * Useful for boat hull sampling.
     *
     * @param centerX center world X
     * @param centerZ center world Z
     * @param yaw     entity yaw in degrees (for rotating sample points)
     * @param offsets  array of (forward, lateral) offset pairs in entity-local space
     * @return array of wave heights at each sample point
     */
    public static double[] sampleMultiplePoints(double centerX, double centerZ, double yaw,
                                                  double[][] offsets) {
        double yawRad = Math.toRadians(yaw);
        double sinYaw = Math.sin(yawRad);
        double cosYaw = Math.cos(yawRad);

        double[] heights = new double[offsets.length];
        for (int i = 0; i < offsets.length; i++) {
            double forward = offsets[i][0];
            double lateral = offsets[i][1];

            // Rotate from entity-local to world coordinates
            double worldX = centerX + forward * (-sinYaw) + lateral * cosYaw;
            double worldZ = centerZ + forward * cosYaw + lateral * sinYaw;

            heights[i] = sampleHeight(worldX, worldZ);
        }
        return heights;
    }

    /**
     * Calculate the slope angle (in degrees) between two sample points.
     * Used for pitch/roll calculations on boats.
     *
     * @param height1  wave height at first point
     * @param height2  wave height at second point
     * @param distance horizontal distance between the two points in blocks
     * @return slope angle in degrees (positive = first point is higher)
     */
    public static double calculateSlopeAngle(double height1, double height2, double distance) {
        if (distance <= 0.0) return 0.0;
        double slope = (height1 - height2) / distance;
        return Math.toDegrees(Math.atan(slope));
    }
}
