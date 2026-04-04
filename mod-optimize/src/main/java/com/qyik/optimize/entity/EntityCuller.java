package com.qyik.optimize.entity;

import com.qyik.optimize.config.OptimizeConfig;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Entity culling and LOD system.
 *
 * Optimization technique:
 *   Vanilla renders every entity within render distance regardless of visibility.
 *   In crowded areas (farms, mob grinders, villages) this causes severe lag.
 *
 *   This culler applies multiple checks in cheapest-to-most-expensive order:
 *   1. Distance check (squared distance, no sqrt) - O(1)
 *   2. Behind-camera check (dot product) - O(1)
 *   3. Frustum check (already done by vanilla, but we pre-filter)
 *   4. Tick rate reduction for distant entities
 *
 *   Each check that passes prevents the more expensive rendering code from running.
 */
public class EntityCuller {

    private final OptimizeConfig config;

    // Camera state
    private double camX, camY, camZ;
    private float camYaw, camPitch;
    private double lookDirX, lookDirY, lookDirZ;

    // Squared thresholds (avoid sqrt)
    private double renderDistSq;
    private double lodDistSq;

    // Current tick counter for tick reduction
    private int currentTick = 0;

    public EntityCuller(OptimizeConfig config) {
        this.config = config;
        recalcThresholds();
    }

    private void recalcThresholds() {
        renderDistSq = config.getEntityRenderDistance() * config.getEntityRenderDistance();
        lodDistSq = config.getEntityLodSimplifiedDistance() * config.getEntityLodSimplifiedDistance();
    }

    /**
     * Update camera position and direction for culling calculations.
     */
    public void updateCamera(double x, double y, double z, float yaw, float pitch) {
        this.camX = x;
        this.camY = y;
        this.camZ = z;
        this.camYaw = yaw;
        this.camPitch = pitch;

        // Compute look direction vector from yaw/pitch
        float yawRad = yaw * (float)(Math.PI / 180.0);
        float pitchRad = pitch * (float)(Math.PI / 180.0);
        this.lookDirX = -MathHelper.sin(yawRad) * MathHelper.cos(pitchRad);
        this.lookDirY = -MathHelper.sin(pitchRad);
        this.lookDirZ = MathHelper.cos(yawRad) * MathHelper.cos(pitchRad);
    }

    /**
     * Increment tick counter. Called once per game tick.
     */
    public void tick() {
        currentTick++;
    }

    /**
     * Determine if an entity should be rendered this frame.
     *
     * @return true if the entity should be rendered, false if culled
     */
    public boolean shouldRender(Entity entity) {
        if (!config.isEntityCullingEnabled()) return true;

        double dx = entity.getX() - camX;
        double dy = entity.getY() - camY;
        double dz = entity.getZ() - camZ;
        double distSq = dx * dx + dy * dy + dz * dz;

        // 1. Distance culling - cheapest check
        if (distSq > renderDistSq) {
            return false;
        }

        // 2. Behind-camera culling
        //    Compute dot product of (entity - camera) and look direction.
        //    If negative, entity is behind the camera.
        //    Use configurable angle threshold for peripheral vision.
        double dist = Math.sqrt(distSq);
        if (dist > 1.0) {
            double normDx = dx / dist;
            double normDy = dy / dist;
            double normDz = dz / dist;
            double dot = normDx * lookDirX + normDy * lookDirY + normDz * lookDirZ;

            // Convert angle threshold to cosine for comparison
            double cosThreshold = Math.cos(
                Math.toRadians(config.getEntityBehindCullAngle())
            );

            if (dot < cosThreshold) {
                return false; // Entity is behind or far to the side
            }
        }

        // Entity passes all culling checks
        return true;
    }

    /**
     * Determine the LOD level for an entity.
     *
     * @return 0 = full detail, 1 = simplified (fewer polygons, skip shadow),
     *         2 = billboard (single textured quad facing camera)
     */
    public int getEntityLOD(Entity entity) {
        if (!config.isEntityLodEnabled()) return 0;

        double dx = entity.getX() - camX;
        double dy = entity.getY() - camY;
        double dz = entity.getZ() - camZ;
        double distSq = dx * dx + dy * dy + dz * dz;

        if (distSq <= lodDistSq) {
            return 0; // Full detail
        } else if (distSq <= lodDistSq * 4.0) {
            return 1; // Simplified model
        } else {
            return 2; // Billboard
        }
    }

    /**
     * Determine if a distant entity should be ticked this game tick.
     * Reduces tick rate for far-away entities to save CPU.
     *
     * @return true if the entity should process its tick, false to skip
     */
    public boolean shouldTick(Entity entity) {
        if (!config.isEntityTickReduction()) return true;

        double dx = entity.getX() - camX;
        double dz = entity.getZ() - camZ;
        double distSq = dx * dx + dz * dz;

        // Within priority radius: always tick
        double priorityDist = config.getEntityRenderDistance() * 0.25;
        if (distSq <= priorityDist * priorityDist) {
            return true;
        }

        // Medium distance: tick every 2nd tick
        double mediumDist = config.getEntityRenderDistance() * 0.5;
        if (distSq <= mediumDist * mediumDist) {
            return (currentTick % 2) == (entity.getId() % 2);
        }

        // Far distance: tick every Nth tick based on config
        int interval = config.getDistantEntityTickInterval();
        return (currentTick % interval) == (entity.getId() % interval);
    }

    /**
     * Get the squared distance from camera to an entity.
     * Exposed for use by mixins that need distance info.
     */
    public double getDistanceSq(Entity entity) {
        double dx = entity.getX() - camX;
        double dy = entity.getY() - camY;
        double dz = entity.getZ() - camZ;
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * Check if entity is within a specific distance.
     */
    public boolean isWithinDistance(Entity entity, double distance) {
        return getDistanceSq(entity) <= distance * distance;
    }
}
