package com.qyik.water.physics;

import net.minecraft.block.BlockState;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.FallingBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.WaterCreatureEntity;
import net.minecraft.entity.passive.FishEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.FishingBobberEntity;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Detects when entities interact with water and generates appropriate wave sources.
 * Handles player swimming, entities falling in, boats, fishing bobbers, and more.
 */
public class CollisionDetector {

    private final WaveSimulation simulation;
    private final WaterBodyDetector bodyDetector;

    // Track entity states for detecting transitions (entering water, etc.)
    private final Map<UUID, EntityWaterState> entityStates = new HashMap<>();

    private static class EntityWaterState {
        boolean wasInWater;
        double lastX, lastZ;
        double lastVelocityY;
        int ticksInWater;
        WaveSource activeWake;

        EntityWaterState() {
            wasInWater = false;
            lastX = 0;
            lastZ = 0;
            lastVelocityY = 0;
            ticksInWater = 0;
            activeWake = null;
        }
    }

    public CollisionDetector(WaveSimulation simulation, WaterBodyDetector bodyDetector) {
        this.simulation = simulation;
        this.bodyDetector = bodyDetector;
    }

    /**
     * Called each client tick to detect entity-water interactions.
     */
    public void tick(World world, ClientPlayerEntity player) {
        // Process the player
        processEntity(world, player);

        // Process nearby entities
        Box scanBox = player.getBoundingBox().expand(64.0);
        List<Entity> entities = world.getOtherEntities(player, scanBox);

        for (Entity entity : entities) {
            processEntity(world, entity);
        }

        // Clean up states for entities that are no longer tracked
        entityStates.entrySet().removeIf(entry -> {
            EntityWaterState state = entry.getValue();
            return state.ticksInWater < 0; // marked for removal
        });
    }

    /**
     * Processes a single entity for water interactions.
     */
    private void processEntity(World world, Entity entity) {
        UUID id = entity.getUuid();
        EntityWaterState state = entityStates.computeIfAbsent(id, k -> new EntityWaterState());

        boolean isInWater = entity.isTouchingWater();
        Vec3d pos = entity.getPos();
        Vec3d velocity = entity.getVelocity();

        if (isInWater && !state.wasInWater) {
            // Entity just entered water - create splash
            onEntityEnterWater(entity, pos, velocity, state);
        } else if (isInWater) {
            // Entity is in water - handle continuous effects
            onEntityInWater(entity, pos, velocity, state);
        } else if (state.wasInWater) {
            // Entity just left water
            onEntityLeaveWater(entity, state);
        }

        state.wasInWater = isInWater;
        state.lastX = pos.x;
        state.lastZ = pos.z;
        state.lastVelocityY = velocity.y;

        if (isInWater) {
            state.ticksInWater++;
        } else {
            state.ticksInWater = 0;
        }
    }

    /**
     * Handles an entity entering water - creates a splash.
     * Splash amplitude is proportional to fall velocity.
     */
    private void onEntityEnterWater(Entity entity, Vec3d pos, Vec3d velocity, EntityWaterState state) {
        double fallSpeed = Math.abs(velocity.y);
        double horizontalSpeed = Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);

        // Base amplitude from fall speed, scaled by entity size
        double amplitude = fallSpeed * 0.3;

        // Scale by entity type
        if (entity instanceof PlayerEntity) {
            amplitude *= 1.0;
        } else if (entity instanceof BoatEntity) {
            amplitude *= 1.5;
        } else if (entity instanceof FallingBlockEntity) {
            amplitude *= 0.8;
        } else if (entity instanceof ItemEntity) {
            amplitude *= 0.2;
        } else if (entity instanceof FishingBobberEntity) {
            amplitude *= 0.1;
        } else {
            // Generic entity - scale by bounding box volume
            Box box = entity.getBoundingBox();
            double volume = (box.maxX - box.minX) * (box.maxY - box.minY) * (box.maxZ - box.minZ);
            amplitude *= Math.min(volume, 2.0);
        }

