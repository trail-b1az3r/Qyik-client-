package com.qyik.waterentity.mixin;

import com.qyik.waterentity.QyikWaterEntity;
import com.qyik.waterentity.config.WaterEntityConfig;
import com.qyik.waterentity.entity.EntityClassifier;
import com.qyik.waterentity.entity.EntityClassifier.EntityCategory;
import com.qyik.waterentity.entity.EntityWaterTracker;
import com.qyik.waterentity.physics.BuoyancySystem;
import com.qyik.waterentity.physics.WaveForceCalculator;
import com.qyik.waterentity.util.PhysicsConstants;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin into LivingEntity to apply wave physics during swimming.
 *
 * Hooks into LivingEntity.travel() which is called when the entity
 * moves through the world. When the entity is in water, we modify
 * the travel velocity based on wave direction to simulate swimming
 * with or against currents.
 *
 * Effects:
 * <ul>
 *   <li>Swimming with wave direction: slight speed boost (up to +15%)</li>
 *   <li>Swimming against wave direction: slight speed penalty (up to -15%)</li>
 *   <li>Wave forces applied as additional velocity during travel</li>
 *   <li>Adjusts buoyancy behavior for mobs bobbing at surface</li>
 * </ul>
 *
 * This mixin complements the BuoyancySystem's per-tick wave forces
 * by also modifying the entity's intentional movement (swimming input)
 * based on wave state.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {

    /**
     * Inject at the head of travel() when the entity is in water.
     *
     * We apply wave-based swim speed modification here because travel()
     * is where the entity's movement input gets translated into actual
     * velocity. Modifying it here means the wave effect integrates
     * naturally with the entity's intended movement.
     */
    @Inject(
            method = "travel",
            at = @At("HEAD")
    )
    private void qyikWaterEntity$onTravel(Vec3d movementInput, CallbackInfo ci) {
        QyikWaterEntity mod = QyikWaterEntity.getInstance();
        if (mod == null || !mod.isInitialized()) return;

        WaterEntityConfig config = mod.getConfig();
        if (!config.isMobPhysicsEnabled()) return;

        LivingEntity self = (LivingEntity) (Object) this;

        // Only process when in water
        if (!self.isTouchingWater()) return;

        // Skip entity types that don't get mob physics
        EntityCategory category = EntityClassifier.classify(self);
        if (category != EntityCategory.LIVING_ENTITY && category != EntityCategory.AQUATIC_MOB) return;

        // Get tracking data
        BuoyancySystem buoyancy = mod.getBuoyancySystem();
        EntityWaterTracker.EntityPhysicsData data = buoyancy.getTracker().getData(self.getId());
        if (data == null) return;

        // Only modify travel when at surface or swimming (not fully dry)
        if (data.state == EntityWaterTracker.WaterState.DRY) return;

        Vec3d velocity = self.getVelocity();
        double globalMult = config.getGlobalForceMultiplier() * config.getMobForceMultiplier();

        // Get wave direction at entity position
        Vec3d waveGradient = WaveForceCalculator.computeGradient(self.getX(), self.getZ());
        double waveMag = waveGradient.length();

        if (waveMag < 0.001) return; // no significant wave, skip

        // Calculate alignment of entity movement with wave direction
        Vec3d moveDir = velocity.normalize();
        Vec3d waveDir = waveGradient.multiply(-1.0).normalize(); // negative gradient = downhill

        double alignment = moveDir.x * waveDir.x + moveDir.z * waveDir.z;
        // alignment: +1 = moving with wave, -1 = moving against wave

        // Apply swim speed modification based on wave alignment
        // This creates a noticeable but not game-breaking effect
        double speedModifier = alignment * 0.12 * waveMag * globalMult;
        speedModifier = Math.max(-0.08, Math.min(0.08, speedModifier));

        double hSpeed = Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
        if (hSpeed > 0.01) {
            // Scale existing horizontal velocity
            double scale = 1.0 + speedModifier;
            self.setVelocity(
                    velocity.x * scale,
                    velocity.y,
                    velocity.z * scale
            );
        }

        // Apply small wave force component during travel
        // This is in addition to what BuoyancySystem applies,
        // but scaled down to avoid double-dipping
        double travelWaveMult = 0.3; // 30% of the full wave force
        double mass = PhysicsConstants.estimateMass(self);
        Vec3d waveForce = WaveForceCalculator.calculateWaveForce(
                self.getX(), self.getZ(), mass, globalMult * travelWaveMult);

        velocity = self.getVelocity();
        self.setVelocity(
                velocity.x + waveForce.x,
                velocity.y,
                velocity.z + waveForce.z
        );
    }

    /**
     * Inject after travel() to handle surface bobbing for entities
     * that have stopped swimming but are still at the water surface.
     *
     * This catches the case where a mob is floating passively (no
     * movement input) and should still bob with waves.
     */
    @Inject(
            method = "travel",
            at = @At("TAIL")
    )
    private void qyikWaterEntity$afterTravel(Vec3d movementInput, CallbackInfo ci) {
        QyikWaterEntity mod = QyikWaterEntity.getInstance();
        if (mod == null || !mod.isInitialized()) return;
        if (!mod.getConfig().isMobPhysicsEnabled()) return;

        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.isTouchingWater()) return;

        BuoyancySystem buoyancy = mod.getBuoyancySystem();
        EntityWaterTracker.EntityPhysicsData data = buoyancy.getTracker().getData(self.getId());
        if (data == null) return;

        // Clamp velocity to prevent wild acceleration from accumulated wave forces
        Vec3d vel = self.getVelocity();
        double maxSwimSpeed = 0.5; // blocks/tick
        double hSpeed = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
        if (hSpeed > maxSwimSpeed) {
            double scale = maxSwimSpeed / hSpeed;
            self.setVelocity(vel.x * scale, vel.y, vel.z * scale);
        }
    }
}
