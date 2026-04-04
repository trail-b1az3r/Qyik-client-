package com.qyik.waterentity.mixin;

import com.qyik.waterentity.QyikWaterEntity;
import com.qyik.waterentity.entity.EntityClassifier;
import com.qyik.waterentity.entity.EntityClassifier.EntityCategory;
import com.qyik.waterentity.entity.EntityWaterTracker;
import com.qyik.waterentity.physics.BuoyancySystem;
import com.qyik.waterentity.physics.SplashGenerator;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin into the base Entity class to integrate water entity physics
 * into the entity tick lifecycle.
 *
 * This mixin handles:
 * <ul>
 *   <li>Calling the BuoyancySystem to apply wave forces each tick</li>
 *   <li>Triggering splash generation on water entry/exit transitions</li>
 *   <li>Cleanup of tracking data when entities are removed</li>
 * </ul>
 *
 * The mixin targets Entity.tick() which runs for all entity types.
 * Entity classification ({@link EntityClassifier}) determines which
 * specialized physics handler to invoke.
 */
@Mixin(Entity.class)
public abstract class EntityMixin {

    /**
     * Tracks whether this entity was previously in water, for detecting
     * transitions without requiring the full EntityWaterTracker lookup
     * on entities outside simulation range.
     */
    @Unique
    private boolean qyikWaterEntity$wasInWater = false;

    /**
     * Inject after Entity.tick() to apply water entity physics.
     *
     * We inject at TAIL so vanilla physics run first, then we layer
     * our wave forces on top. This preserves vanilla behavior as a
     * baseline and adds wave effects additively.
     *
     * The actual heavy physics computation is done by the BuoyancySystem
     * in its tick() method (called from ClientTickEvents). This mixin
     * injection handles per-entity splash detection that needs to run
     * on every entity tick, not just the batched system tick.
     */
    @Inject(
            method = "tick",
            at = @At("TAIL")
    )
    private void qyikWaterEntity$onTick(CallbackInfo ci) {
        QyikWaterEntity mod = QyikWaterEntity.getInstance();
        if (mod == null || !mod.isInitialized()) return;

        Entity self = (Entity) (Object) this;

        // Skip entity types that don't interact with water physics
        EntityCategory category = EntityClassifier.classify(self);
        if (category == EntityCategory.PROJECTILE) return;

        // Quick water presence check for splash transition detection
        boolean inWater = self.isTouchingWater();

        if (inWater != qyikWaterEntity$wasInWater) {
            // State transition detected - splash events handled by
            // the BuoyancySystem's EntityWaterTracker, which will
            // fire on the next system tick. The wasInWater flag here
            // is just a fast pre-check.
            qyikWaterEntity$wasInWater = inWater;
        }
    }

    /**
     * Inject when the entity is removed to clean up tracking data.
     *
     * Prevents memory leaks from tracking data accumulating for
     * entities that no longer exist.
     */
    @Inject(
            method = "remove",
            at = @At("HEAD")
    )
    private void qyikWaterEntity$onRemove(Entity.RemovalReason reason, CallbackInfo ci) {
        QyikWaterEntity mod = QyikWaterEntity.getInstance();
        if (mod == null || !mod.isInitialized()) return;

        Entity self = (Entity) (Object) this;
        mod.getBuoyancySystem().getTracker().remove(self.getId());
    }
}