        // Clamp amplitude
        amplitude = Math.min(amplitude, 1.0);

        if (amplitude > 0.01) {
            simulation.splash(pos.x, pos.z, amplitude);
        }
    }

    /**
     * Handles an entity continuously in water - creates wakes and ripples.
     */
    private void onEntityInWater(Entity entity, Vec3d pos, Vec3d velocity, EntityWaterState state) {
        double dx = pos.x - state.lastX;
        double dz = pos.z - state.lastZ;
        double horizontalSpeed = Math.sqrt(dx * dx + dz * dz);

        if (entity instanceof PlayerEntity player) {
            // Player swimming creates wake waves
            if (horizontalSpeed > 0.01) {
                double wakeAmplitude = Math.min(horizontalSpeed * 0.5, 0.4);
                // Create a new wake source each tick (old ones expire)
                simulation.addSource(WaveSource.wake(pos.x, pos.z, dx, dz, wakeAmplitude));
            }

            // Player bobbing while treading water
            if (horizontalSpeed < 0.01 && state.ticksInWater % 20 == 0) {
                simulation.addSource(WaveSource.ripple(pos.x, pos.z, 0.02, 2.0, 0.3));
            }
        } else if (entity instanceof BoatEntity) {
            // Boats create strong V-shaped wakes
            if (horizontalSpeed > 0.02) {
                double wakeAmplitude = Math.min(horizontalSpeed * 0.8, 0.6);
                simulation.addSource(WaveSource.wake(pos.x, pos.z, dx, dz, wakeAmplitude));
            }
        } else if (entity instanceof FishingBobberEntity) {
            // Fishing bobber creates periodic ripples
            if (state.ticksInWater % 10 == 0) {
                simulation.addSource(WaveSource.ripple(pos.x, pos.z, 0.03, 3.0, 0.5));
            }
        } else if (entity instanceof WaterCreatureEntity || entity instanceof FishEntity) {
            // Aquatic entities create subtle movement waves
            if (horizontalSpeed > 0.02 && state.ticksInWater % 5 == 0) {
                simulation.addSource(WaveSource.ripple(pos.x, pos.z, 0.015, 2.0, 0.2));
            }
        } else {
            // Generic entity in water
            if (horizontalSpeed > 0.03) {
                double amp = Math.min(horizontalSpeed * 0.3, 0.2);
                simulation.addSource(WaveSource.wake(pos.x, pos.z, dx, dz, amp));
            }
        }
    }

    /**
     * Handles an entity leaving water.
     */
    private void onEntityLeaveWater(Entity entity, EntityWaterState state) {
        if (state.activeWake != null) {
            state.activeWake.markExpired();
            state.activeWake = null;
        }
    }

    /**
     * Called when a block is broken near water - creates a small splash.
     */
    public void onBlockBreakNearWater(World world, BlockPos brokenPos) {
        // Check if any adjacent block is water
        for (BlockPos neighbor : new BlockPos[]{
                brokenPos.north(), brokenPos.south(),
                brokenPos.east(), brokenPos.west(),
                brokenPos.down()
        }) {
            FluidState fluid = world.getFluidState(neighbor);
            if (fluid.isOf(Fluids.WATER) || fluid.isOf(Fluids.FLOWING_WATER)) {
                simulation.splash(brokenPos.getX() + 0.5, brokenPos.getZ() + 0.5, 0.15);
                break;
            }
        }
    }

    /**
     * Called when a block is placed near water.
     */
    public void onBlockPlaceNearWater(World world, BlockPos placedPos) {
        FluidState fluid = world.getFluidState(placedPos);
        if (fluid.isOf(Fluids.WATER) || fluid.isOf(Fluids.FLOWING_WATER)) {
            simulation.splash(placedPos.getX() + 0.5, placedPos.getZ() + 0.5, 0.25);
        }
    }
}
