package com.qyik.waterentity.physics;

import com.qyik.waterentity.config.WaterEntityConfig;
import com.qyik.waterentity.entity.EntityClassifier.EntityCategory;
import com.qyik.waterentity.entity.EntityWaterTracker.EntityPhysicsData;
import com.qyik.waterentity.entity.EntityWaterTracker.WaterState;
import com.qyik.waterentity.util.PhysicsConstants;
import com.qyik.waterentity.util.WaterPhysicsBridge;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.WaterCreatureEntity;
import net.minecraft.entity.passive.FishEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;

/**
 * Physics for living entities (mobs and players) in water.
 *
 * Different entity types respond differently to wave forces:
 *
 * <h3>Aquatic Mobs (Fish, Dolphins, etc.)</h3>
 * Move naturally with wave currents. Wave forces are applied at full
 * strength and integrated into their swimming behavior. They ride
 * waves smoothly without fighting them.
 *
 * <h3>Passive Mobs (Cows, Sheep, etc.)</h3>
 * Poor swimmers that get pushed around by strong waves. Wave force
 * multiplier is higher than default because they don't actively
 * resist the current. They bob at the surface and drift.
 *
 * <h3>Hostile Mobs (Zombies, Skeletons, etc.)</h3>
 * Fight against the current to reach their target. Wave forces are
 * reduced by a resistance factor because they actively swim against
 * waves. Drowned and other aquatic hostiles are exceptions.
 *
 * <h3>Players</h3>
 * Receive moderate wave forces. Swimming with waves is faster,
 * swimming against waves is slower. The player retains control
 * but feels the water pushing them.
 *
 * <h3>Size Scaling</h3>
 * Larger entities are less affected by waves (more mass = more inertia).
 * A rabbit bobs wildly on waves; an iron golem barely notices.
 * Scaling follows inverse square root of mass.
 *
 * <h3>Drowning Behavior</h3>
 * Mobs that can't swim bob at the surface between sinking episodes.
 * Wave forces still push them horizontally during the bobbing phase.
 */
public class MobWaterPhysics {

    /**
     * Apply wave-aware physics to a living entity in water.
     *
     * @param entity   the living entity
     * @param data     the entity's water tracking data
     * @param category the entity's physics category
     * @param config   the mod configuration
     */
    public void applyPhysics(Entity entity, EntityPhysicsData data,
                              EntityCategory category, WaterEntityConfig config) {
        double globalMult = config.getGlobalForceMultiplier() * config.getMobForceMultiplier();
        double mass = PhysicsConstants.estimateMass(entity);

        // --- Size-dependent force scaling ---
        // Larger entities are less affected by waves.
        // Scale factor: 1/sqrt(mass/referenceMass), capped at [0.2, 2.0]
        double sizeScale = 1.0;
        if (config.isMobSizeScalingEnabled()) {
            double referenceMass = 70.0; // ~player mass
            sizeScale = Math.sqrt(referenceMass / Math.max(mass, 1.0));
            sizeScale = Math.max(0.2, Math.min(sizeScale, 2.0));
        }

        // --- Entity type force modifier ---
        double typeModifier = getTypeForceModifier(entity, category, config);

        // --- Wave push force ---
        Vec3d waveForce = WaveForceCalculator.calculateWaveForce(
                entity.getX(), entity.getZ(), mass, globalMult);

        double effectiveMult = sizeScale * typeModifier;
        double forceX = waveForce.x * effectiveMult;
        double forceZ = waveForce.z * effectiveMult;

        // --- Vertical behavior depends on swimming ability ---
        double forceY = 0;

        if (category == EntityCategory.AQUATIC_MOB && config.isMobAquaticNatural()) {
            // Aquatic mobs ride waves naturally: track wave surface height
            forceY = computeAquaticHeaveForce(entity, data, globalMult);
            // Also allow full wave vertical component
            forceY += waveForce.y * effectiveMult;
        } else if (data.state == WaterState.SURFACE) {
            // Non-aquatic mobs at surface: bob with waves
            forceY = computeSurfaceBobForce(entity, data, globalMult);
        } else if (data.state == WaterState.SWIMMING) {
            // Submerged non-aquatic: basic buoyancy push toward surface
            // This supplements vanilla's own buoyancy to make it wave-aware
            forceY = computeSubmersionBuoyancy(entity, data, mass, globalMult);
        }

        // --- Apply forces ---
        Vec3d velocity = entity.getVelocity();

        // For entities that fight the current, reduce force when moving against it
        if (entity instanceof HostileEntity && !(entity instanceof WaterCreatureEntity)) {
            Vec3d moveDir = velocity.normalize();
            Vec3d forceDir = new Vec3d(forceX, 0, forceZ);
            double forceMag = forceDir.length();
            if (forceMag > 0.0001) {
                forceDir = forceDir.normalize();
                // Dot product: +1 = force aligns with movement, -1 = opposes
                double alignment = moveDir.dotProduct(forceDir);
                // Reduce force that opposes movement by hostileResistance factor
                if (alignment < 0) {
                    double resistance = config.getMobHostileResistance();
                    forceX *= resistance;
                    forceZ *= resistance;
                }
            }
        }

        // --- Swimming with/against wave direction modifier ---
        // When swimming with waves, entities move faster; against, slower
        if (entity instanceof LivingEntity living && living.isSwimming()) {
            Vec3d swimDir = velocity.normalize();
            Vec3d waveDir = new Vec3d(waveForce.x, 0, waveForce.z);
            double waveMag = waveDir.length();
            if (waveMag > 0.0001) {
                waveDir = waveDir.normalize();
                double alignment = swimDir.dotProduct(waveDir);
                // Boost or reduce swim speed based on alignment
                // alignment: +1 = with waves, -1 = against waves
                double speedMod = 1.0 + alignment * 0.15 * globalMult;
                speedMod = Math.max(0.7, Math.min(speedMod, 1.3));

                forceX += velocity.x * (speedMod - 1.0);
                forceZ += velocity.z * (speedMod - 1.0);
            }
        }

        // --- Drag in water ---
        double cd = PhysicsConstants.getDragCoefficient(entity);
        double area = PhysicsConstants.estimateCrossSection(entity);
        double submersionFrac = data.submersionDepth / Math.max(entity.getHeight(), 0.1);
        submersionFrac = Math.min(submersionFrac, 1.0);

        double dragFactor = 0.5 * PhysicsConstants.WATER_DENSITY * cd * area / mass;
        double tickSq = PhysicsConstants.TICK_SECONDS * PhysicsConstants.TICK_SECONDS;
        dragFactor *= tickSq * submersionFrac * globalMult;

        // Apply drag (reduce existing velocity)
        double dragX = -Math.signum(velocity.x) * velocity.x * velocity.x * dragFactor;
        double dragZ = -Math.signum(velocity.z) * velocity.z * velocity.z * dragFactor;

        // Clamp drag to not reverse direction
        if (Math.abs(dragX) > Math.abs(velocity.x)) dragX = -velocity.x * 0.1;
        if (Math.abs(dragZ) > Math.abs(velocity.z)) dragZ = -velocity.z * 0.1;

        entity.setVelocity(
                velocity.x + forceX + dragX,
                velocity.y + forceY,
                velocity.z + forceZ + dragZ
        );

        // --- Splash from knocked-back entities ---
        // If a mob was just knocked back into water with high speed, create a splash wave
        if (data.ticksInWater <= 2 && data.lastSpeedAtEntry > 0.5) {
            double splashAmp = data.lastSpeedAtEntry * Math.sqrt(mass / 100.0) * 0.08;
            WaterPhysicsBridge.disturb(entity.getX(), entity.getZ(), Math.min(splashAmp, 1.0));
        }
    }

