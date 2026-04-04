package com.qyik.waterentity.util;

import net.minecraft.entity.Entity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.WaterCreatureEntity;
import net.minecraft.entity.passive.FishEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.entity.vehicle.BoatEntity;

/**
 * Physical constants and entity-specific parameter estimates for
 * the water entity physics simulation.
 *
 * All values are in Minecraft-adapted SI-like units where:
 *   - 1 block = 1 meter
 *   - 1 tick = 0.05 seconds (20 ticks/sec)
 *   - Gravity = 0.04 blocks/tick^2 (vanilla default for most entities)
 *
 * Masses are rough estimates based on entity bounding box volume
 * and assumed density. These affect buoyancy, wave push, and drag.
 */
public final class PhysicsConstants {

    private PhysicsConstants() {}

    // --- Fundamental Constants ---

    /** Water density in kg/m^3 (real: 1000, we scale for gameplay feel). */
    public static final double WATER_DENSITY = 1000.0;

    /** Gravitational acceleration in blocks/tick^2 (vanilla entity gravity). */
    public static final double GRAVITY_BLOCKS_PER_TICK_SQ = 0.04;

    /** Gravitational acceleration in m/s^2 for force calculations. */
    public static final double GRAVITY_MS2 = 9.81;

    /** Conversion factor: ticks to seconds. */
    public static final double TICK_SECONDS = 0.05;

    /** Conversion factor: blocks/tick to m/s. */
    public static final double BPT_TO_MS = 1.0 / TICK_SECONDS; // 20.0

    // --- Drag Coefficients ---

    /**
     * Drag coefficient for a blunt body in water (like a cube/player).
     * Real-world CD for a cube ~1.05, sphere ~0.47.
     * We use a moderate value for general entities.
     */
    public static final double DRAG_COEFFICIENT_DEFAULT = 0.8;

    /** Drag coefficient for streamlined bodies (boats, fish). */
    public static final double DRAG_COEFFICIENT_STREAMLINED = 0.3;

    /** Drag coefficient for flat objects (items on surface). */
    public static final double DRAG_COEFFICIENT_FLAT = 1.2;

    // --- Buoyancy Parameters ---

    /** Minimum submersion fraction before buoyancy applies (0.0 = surface touch). */
    public static final double MIN_SUBMERSION_FOR_BUOYANCY = 0.05;

    /**
     * Surface tension force magnitude for small entities.
     * Prevents items and XP orbs from oscillating through the surface.
     * Acts as a restoring force toward the water surface.
     */
    public static final double SURFACE_TENSION_FORCE = 0.015;

    /** Maximum surface tension applies to entities with volume below this (m^3). */
    public static final double SURFACE_TENSION_MAX_VOLUME = 0.125; // 0.5^3

    // --- Wave Force Parameters ---

    /** Base multiplier for wave gradient -> entity force conversion. */
    public static final double WAVE_FORCE_BASE_MULTIPLIER = 2.5;

    /** Wave lift force multiplier (from concavity/second derivative). */
    public static final double WAVE_LIFT_MULTIPLIER = 0.8;

    /** Sampling distance for finite-difference gradient calculation (blocks). */
    public static final double GRADIENT_SAMPLE_DISTANCE = 0.5;

    // --- Boat Parameters ---

    /** Boat mass estimate in kg. A small wooden boat ~200kg. */
    public static final double BOAT_MASS = 200.0;

    /** Boat hull length in blocks (bow to stern). */
    public static final double BOAT_LENGTH = 1.375;

    /** Boat hull width in blocks (port to starboard). */
    public static final double BOAT_WIDTH = 1.375;

    /** Boat hull draft (submerged depth when resting) in blocks. */
    public static final double BOAT_DRAFT = 0.3;

    /** Distance from boat center to sample points (bow/stern). */
    public static final double BOAT_SAMPLE_OFFSET_LONG = 0.6;

    /** Distance from boat center to sample points (port/starboard). */
    public static final double BOAT_SAMPLE_OFFSET_LAT = 0.5;

    /** Wake amplitude factor: wake_amp = speed * this value. */
    public static final double WAKE_AMPLITUDE_FACTOR = 0.15;

    /** Wake angle in radians (half-angle of the V). Real Kelvin wake = 19.47 deg. */
    public static final double WAKE_HALF_ANGLE = Math.toRadians(19.47);

    // --- Entity Mass Estimates ---

    /**
     * Estimate the effective mass of an entity for physics calculations.
     * Based on bounding box volume and assumed density.
     *
     * @param entity the entity
     * @return estimated mass in kg
     */
    public static double estimateMass(Entity entity) {
        if (entity instanceof BoatEntity) {
            return BOAT_MASS;
        }
        if (entity instanceof ItemEntity) {
            return 0.5; // ~500g for a block-item
        }
        if (entity instanceof ExperienceOrbEntity) {
            return 0.05; // very light
        }
        if (entity instanceof FallingBlockEntity) {
            return 50.0; // a block of stone ~2500 kg/m^3 * ~0.02 m^3 effective
        }

        // For living entities, estimate from bounding box
        double width = entity.getWidth();
        double height = entity.getHeight();
        double volume = width * width * height; // approximate as box
        double density = 950.0; // slightly less than water (most animals float)

        if (entity instanceof HostileEntity) {
            density = 1050.0; // slightly denser (armored mobs)
        }
        if (entity instanceof WaterCreatureEntity || entity instanceof FishEntity) {
            density = 1020.0; // close to water (neutrally buoyant)
        }

        return Math.max(1.0, volume * density);
    }

    /**
     * Estimate the cross-sectional area of an entity submerged in water.
     * Used for drag force calculation: F_drag = 0.5 * rho * v^2 * Cd * A.
     *
     * @param entity the entity
     * @return cross-section area in m^2 (blocks^2)
     */
    public static double estimateCrossSection(Entity entity) {
        if (entity instanceof BoatEntity) {
            return BOAT_WIDTH * BOAT_DRAFT;
        }
        if (entity instanceof ItemEntity || entity instanceof ExperienceOrbEntity) {
            return 0.05; // small flat area
        }

        // Approximate as width * submerged height (worst case: full frontal area)
        double width = entity.getWidth();
        double height = entity.getHeight();
        return width * Math.min(height, 1.0); // cap at 1 block submerged
    }

    /**
     * Get the drag coefficient for the given entity type.
     *
     * @param entity the entity
     * @return drag coefficient (dimensionless)
     */
    public static double getDragCoefficient(Entity entity) {
        if (entity instanceof BoatEntity) {
            return DRAG_COEFFICIENT_STREAMLINED;
        }
        if (entity instanceof FishEntity || entity instanceof WaterCreatureEntity) {
            return DRAG_COEFFICIENT_STREAMLINED;
        }
        if (entity instanceof ItemEntity) {
            return DRAG_COEFFICIENT_FLAT;
        }
        return DRAG_COEFFICIENT_DEFAULT;
    }

    /**
     * Returns true if this entity is small enough for surface tension to apply.
     *
     * @param entity the entity
     * @return true if surface tension should be applied
     */
    public static boolean hasSurfaceTension(Entity entity) {
        if (entity instanceof ItemEntity || entity instanceof ExperienceOrbEntity) {
            return true;
        }
        double vol = entity.getWidth() * entity.getWidth() * entity.getHeight();
        return vol < SURFACE_TENSION_MAX_VOLUME;
    }
}
