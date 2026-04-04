package com.qyik.waterentity.physics;

import com.qyik.waterentity.config.WaterEntityConfig;
import com.qyik.waterentity.entity.EntityWaterTracker.EntityPhysicsData;
import com.qyik.waterentity.entity.EntityWaterTracker.WaterState;
import com.qyik.waterentity.util.PhysicsConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.List;

/**
 * Physics for dropped items and experience orbs on the water surface.
 *
 * <h3>Floating</h3>
 * Items and XP orbs float on the water surface, bobbing with wave motion.
 * Their vertical position tracks the local wave height using a spring-damper
 * system for smooth, natural-looking motion.
 *
 * <h3>Drifting</h3>
 * Items move with wave-induced surface currents. The drift direction
 * is derived from the wave gradient (items flow downhill on waves).
 * Optional wind drift adds a constant bias in the wind direction.
 *
 * <h3>Clustering</h3>
 * Items near each other on the water surface loosely attract, simulating
 * how floating objects tend to group together due to surface tension
 * effects and micro-currents between objects.
 *
 * <h3>Waterlogging</h3>
 * After a configurable time floating, items begin to slowly sink as
 * they become waterlogged. This prevents permanent item accumulation
 * on water surfaces.
 *
 * <h3>XP Orbs</h3>
 * Experience orbs always float (never waterlog) and drift toward the
 * nearest player when within collection range.
 */
public class FloatingItemPhysics {

    /**
     * Apply floating physics to a dropped ItemEntity.
     *
     * @param entity the item entity
     * @param data   the entity's water tracking data
     * @param config the mod configuration
     */
    public void applyItemPhysics(Entity entity, EntityPhysicsData data, WaterEntityConfig config) {
        double globalMult = config.getGlobalForceMultiplier();
        Vec3d velocity = entity.getVelocity();

        // --- Surface tracking (heave) ---
        // Item should sit on the water surface, bobbing with waves
        if (!Double.isNaN(data.waterSurfaceY) &&
                (data.state == WaterState.SURFACE || data.state == WaterState.SWIMMING)) {

            double targetY = data.waterSurfaceY + data.lastWaveHeight;
            double currentY = entity.getY();
            double heightError = targetY - currentY;

            // Check waterlogging: after configured time, item sinks
            boolean waterlogged = isWaterlogged(data, config);
            if (waterlogged) {
                // Slowly sink
                double sinkVel = -config.getItemSinkSpeed();
                entity.setVelocity(velocity.x * 0.95, sinkVel, velocity.z * 0.95);
                return;
            }

            // Spring-damper for surface tracking
            // Stiffer spring than boats (items are lighter, respond faster)
            double springK = 0.2 * globalMult;
            double dampingC = 0.5;
            double verticalForce = springK * heightError - dampingC * velocity.y;

            // Clamp to prevent launching items into the air
            verticalForce = Math.max(-0.1, Math.min(0.1, verticalForce));

            velocity = new Vec3d(velocity.x, velocity.y + verticalForce, velocity.z);
        }

        // --- Wave drift (horizontal) ---
        // Items drift with the wave surface current
        Vec3d waveForce = WaveForceCalculator.calculateWaveForce(
                entity.getX(), entity.getZ(),
                PhysicsConstants.estimateMass(entity),
                globalMult);

        double driftMult = config.getItemDriftSpeed();
        velocity = new Vec3d(
                velocity.x + waveForce.x * driftMult,
                velocity.y,
                velocity.z + waveForce.z * driftMult
        );

        // --- Wind drift (optional) ---
        if (config.isItemWindDriftEnabled()) {
            Vec3d windForce = getWindDrift(entity, config);
            velocity = velocity.add(windForce);
        }

        // --- Item clustering ---
        if (config.isItemClusteringEnabled() && data.ticksInWater % 5 == 0) {
            Vec3d clusterForce = calculateClusteringForce(entity, config);
            velocity = velocity.add(clusterForce);
        }

        // --- Water drag (slow items down on surface) ---
        // Surface drag is relatively high for flat items
        double dragFactor = 0.02 * globalMult;
        velocity = new Vec3d(
                velocity.x * (1.0 - dragFactor),
                velocity.y,
                velocity.z * (1.0 - dragFactor)
        );

        entity.setVelocity(velocity);
    }