    /**
     * Get the force multiplier for this entity type.
     *
     * @param entity   the entity
     * @param category the physics category
     * @param config   the mod configuration
     * @return force multiplier (1.0 = normal)
     */
    private double getTypeForceModifier(Entity entity, EntityCategory category,
                                         WaterEntityConfig config) {
        if (category == EntityCategory.AQUATIC_MOB) {
            // Aquatic mobs move with water naturally
            return config.isMobAquaticNatural() ? 1.5 : 0.5;
        }
        if (entity instanceof PassiveEntity) {
            return config.getMobPassivePushMultiplier();
        }
        if (entity instanceof HostileEntity) {
            return config.getMobHostileResistance();
        }
        if (entity instanceof PlayerEntity) {
            return 0.8; // players have moderate wave influence
        }
        return 1.0;
    }

    /**
     * Compute the vertical heave force for aquatic mobs to ride waves naturally.
     * Uses a soft spring toward the wave surface.
     */
    private double computeAquaticHeaveForce(Entity entity, EntityPhysicsData data,
                                             double globalMult) {
        if (Double.isNaN(data.waterSurfaceY)) return 0;

        // Aquatic mobs should follow wave height at their preferred depth
        // Most fish swim slightly below surface
        double preferredDepth = -0.5; // blocks below surface
        double targetY = data.waterSurfaceY + data.lastWaveHeight + preferredDepth;
        double error = targetY - entity.getY();

        double springK = 0.05 * globalMult;
        double damping = 0.3;
        return springK * error - damping * entity.getVelocity().y;
    }

    /**
     * Compute vertical bobbing force for entities at the water surface.
     * Makes mobs bob up and down with wave motion.
     */
    private double computeSurfaceBobForce(Entity entity, EntityPhysicsData data,
                                           double globalMult) {
        if (Double.isNaN(data.waterSurfaceY)) return 0;

        // Target: entity at surface level (feet at water line)
        double targetY = data.waterSurfaceY + data.lastWaveHeight;
        double error = targetY - entity.getY();

        // Moderate spring - enough to bob but not launch out of water
        double springK = 0.08 * globalMult;
        double damping = 0.4;
        double force = springK * error - damping * entity.getVelocity().y;

        // Clamp to prevent launching
        return Math.max(-0.06, Math.min(0.06, force));
    }

    /**
     * Compute buoyancy force for submerged non-aquatic entities.
     * Pushes them toward the surface based on submersion depth.
     */
    private double computeSubmersionBuoyancy(Entity entity, EntityPhysicsData data,
                                              double mass, double globalMult) {
        double submersion = data.submersionDepth / Math.max(entity.getHeight(), 0.1);
        submersion = Math.min(submersion, 1.0);

        // Volume displaced
        double volume = entity.getWidth() * entity.getWidth() * entity.getHeight() * submersion;

        // Buoyancy: rho_water * g * V_displaced
        double buoyancyForce = PhysicsConstants.WATER_DENSITY * PhysicsConstants.GRAVITY_MS2 * volume;
        double weight = mass * PhysicsConstants.GRAVITY_MS2;
        double netForce = buoyancyForce - weight;

        // Convert to blocks/tick^2
        double accel = netForce / mass;
        double tickSq = PhysicsConstants.TICK_SECONDS * PhysicsConstants.TICK_SECONDS;

        return accel * tickSq * globalMult;
    }
}
