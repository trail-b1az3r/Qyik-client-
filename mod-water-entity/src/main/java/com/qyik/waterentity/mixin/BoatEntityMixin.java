package com.qyik.waterentity.mixin;

import com.qyik.waterentity.QyikWaterEntity;
import com.qyik.waterentity.config.WaterEntityConfig;
import com.qyik.waterentity.entity.EntityWaterTracker;
import com.qyik.waterentity.physics.BoatPhysics;
import com.qyik.waterentity.physics.BuoyancySystem;
import net.minecraft.entity.vehicle.BoatEntity;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin into BoatEntity to replace vanilla flat-water boat physics
 * with wave-aware physics from {@link BoatPhysics}.
 *
 * Hooks:
 * <ul>
 *   <li>{@code tick()}: After vanilla tick, apply wave-based pitch/roll/heave
 *       from the multi-point hull sampling system.</li>
 *   <li>{@code updateVelocity()}: Inject wave push forces and drag during
 *       the velocity update phase, before vanilla clamps the velocity.</li>
 * </ul>
 *
 * Visual modifications:
 * - Boat model pitch tracks bow/stern wave height difference
 * - Boat model roll tracks port/starboard wave height difference
 * - Smooth interpolation prevents jarring orientation snaps
 */
@Mixin(BoatEntity.class)
public abstract class BoatEntityMixin {

    /** Smoothed pitch angle for visual interpolation. */
    @Unique
    private float qyikWaterEntity$smoothPitch = 0.0f;

    /** Smoothed roll angle for visual interpolation. */
    @Unique
    private float qyikWaterEntity$smoothRoll = 0.0f;

    /** Interpolation factor for orientation smoothing (0=instant, 1=no change). */
    @Unique
    private static final float SMOOTH_FACTOR = 0.15f;

    /**
     * Inject at the end of BoatEntity.tick() to apply wave-based orientation.
     *
     * After vanilla has computed its flat-water physics, we overlay our
     * wave-derived pitch and roll. This preserves vanilla behavior for
     * non-water situations (on land, in lava) while adding wave response.
     */
    @Inject(
            method = "tick",
            at = @At("TAIL")
    )
    private void qyikWaterEntity$onTick(CallbackInfo ci) {
        QyikWaterEntity mod = QyikWaterEntity.getInstance();
        if (mod == null || !mod.isInitialized()) return;

        WaterEntityConfig config = mod.getConfig();
        if (!config.isBoatPhysicsEnabled()) return;

        BoatEntity self = (BoatEntity) (Object) this;

        // Apply wave physics through the buoyancy system
        BuoyancySystem buoyancy = mod.getBuoyancySystem();
        EntityWaterTracker tracker = buoyancy.getTracker();
        EntityWaterTracker.EntityPhysicsData data = tracker.getData(self.getId());

        if (data == null) return;
        if (data.state == EntityWaterTracker.WaterState.DRY) return;

        // Get the computed orientation from BoatPhysics
        BoatPhysics.BoatOrientation orientation = BoatPhysics.getOrientation(self.getId());
        if (orientation == null) return;

        // Smooth interpolation of pitch and roll for visual comfort
        float targetPitch = (float) orientation.pitch;
        float targetRoll = (float) orientation.roll;

        qyikWaterEntity$smoothPitch = MathHelper.lerp(SMOOTH_FACTOR, qyikWaterEntity$smoothPitch, targetPitch);
        qyikWaterEntity$smoothRoll = MathHelper.lerp(SMOOTH_FACTOR, qyikWaterEntity$smoothRoll, targetRoll);

        // Apply pitch to the boat entity
        // Vanilla uses setPitch for visual model pitch
        self.setPitch(self.getPitch() + qyikWaterEntity$smoothPitch);

        // Roll is applied via the custom orientation data, which the renderer
        // mixin reads to apply a rotation transform. BoatEntity doesn't have
        // a native roll field, so we store it in the orientation cache.
        orientation.pitch = qyikWaterEntity$smoothPitch;
        orientation.roll = qyikWaterEntity$smoothRoll;
    }

    /**
     * Inject at head of updateVelocity (or equivalent paddles/movement method)
     * to apply wave-based velocity modifications before vanilla processes them.
     *
     * This ensures wave forces are included in the velocity that vanilla
     * then applies friction and clamping to.
     */
    @Inject(
            method = "tick",
            at = @At("HEAD")
    )
    private void qyikWaterEntity$prePhysics(CallbackInfo ci) {
        QyikWaterEntity mod = QyikWaterEntity.getInstance();
        if (mod == null || !mod.isInitialized()) return;

        BoatEntity self = (BoatEntity) (Object) this;

        // The main physics tick is handled by BuoyancySystem.tick(),
        // which is called from ClientTickEvents. This injection point
        // is used for any per-entity pre-tick adjustments.

        // Check if boat is capsized and prevent normal movement
        BoatPhysics.BoatOrientation orientation = BoatPhysics.getOrientation(self.getId());
        if (orientation != null && orientation.capsized) {
            // Capsized boats have very limited control
            self.setVelocity(self.getVelocity().multiply(0.9, 1.0, 0.9));
        }
    }
}