    /**
     * Apply floating physics to an experience orb.
     *
     * XP orbs always float (never waterlog) and drift toward nearby
     * players when within collection range.
     *
     * @param entity the XP orb entity
     * @param data   the entity's water tracking data
     * @param config the mod configuration
     */
    public void applyXpOrbPhysics(Entity entity, EntityPhysicsData data, WaterEntityConfig config) {
        double globalMult = config.getGlobalForceMultiplier();
        Vec3d velocity = entity.getVelocity();

        // --- Surface tracking ---
        if (!Double.isNaN(data.waterSurfaceY)) {
            double targetY = data.waterSurfaceY + data.lastWaveHeight + 0.1; // float slightly above
            double currentY = entity.getY();
            double heightError = targetY - currentY;

            double springK = 0.25 * globalMult;
            double dampingC = 0.6;
            double verticalForce = springK * heightError - dampingC * velocity.y;
            verticalForce = Math.max(-0.08, Math.min(0.08, verticalForce));

            velocity = new Vec3d(velocity.x, velocity.y + verticalForce, velocity.z);
        }

        // --- Wave drift ---
        Vec3d waveForce = WaveForceCalculator.calculateWaveForce(
                entity.getX(), entity.getZ(),
                PhysicsConstants.estimateMass(entity),
                globalMult);

        velocity = new Vec3d(
                velocity.x + waveForce.x * 1.2, // XP orbs are very light, drift more
                velocity.y,
                velocity.z + waveForce.z * 1.2
        );

        // --- Player attraction ---
        // If a player is nearby, XP orb drifts toward them on the surface
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) {
            double distSq = entity.squaredDistanceTo(client.player);
            double attractRange = 8.0; // blocks
            if (distSq < attractRange * attractRange && distSq > 0.5) {
                double dist = Math.sqrt(distSq);
                Vec3d toPlayer = client.player.getPos().subtract(entity.getPos()).normalize();
                // Attraction strength increases as orb gets closer
                double attractStrength = 0.02 * (1.0 - dist / attractRange);
                velocity = new Vec3d(
                        velocity.x + toPlayer.x * attractStrength,
                        velocity.y,
                        velocity.z + toPlayer.z * attractStrength
                );
            }
        }

        // --- Light surface drag ---
        velocity = new Vec3d(
                velocity.x * 0.985,
                velocity.y,
                velocity.z * 0.985
        );

        entity.setVelocity(velocity);
    }

    /**
     * Check if an item has been floating long enough to become waterlogged.
     *
     * @param data   the entity's water tracking data
     * @param config the mod configuration
     * @return true if the item should start sinking
     */
    private boolean isWaterlogged(EntityPhysicsData data, WaterEntityConfig config) {
        int floatDuration = config.getItemFloatDurationTicks();
        if (floatDuration < 0) return false; // -1 means never sink
        int waterlogTime = config.getItemWaterloggingTimeTicks();
        return data.ticksInWater > waterlogTime;
    }

    /**
     * Calculate wind drift force for an item on the water surface.
     *
     * Uses the client world's weather/time to derive a pseudo-wind direction.
     * In a full implementation, this would query a wind system if available.
     *
     * @param entity the item entity
     * @param config the mod configuration
     * @return wind drift velocity delta
     */
    private Vec3d getWindDrift(Entity entity, WaterEntityConfig config) {
        World world = entity.getWorld();
        if (world == null) return Vec3d.ZERO;

        // Pseudo-wind based on world time (slowly rotating direction)
        long time = world.getTime();
        double windAngle = (time % 24000) / 24000.0 * Math.PI * 2.0;
        double windStrength = 0.001 * config.getItemWindDriftMultiplier();

        // Wind is stronger during rain
        if (world.isRaining()) {
            windStrength *= 2.0;
        }
        if (world.isThundering()) {
            windStrength *= 3.0;
        }

        return new Vec3d(
                Math.cos(windAngle) * windStrength,
                0,
                Math.sin(windAngle) * windStrength
        );
    }

    /**
     * Calculate a gentle attraction force toward nearby floating items.
     *
     * This simulates how floating objects on water tend to cluster together
     * due to surface tension effects and the Cheerios effect (meniscus
     * interactions between nearby floating objects).
     *
     * The force is very weak and only applies at short range.
     *
     * @param entity the item entity
     * @param config the mod configuration
     * @return clustering velocity delta
     */
    private Vec3d calculateClusteringForce(Entity entity, WaterEntityConfig config) {
        double range = config.getItemClusteringRange();
        if (range <= 0) return Vec3d.ZERO;

        World world = entity.getWorld();
        if (world == null) return Vec3d.ZERO;

        Box searchBox = entity.getBoundingBox().expand(range);
        List<Entity> nearby = world.getOtherEntities(entity, searchBox,
                e -> e instanceof ItemEntity && !e.isRemoved());

        if (nearby.isEmpty()) return Vec3d.ZERO;

        // Calculate center of mass of nearby items
        double cx = 0, cz = 0;
        for (Entity other : nearby) {
            cx += other.getX();
            cz += other.getZ();
        }
        cx /= nearby.size();
        cz /= nearby.size();

        // Weak attraction toward center of mass
        double dx = cx - entity.getX();
        double dz = cz - entity.getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);

        if (dist < 0.1 || dist > range) return Vec3d.ZERO;

        // Attraction strength: weak, falls off with distance
        double strength = 0.001 * (1.0 - dist / range);
        return new Vec3d(dx / dist * strength, 0, dz / dist * strength);
    }
}
