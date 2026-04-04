package com.qyik.waterentity.physics;

import com.qyik.waterentity.QyikWaterEntity;
import com.qyik.waterentity.config.WaterEntityConfig;
import com.qyik.waterentity.entity.EntityClassifier;
import com.qyik.waterentity.entity.EntityClassifier.EntityCategory;
import com.qyik.waterentity.entity.EntityWaterTracker;
import com.qyik.waterentity.entity.EntityWaterTracker.EntityPhysicsData;
import com.qyik.waterentity.entity.EntityWaterTracker.WaterState;
import com.qyik.waterentity.util.PhysicsConstants;
import com.qyik.waterentity.util.WaterPhysicsBridge;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Main physics system that applies water forces to entities each tick.
 *
 * For each entity within simulation distance that is touching water,
 * this system:
 * <ol>
 *   <li>Queries wave heights from the qyik-water WaveSimulation</li>
 *   <li>Calculates buoyancy force (Archimedes' principle)</li>
 *   <li>Calculates wave push force (from wave surface gradient)</li>
 *   <li>Calculates drag force (opposes motion)</li>
 *   <li>Applies surface tension for small entities</li>
 *   <li>Sums all forces and applies as entity motion delta</li>
 * </ol>
 *
 * Specialized physics for specific entity types are delegated to
 * {@link BoatPhysics}, {@link FloatingItemPhysics}, and {@link MobWaterPhysics}.
 */
public class BuoyancySystem {

    private final EntityWaterTracker tracker;
    private final SplashGenerator splashGenerator;
    private final BoatPhysics boatPhysics;
    private final FloatingItemPhysics floatingItemPhysics;
    private final MobWaterPhysics mobWaterPhysics;

    private int tickCounter = 0;

    public BuoyancySystem() {
        this.tracker = new EntityWaterTracker();
        this.splashGenerator = new SplashGenerator();
        this.boatPhysics = new BoatPhysics();
        this.floatingItemPhysics = new FloatingItemPhysics();
        this.mobWaterPhysics = new MobWaterPhysics();
    }

    /**
     * Called every client tick to update water physics for all nearby entities.
     *
     * @param client the Minecraft client instance
     */
    public void tick(MinecraftClient client) {
        if (client.world == null || client.player == null) return;

        WaterEntityConfig config = QyikWaterEntity.getInstance().getConfig();

        // Respect tick rate config (skip ticks for performance)
        tickCounter++;
        if (tickCounter % config.getTickRate() != 0) return;

        World world = client.world;
        double simDist = config.getSimulationDistance() * 16.0; // chunks to blocks

        // Gather entities within simulation distance
        Vec3d playerPos = client.player.getPos();
        Box searchBox = new Box(
                playerPos.x - simDist, playerPos.y - 16, playerPos.z - simDist,
                playerPos.x + simDist, playerPos.y + 16, playerPos.z + simDist
        );

        List<Entity> entities = world.getOtherEntities(null, searchBox, e -> !e.isRemoved());

        // Sort by distance to player (process nearest first, for performance cap)
        entities.sort(Comparator.comparingDouble(e -> e.squaredDistanceTo(playerPos)));

        // Cap entity count for performance
        int maxEntities = config.getMaxAffectedEntities();
        int processedCount = 0;

        for (Entity entity : entities) {
            if (processedCount >= maxEntities) break;

            EntityCategory category = EntityClassifier.classify(entity);
            if (category == EntityCategory.PROJECTILE) continue;

            // Skip invisible entities if configured
            if (config.isSkipInvisibleEntities() && entity.isInvisible()) continue;

            // Update water tracking state
            EntityPhysicsData data = tracker.update(entity, world);
            if (data == null) continue;

            // Process splash events on state transitions
            if (data.justTransitioned) {
                splashGenerator.processSplash(entity, data, category);
            } else if (data.state == WaterState.SWIMMING || data.state == WaterState.SURFACE) {
                // Continuous swim disturbance
                splashGenerator.processSplash(entity, data, category);
            }

            // Apply physics only if entity is in water
            if (data.state == WaterState.DRY || data.state == WaterState.EXITING) {
                processedCount++;
                continue;
            }

            // Delegate to specialized physics handler
            switch (category) {
                case BOAT -> {
                    if (config.isBoatPhysicsEnabled()) {
                        boatPhysics.applyPhysics((BoatEntity) entity, data, config);
                    }
                }
                case ITEM -> {
                    if (config.isItemPhysicsEnabled()) {
                        floatingItemPhysics.applyItemPhysics(entity, data, config);
                    }
                }
                case XP_ORB -> {
                    if (config.isItemPhysicsEnabled()) {
                        floatingItemPhysics.applyXpOrbPhysics(entity, data, config);
                    }
                }
                case AQUATIC_MOB, LIVING_ENTITY -> {
                    if (config.isMobPhysicsEnabled()) {
                        mobWaterPhysics.applyPhysics(entity, data, category, config);
                    }
                }
                case FALLING_BLOCK -> {
                    // Falling blocks just get basic buoyancy until they break
                    applyGenericBuoyancy(entity, data, config);
                }
                case OTHER -> {
                    applyGenericBuoyancy(entity, data, config);
                }
                default -> {}
            }

            processedCount++;
        }

        // Cleanup stale tracking data
        tracker.cleanup(world);
    }

    /**
     * Apply generic buoyancy and wave forces to an entity.
     * This is the base physics that all entity types share.
     * Specialized handlers layer additional behavior on top.
     *
     * @param entity the entity
     * @param data   the entity's water tracking data
     * @param config the mod configuration
     */
    public void applyGenericBuoyancy(Entity entity, EntityPhysicsData data, WaterEntityConfig config) {
        double mass = PhysicsConstants.estimateMass(entity);
        double globalMult = config.getGlobalForceMultiplier();

        Vec3d currentVelocity = entity.getVelocity();
        double dx = 0, dy = 0, dz = 0;

        // --- Buoyancy (Archimedes' Principle) ---
        // F_buoyancy = rho_water * g * V_displaced (upward)
        // V_displaced = entity_cross_section * submersion_depth
        double submersionFraction = data.submersionDepth / Math.max(entity.getHeight(), 0.1);
        submersionFraction = Math.min(submersionFraction, 1.0);

        if (submersionFraction > PhysicsConstants.MIN_SUBMERSION_FOR_BUOYANCY) {
            double entityVolume = entity.getWidth() * entity.getWidth() * entity.getHeight();
            double displacedVolume = entityVolume * submersionFraction;

            // Buoyancy force in N: F = rho * g * V
            double buoyancyForce = PhysicsConstants.WATER_DENSITY
                    * PhysicsConstants.GRAVITY_MS2
                    * displacedVolume;

            // Weight: F_gravity = mass * g
            double weight = mass * PhysicsConstants.GRAVITY_MS2;

            // Net upward force, converted to acceleration then to blocks/tick^2
            double netUpwardForce = buoyancyForce - weight;
            double acceleration = netUpwardForce / mass;

            // Convert m/s^2 to blocks/tick^2
            double tickSq = PhysicsConstants.TICK_SECONDS * PhysicsConstants.TICK_SECONDS;
            dy += acceleration * tickSq * globalMult;
        }

        // --- Surface Tension ---
        // Small entities experience a restoring force toward the water surface
        if (PhysicsConstants.hasSurfaceTension(entity) && data.state == WaterState.SURFACE) {
            double surfaceOffset = data.waterSurfaceY - entity.getY();
            // Spring-like force toward surface: F = -k * displacement
            double tensionForce = surfaceOffset * PhysicsConstants.SURFACE_TENSION_FORCE;
            dy += tensionForce * globalMult;
        }

        // --- Wave Push Force ---
        if (EntityClassifier.receivesWaveForces(EntityClassifier.classify(entity))) {
            Vec3d waveForce = WaveForceCalculator.calculateWaveForce(
                    entity.getX(), entity.getZ(), mass, globalMult);
            dx += waveForce.x;
            dy += waveForce.y;
            dz += waveForce.z;
        }

        // --- Drag Force ---
        // F_drag = -0.5 * rho * v^2 * Cd * A * sign(v)
        // Applied per-axis to oppose motion
        double cd = PhysicsConstants.getDragCoefficient(entity);
        double area = PhysicsConstants.estimateCrossSection(entity);
        double dragFactor = 0.5 * PhysicsConstants.WATER_DENSITY * cd * area / mass;
        double tickSq = PhysicsConstants.TICK_SECONDS * PhysicsConstants.TICK_SECONDS;
        dragFactor *= tickSq; // convert to blocks/tick^2 per (blocks/tick)^2

        // Only apply drag in water (proportional to submersion)
        dragFactor *= submersionFraction;

        double vx = currentVelocity.x;
        double vy = currentVelocity.y;
        double vz = currentVelocity.z;

        dx -= Math.signum(vx) * vx * vx * dragFactor * globalMult;
        dy -= Math.signum(vy) * vy * vy * dragFactor * globalMult * 0.5; // less vertical drag
        dz -= Math.signum(vz) * vz * vz * dragFactor * globalMult;

        // --- Apply combined force as velocity delta ---
        entity.setVelocity(
                currentVelocity.x + dx,
                currentVelocity.y + dy,
                currentVelocity.z + dz
        );
    }

    /**
     * Get the entity water tracker for external access (used by mixins).
     *
     * @return the entity water tracker
     */
    public EntityWaterTracker getTracker() {
        return tracker;
    }

    /**
     * Get the splash generator for external access.
     *
     * @return the splash generator
     */
    public SplashGenerator getSplashGenerator() {
        return splashGenerator;
    }

    /**
     * Get the boat physics handler.
     *
     * @return the boat physics handler
     */
    public BoatPhysics getBoatPhysics() {
        return boatPhysics;
    }

    /**
     * Get the floating item physics handler.
     *
     * @return the floating item physics handler
     */
    public FloatingItemPhysics getFloatingItemPhysics() {
        return floatingItemPhysics;
    }

    /**
     * Get the mob water physics handler.
     *
     * @return the mob water physics handler
     */
    public MobWaterPhysics getMobWaterPhysics() {
        return mobWaterPhysics;
    }

    /**
     * Clear all tracking data (e.g., on world change).
     */
    public void reset() {
        tracker.clear();
        tickCounter = 0;
    }
}
