package com.qyik.waterentity.entity;

import com.qyik.waterentity.util.WaterPhysicsBridge;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Tracks water interaction state for all entities in range.
 *
 * Each entity is assigned a {@link WaterState} that determines which
 * physics apply and when splash events fire. State transitions are
 * detected each tick by comparing the entity's position to the wave
 * surface height.
 *
 * Per-entity physics data (velocity in water, submersion depth, time
 * in water) is stored in {@link EntityPhysicsData} instances and
 * persists across ticks for smooth simulation.
 */
public class EntityWaterTracker {

    /**
     * Water interaction state for an entity.
     */
    public enum WaterState {
        /** Entity is not touching water. */
        DRY,
        /** Entity just entered water this tick (splash trigger). */
        ENTERING,
        /** Entity is fully submerged and swimming. */
        SWIMMING,
        /** Entity is at the water surface (partially submerged). */
        SURFACE,
        /** Entity just left water this tick (exit splash trigger). */
        EXITING
    }

    /**
     * Per-entity physics data that persists across ticks.
     */
    public static class EntityPhysicsData {
        public WaterState state = WaterState.DRY;
        public WaterState previousState = WaterState.DRY;
        public double lastWaveHeight = 0.0;
        public double waterSurfaceY = Double.NaN;
        public double submersionDepth = 0.0;
        public Vec3d waterVelocity = Vec3d.ZERO;
        public int ticksInWater = 0;
        public int ticksSinceEntry = 0;
        public double lastSpeedAtEntry = 0.0;
        public boolean justTransitioned = false;

        /**
         * Reset to dry state.
         */
        public void reset() {
            previousState = state;
            state = WaterState.DRY;
            submersionDepth = 0.0;
            waterVelocity = Vec3d.ZERO;
            ticksInWater = 0;
            lastWaveHeight = 0.0;
            waterSurfaceY = Double.NaN;
            justTransitioned = false;
        }
    }

    private final Map<Integer, EntityPhysicsData> trackedEntities = new HashMap<>();

    /** Maximum number of ticks to keep tracking data for an entity not seen. */
    private static final int STALE_CLEANUP_TICKS = 100;
    private int cleanupCounter = 0;

    /**
     * Update the water state for an entity based on its current position
     * and the wave simulation height.
     *
     * @param entity the entity to update
     * @param world  the client world
     * @return the updated physics data, or null if entity should be skipped
     */
    public EntityPhysicsData update(Entity entity, World world) {
        int id = entity.getId();
        EntityPhysicsData data = trackedEntities.computeIfAbsent(id, k -> new EntityPhysicsData());

        // Find water surface at entity position
        double surfaceY = WaterPhysicsBridge.getWaterSurfaceY(
                world, entity.getX(), entity.getY() + entity.getHeight(), entity.getZ());

        if (Double.isNaN(surfaceY)) {
            // No water found near entity
            if (data.state != WaterState.DRY) {
                data.previousState = data.state;
                data.state = WaterState.EXITING;
                data.justTransitioned = true;
            } else {
                data.justTransitioned = false;
                data.state = WaterState.DRY;
            }
            data.waterSurfaceY = Double.NaN;
            return data;
        }

        // Get wave height offset at entity position
        double waveHeight = WaterPhysicsBridge.getWaveHeight(entity.getX(), entity.getZ());
        double effectiveSurfaceY = surfaceY + waveHeight;
        data.waterSurfaceY = effectiveSurfaceY;
        data.lastWaveHeight = waveHeight;

        // Calculate submersion: how much of the entity is below the water surface
        double entityBottom = entity.getY();
        double entityTop = entity.getY() + entity.getHeight();
        double submersion = effectiveSurfaceY - entityBottom;
        data.submersionDepth = Math.max(0.0, Math.min(submersion, entity.getHeight()));

        // Determine state
        data.previousState = data.state;
        WaterState newState;

        if (data.submersionDepth <= 0.0) {
            // Entity is above water surface
            if (data.state != WaterState.DRY && data.state != WaterState.EXITING) {
                newState = WaterState.EXITING;
            } else {
                newState = WaterState.DRY;
            }
        } else if (data.submersionDepth >= entity.getHeight() * 0.9) {
            // Entity is fully submerged
            if (data.state == WaterState.DRY || data.state == WaterState.EXITING) {
                newState = WaterState.ENTERING;
                data.lastSpeedAtEntry = entity.getVelocity().length();
            } else {
                newState = WaterState.SWIMMING;
            }
        } else {
            // Entity is partially submerged (at surface)
            if (data.state == WaterState.DRY || data.state == WaterState.EXITING) {
                newState = WaterState.ENTERING;
                data.lastSpeedAtEntry = entity.getVelocity().length();
            } else {
                newState = WaterState.SURFACE;
            }
        }

        data.justTransitioned = (newState != data.previousState);
        data.state = newState;

        // Update counters
        if (newState != WaterState.DRY && newState != WaterState.EXITING) {
            data.ticksInWater++;
            data.ticksSinceEntry++;
        } else {
            data.ticksInWater = 0;
            if (newState == WaterState.DRY) {
                data.ticksSinceEntry = 0;
            }
        }

        return data;
    }

    /**
     * Get the physics data for an entity without updating it.
     *
     * @param entityId the entity's network ID
     * @return the physics data, or null if not tracked
     */
    public EntityPhysicsData getData(int entityId) {
        return trackedEntities.get(entityId);
    }

    /**
     * Remove tracking data for an entity (call on entity removal).
     *
     * @param entityId the entity's network ID
     */
    public void remove(int entityId) {
        trackedEntities.remove(entityId);
    }

    /**
     * Periodic cleanup of stale tracking data for entities that
     * no longer exist in the world.
     *
     * @param world the client world for entity existence checks
     */
    public void cleanup(World world) {
        cleanupCounter++;
        if (cleanupCounter < STALE_CLEANUP_TICKS) return;
        cleanupCounter = 0;

        Iterator<Map.Entry<Integer, EntityPhysicsData>> it = trackedEntities.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, EntityPhysicsData> entry = it.next();
            Entity entity = world.getEntityById(entry.getKey());
            if (entity == null || entity.isRemoved()) {
                it.remove();
            }
        }
    }

    /**
     * @return the number of currently tracked entities
     */
    public int getTrackedCount() {
        return trackedEntities.size();
    }

    /**
     * Clear all tracking data (e.g., on world unload).
     */
    public void clear() {
        trackedEntities.clear();
    }
}
