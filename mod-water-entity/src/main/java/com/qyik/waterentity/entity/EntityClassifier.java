package com.qyik.waterentity.entity;

import net.minecraft.entity.Entity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.WaterCreatureEntity;
import net.minecraft.entity.passive.FishEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.entity.vehicle.BoatEntity;

/**
 * Classifies entities into physics behavior categories.
 *
 * Each category determines which physics handler processes the entity:
 * - BOAT: {@link com.qyik.waterentity.physics.BoatPhysics} (hull dynamics, wake)
 * - ITEM: {@link com.qyik.waterentity.physics.FloatingItemPhysics} (float, drift, sink)
 * - XP_ORB: {@link com.qyik.waterentity.physics.FloatingItemPhysics} (always float)
 * - AQUATIC_MOB: {@link com.qyik.waterentity.physics.MobWaterPhysics} (natural movement)
 * - LIVING_ENTITY: {@link com.qyik.waterentity.physics.MobWaterPhysics} (buoyancy + push)
 * - FALLING_BLOCK: splash on entry, then standard sinking
 * - PROJECTILE: skipped entirely (arrows/tridents handle their own water physics)
 * - OTHER: generic buoyancy only
 */
public final class EntityClassifier {

    /**
     * Physics behavior category for an entity.
     */
    public enum EntityCategory {
        /** Boat: specialized hull physics with pitch/roll/wake. */
        BOAT,
        /** Dropped item: floats, drifts, eventually sinks. */
        ITEM,
        /** Experience orb: always floats, bobs with waves. */
        XP_ORB,
        /** Aquatic mob (fish, dolphins, etc.): moves naturally with water. */
        AQUATIC_MOB,
        /** Living entity (players, mobs): standard buoyancy and wave push. */
        LIVING_ENTITY,
        /** Falling block (sand, gravel): splash on entry, then sink. */
        FALLING_BLOCK,
        /** Projectile (arrows, tridents): skip water entity physics. */
        PROJECTILE,
        /** Anything else: minimal generic buoyancy. */
        OTHER
    }

    private EntityClassifier() {}

    /**
     * Classify an entity into its physics behavior category.
     *
     * Classification order matters - more specific types are checked first
     * to avoid misclassification (e.g., FishEntity extends LivingEntity).
     *
     * @param entity the entity to classify
     * @return the physics category
     */
    public static EntityCategory classify(Entity entity) {
        if (entity instanceof BoatEntity) {
            return EntityCategory.BOAT;
        }
        if (entity instanceof ItemEntity) {
            return EntityCategory.ITEM;
        }
        if (entity instanceof ExperienceOrbEntity) {
            return EntityCategory.XP_ORB;
        }
        if (entity instanceof ProjectileEntity) {
            return EntityCategory.PROJECTILE;
        }
        if (entity instanceof FallingBlockEntity) {
            return EntityCategory.FALLING_BLOCK;
        }
        if (entity instanceof FishEntity || entity instanceof WaterCreatureEntity) {
            return EntityCategory.AQUATIC_MOB;
        }
        if (entity instanceof LivingEntity) {
            return EntityCategory.LIVING_ENTITY;
        }
        return EntityCategory.OTHER;
    }

    /**
     * Check if this entity category should receive wave force physics.
     *
     * @param category the category
     * @return true if wave forces should be applied
     */
    public static boolean receivesWaveForces(EntityCategory category) {
        return switch (category) {
            case BOAT, ITEM, XP_ORB, AQUATIC_MOB, LIVING_ENTITY, FALLING_BLOCK -> true;
            case PROJECTILE, OTHER -> false;
        };
    }

    /**
     * Check if this entity category should generate splashes on water entry.
     *
     * @param category the category
     * @return true if splashes should be generated
     */
    public static boolean generatesSplash(EntityCategory category) {
        return switch (category) {
            case BOAT, ITEM, LIVING_ENTITY, FALLING_BLOCK -> true;
            case XP_ORB, AQUATIC_MOB, PROJECTILE, OTHER -> false;
        };
    }

    /**
     * Check if this entity category should float on the water surface.
     *
     * @param category the category
     * @return true if the entity naturally floats
     */
    public static boolean naturallyFloats(EntityCategory category) {
        return switch (category) {
            case BOAT, ITEM, XP_ORB -> true;
            default -> false;
        };
    }
}
