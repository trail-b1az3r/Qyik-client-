package com.qyik.waterentity.physics;

import com.qyik.waterentity.config.WaterEntityConfig;
import com.qyik.waterentity.entity.EntityWaterTracker.EntityPhysicsData;
import com.qyik.waterentity.util.PhysicsConstants;
import com.qyik.waterentity.util.WaterPhysicsBridge;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.util.math.Vec3d;

/**
 * Specialized physics simulation for boats riding on waves.
 *
 * <h3>Hull Model</h3>
 * The boat hull is approximated as a flat-bottomed shape with a pointed bow.
 * Five sample points are used by default:
 * <pre>
 *     [bow]        (forward center)
 *   [port]  [starboard]  (left/right of center)
 *     [center]     (hull center of mass)
 *     [stern]      (rear center)
 * </pre>
 * Wave heights are sampled at each point and used to compute:
 * <ul>
 *   <li><b>Pitch</b>: bow vs. stern height difference -> nose up/down</li>
 *   <li><b>Roll</b>: port vs. starboard height difference -> lean left/right</li>
 *   <li><b>Heave</b>: average height across all points -> vertical position</li>
 * </ul>
 *
 * <h3>Wake Generation</h3>
 * Moving boats create a V-shaped wake behind them by injecting wave
 * disturbances at the stern at angles matching the Kelvin wake pattern
 * (~19.47 degrees half-angle). Wake intensity scales with boat speed.
 *
 * <h3>Capsizing</h3>
 * If the roll angle exceeds a configurable threshold, the boat tips over.
 * This is disabled by default for gameplay friendliness.
 */
public class BoatPhysics {

    /**
     * Computed visual orientation data for the boat, used by the mixin
     * to set visual pitch and roll on the boat entity renderer.
     */
    public static class BoatOrientation {
        public double pitch;     // degrees, positive = bow up
        public double roll;      // degrees, positive = lean right (starboard down)
        public double heaveY;    // vertical offset from wave average
        public boolean capsized; // true if boat has capsized
    }

    /** Last computed orientation per boat entity ID, for mixin access. */
    private static final java.util.Map<Integer, BoatOrientation> orientationCache =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Get the last computed orientation for a boat entity.
     *
     * @param entityId the boat's entity ID
     * @return the orientation data, or null if not yet computed
     */
    public static BoatOrientation getOrientation(int entityId) {
        return orientationCache.get(entityId);
    }

    /**
     * Apply wave-aware physics to a boat entity.
     *
     * @param boat   the boat entity
     * @param data   the boat's water tracking data
     * @param config the mod configuration
     */
    public void applyPhysics(BoatEntity boat, EntityPhysicsData data, WaterEntityConfig config) {
        double globalMult = config.getGlobalForceMultiplier();

        // --- Multi-point hull sampling ---
        // Sample wave heights at hull points relative to boat center
        double[][] sampleOffsets = {
                {PhysicsConstants.BOAT_SAMPLE_OFFSET_LONG, 0.0},   // [0] bow
                {-PhysicsConstants.BOAT_SAMPLE_OFFSET_LONG, 0.0},  // [1] stern
                {0.0, -PhysicsConstants.BOAT_SAMPLE_OFFSET_LAT},   // [2] port (left)
                {0.0, PhysicsConstants.BOAT_SAMPLE_OFFSET_LAT},    // [3] starboard (right)
                {0.0, 0.0}                                          // [4] center
        };

        double[] heights = WaveForceCalculator.sampleMultiplePoints(
                boat.getX(), boat.getZ(), boat.getYaw(), sampleOffsets);

        double bowHeight = heights[0];
        double sternHeight = heights[1];
        double portHeight = heights[2];
        double starboardHeight = heights[3];
        double centerHeight = heights[4];

        // --- Compute orientation ---
        double pitchAngle = WaveForceCalculator.calculateSlopeAngle(
                bowHeight, sternHeight, PhysicsConstants.BOAT_SAMPLE_OFFSET_LONG * 2.0);
        pitchAngle *= config.getBoatPitchIntensity();

        double rollAngle = WaveForceCalculator.calculateSlopeAngle(
                starboardHeight, portHeight, PhysicsConstants.BOAT_SAMPLE_OFFSET_LAT * 2.0);
        rollAngle *= config.getBoatRollIntensity();

        // Average height for heave (vertical position)
        double avgHeight = (bowHeight + sternHeight + portHeight + starboardHeight + centerHeight) / 5.0;

        // --- Store orientation for renderer mixin ---
        BoatOrientation orientation = orientationCache.computeIfAbsent(
                boat.getId(), k -> new BoatOrientation());
        orientation.pitch = pitchAngle;
        orientation.roll = rollAngle;
        orientation.heaveY = avgHeight;
        orientation.capsized = false;

        // --- Capsizing check ---
        if (config.isBoatCapsizingEnabled()) {
            double threshold = config.getBoatCapsizeAngleThreshold();
            if (Math.abs(rollAngle) > threshold || Math.abs(pitchAngle) > threshold) {
                orientation.capsized = true;
                // Eject passengers and apply large sideways force
                boat.removeAllPassengers();
                double capsizeDir = Math.signum(rollAngle);
                boat.setVelocity(
                        boat.getVelocity().x + capsizeDir * 0.3,
                        -0.2,
                        boat.getVelocity().z
                );
                return;
            }
        }

        // --- Heave force (vertical positioning on waves) ---
        // The boat should ride on the wave surface: target Y = water surface + avgHeight
        if (!Double.isNaN(data.waterSurfaceY)) {
            double targetY = data.waterSurfaceY + avgHeight - PhysicsConstants.BOAT_DRAFT;
            double currentY = boat.getY();
            double heightError = targetY - currentY;

            // Spring-damper system for smooth vertical tracking
            // F = k * error - c * velocity_y
            double springK = 0.12 * globalMult;
            double dampingC = 0.3;
            double heaveForce = springK * heightError - dampingC * boat.getVelocity().y;

            Vec3d vel = boat.getVelocity();
            boat.setVelocity(vel.x, vel.y + heaveForce, vel.z);
        }

        // --- Wave push force (horizontal) ---
        Vec3d waveForce = WaveForceCalculator.calculateWaveForce(
                boat.getX(), boat.getZ(), PhysicsConstants.BOAT_MASS, globalMult);
        Vec3d vel = boat.getVelocity();
        boat.setVelocity(vel.x + waveForce.x, vel.y, vel.z + waveForce.z);

        // --- Drag ---
        double speed = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
        if (speed > 0.001) {
            double cd = PhysicsConstants.DRAG_COEFFICIENT_STREAMLINED;
            double area = PhysicsConstants.BOAT_WIDTH * PhysicsConstants.BOAT_DRAFT;
            double dragMagnitude = 0.5 * PhysicsConstants.WATER_DENSITY * speed * speed
                    * cd * area / PhysicsConstants.BOAT_MASS;
            double tickSq = PhysicsConstants.TICK_SECONDS * PhysicsConstants.TICK_SECONDS;
            dragMagnitude *= tickSq * globalMult;

            // Apply drag opposing motion
            double dragFactor = Math.min(dragMagnitude / speed, 0.1); // cap to prevent over-damping
            vel = boat.getVelocity();
            boat.setVelocity(
                    vel.x * (1.0 - dragFactor),
                    vel.y,
                    vel.z * (1.0 - dragFactor)
            );
        }

        // --- Wake generation ---
        if (config.isBoatWakeEnabled() && speed > 0.05) {
            generateWake(boat, speed, config);
        }

        // --- Paddle splash ---
        if (config.isBoatPaddleSplashEnabled()) {
            generatePaddleSplash(boat, data);
        }
    }

