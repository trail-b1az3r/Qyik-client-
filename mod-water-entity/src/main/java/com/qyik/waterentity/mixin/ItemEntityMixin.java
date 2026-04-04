package com.qyik.waterentity.mixin;

import com.qyik.waterentity.QyikWaterEntity;
import com.qyik.waterentity.config.WaterEntityConfig;
import com.qyik.waterentity.entity.EntityWaterTracker;
import com.qyik.waterentity.physics.BuoyancySystem;
import net.minecraft.entity.ItemEntity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin into ItemEntity to override vanilla's default sinking behavior
 * with wave-aware floating physics.
 *
 * In vanilla, items in water simply apply gravity and slowly sink with
 * some buoyancy. This mixin intercepts the item's tick to:
 * <ul>
 *   <li>Cancel vanilla's underwater gravity when floating is active</li>
 *   <li>Apply FloatingItemPhysics for wave-surface tracking</li>
 *   <li>Enable drift, clustering, and waterlogging behaviors</li>
 * </ul>
 *
 * The floating behavior is only active when qyik-water-entity is
 * initialized and item physics is enabled in config. If disabled,
 * vanilla behavior is preserved.
 */
@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {

    /**
     * Inject at the head of ItemEntity.tick() to modify underwater behavior.
     *
     * When the item is on the water surface, we counteract vanilla's
     * downward gravity by adding an upward velocity component. This
     * keeps items floating while our FloatingItemPhysics handles the
     * precise surface tracking.
     */
    @Inject(
            method = "tick",
            at = @At("HEAD")
    )
    private void qyikWaterEntity$onItemTick(CallbackInfo ci) {
        QyikWaterEntity mod = QyikWaterEntity.getInstance();
        if (mod == null || !mod.isInitialized()) return;

        WaterEntityConfig config = mod.getConfig();
        if (!config.isItemPhysicsEnabled()) return;

        ItemEntity self = (ItemEntity) (Object) this;
        if (!self.isTouchingWater()) return;

        // Check if this item is being tracked as floating
        BuoyancySystem buoyancy = mod.getBuoyancySystem();
        EntityWaterTracker.EntityPhysicsData data = buoyancy.getTracker().getData(self.getId());
        if (data == null) return;

        // If the item is at the surface or entering water, counteract gravity
        // to let our FloatingItemPhysics handle the vertical motion
        if (data.state == EntityWaterTracker.WaterState.SURFACE ||
                data.state == EntityWaterTracker.WaterState.ENTERING) {

            Vec3d vel = self.getVelocity();

            // Counteract vanilla's gravity for items in water
            // Vanilla applies -0.04 gravity per tick to items
            // We add enough to neutralize it, then let our physics handle the rest
            double gravityCounter = 0.04;

            // Don't counteract if item is being waterlogged and sinking
            if (data.ticksInWater > config.getItemWaterloggingTimeTicks() &&
                    config.getItemFloatDurationTicks() >= 0) {
                return; // let vanilla gravity assist sinking
            }

            self.setVelocity(vel.x, vel.y + gravityCounter, vel.z);
        }
    }

    /**
     * Inject after the item tick's velocity application to clamp
     * floating items to reasonable speeds.
     *
     * Prevents items from accelerating endlessly on wave surfaces
     * due to repeated force application without sufficient drag.
     */
    @Inject(
            method = "tick",
            at = @At("TAIL")
    )
    private void qyikWaterEntity$afterItemTick(CallbackInfo ci) {
        QyikWaterEntity mod = QyikWaterEntity.getInstance();
        if (mod == null || !mod.isInitialized()) return;
        if (!mod.getConfig().isItemPhysicsEnabled()) return;

        ItemEntity self = (ItemEntity) (Object) this;
        if (!self.isTouchingWater()) return;

        // Clamp horizontal speed for floating items
        Vec3d vel = self.getVelocity();
        double maxHorizontalSpeed = 0.3;
        double hSpeed = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
        if (hSpeed > maxHorizontalSpeed) {
            double scale = maxHorizontalSpeed / hSpeed;
            self.setVelocity(vel.x * scale, vel.y, vel.z * scale);
        }

        // Clamp vertical speed
        double maxVerticalSpeed = 0.15;
        if (Math.abs(vel.y) > maxVerticalSpeed) {
            self.setVelocity(vel.x, Math.signum(vel.y) * maxVerticalSpeed, vel.z);
        }
    }
}