    /**
     * Generate a V-shaped wake behind the moving boat.
     *
     * The wake is created by injecting wave disturbances at the stern
     * and at angles matching the Kelvin wake pattern. The amplitude
     * scales with boat speed.
     *
     * @param boat   the boat entity
     * @param speed  current horizontal speed
     * @param config the mod configuration
     */
    private void generateWake(BoatEntity boat, double speed, WaterEntityConfig config) {
        double yawRad = Math.toRadians(boat.getYaw());
        double sinYaw = Math.sin(yawRad);
        double cosYaw = Math.cos(yawRad);

        // Stern position (behind the boat)
        double sternX = boat.getX() + PhysicsConstants.BOAT_SAMPLE_OFFSET_LONG * sinYaw;
        double sternZ = boat.getZ() - PhysicsConstants.BOAT_SAMPLE_OFFSET_LONG * cosYaw;

        double amplitude = speed * PhysicsConstants.WAKE_AMPLITUDE_FACTOR * config.getBoatWakeIntensity();
        amplitude = Math.min(amplitude, 0.8);

        // Central wake at stern
        WaterPhysicsBridge.disturb(sternX, sternZ, amplitude);

        // V-wake arms at Kelvin angle
        double wakeAngle = PhysicsConstants.WAKE_HALF_ANGLE;
        double wakeSpread = 0.6; // distance from centerline at stern

        // Left wake arm
        double leftAngle = yawRad + Math.PI + wakeAngle;
        double leftX = sternX + Math.sin(leftAngle) * wakeSpread;
        double leftZ = sternZ - Math.cos(leftAngle) * wakeSpread;
        WaterPhysicsBridge.disturb(leftX, leftZ, amplitude * 0.6);

        // Right wake arm
        double rightAngle = yawRad + Math.PI - wakeAngle;
        double rightX = sternX + Math.sin(rightAngle) * wakeSpread;
        double rightZ = sternZ - Math.cos(rightAngle) * wakeSpread;
        WaterPhysicsBridge.disturb(rightX, rightZ, amplitude * 0.6);
    }

    /**
     * Generate small splash disturbances from paddle strokes.
     * Only triggers when the boat has passengers (someone is rowing).
     *
     * @param boat the boat entity
     * @param data the boat's water tracking data
     */
    private void generatePaddleSplash(BoatEntity boat, EntityPhysicsData data) {
        if (!boat.hasPassengers()) return;
        if (data.ticksInWater % 10 != 0) return; // every 10 ticks (~0.5 sec per stroke)

        double speed = Math.sqrt(
                boat.getVelocity().x * boat.getVelocity().x +
                boat.getVelocity().z * boat.getVelocity().z);
        if (speed < 0.01) return;

        double yawRad = Math.toRadians(boat.getYaw());

        // Paddle positions (alternating left/right)
        boolean leftStroke = (data.ticksInWater / 10) % 2 == 0;
        double lateralOffset = leftStroke ? -0.6 : 0.6;

        double paddleX = boat.getX() + Math.cos(yawRad) * lateralOffset;
        double paddleZ = boat.getZ() + Math.sin(yawRad) * lateralOffset;

        WaterPhysicsBridge.disturb(paddleX, paddleZ, 0.05 * speed);
    }
}
