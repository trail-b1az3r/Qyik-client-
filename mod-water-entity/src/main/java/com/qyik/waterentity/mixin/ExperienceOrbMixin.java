package com.qyik.waterentity.mixin;

import com.qyik.waterentity.QyikWaterEntity;
import com.qyik.waterentity.config.WaterEntityConfig;
import com.qyik.waterentity.entity.EntityWaterTracker;
import com.qyik.waterentity.physics.BuoyancySystem;
import com.qyik.waterentity.physics.WaveForceCalculator;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin into ExperienceOrbEntity to make XP orbs float on the
 * water surface and bob with wave motion.
 *
 * XP orbs have special behavior compared to regular items:
 * <ul>
 *   <li>They always float (never waterlog or sink)</li>
 *   <li>They bob with wave motion for visual appeal</li>
 *   <li>They drift with surface currents</li>
 *   <li>They still attract toward nearby players when in collection range</li>
 *   <li>Their glow creates a subtle light on the water surface (visual only,
 *       handled by the glow rendering system)</li>
 * </ul>
 *
 * The mixin counteracts vanilla's downward gravity for XP orbs on water,
 * replacing it with wave-surface tracking from FloatingItemPhysics.
 */
@Mixin(ExperienceOrbEntity.class)
public abstract class ExperienceOrbMixin {

    /** Previous Y position for velocity damping. */
    @Unique
    private double qyikWaterEntity$prevSurfaceY = Double.NaN;

    /**
     * Inject at head of tick() to counteract gravity and apply floating behavior.
     *
     * XP orbs in vanilla have aggressive gravity and tend to sink quickly.
     * When on a water surface with our mod active, we neutralize that gravity
     * and let FloatingItemPhysics handle the precise vertical positioning.
     */
    @Inject(
            method = "tick",
            at = @At("HEAD")
    )
    private void qyikWaterEntity$onXpOrbTick(CallbackInfo ci) {
        QyikWaterEntity mod = QyikWaterEntity.getInstance();
        if (mod == null || !mod.isInitialized()) return;

        WaterEntityConfig config = mod.getConfig();
        if (!config.isItemPhysicsEnabled()) return;

        ExperienceOrbEntity self = (ExperienceOrbEntity) (Object) this;
        if (!self.isTouchingWater()) {
            qyikWaterEntity$prevSurfaceY = Double.NaN;
            return;
        }

        // Get tracking data
        BuoyancySystem buoyancy = mod.getBuoyancySystem();
        EntityWaterTracker.EntityPhysicsData data = buoyancy.getTracker().getData(self.getId());
        if (data == null) return;

        // Counteract vanilla XP orb gravity when on water surface
        // Vanilla applies approximately -0.03 gravity per tick to XP orbs
        if (data.state == EntityWaterTracker.WaterState.SURFACE ||
                data.state == EntityWaterTracker.WaterState.ENTERING ||
                data.state == EntityWaterTracker.WaterState.SWIMMING) {

            Vec3d vel = self.getVelocity();

            // Counteract gravity
            double gravityCounter = 0.03;

            // Additional upward push to keep orb at surface
            if (!Double.isNaN(data.waterSurfaceY)) {
                double targetY = data.waterSurfaceY + data.lastWaveHeight + 0.15;
                double error = targetY - self.getY();

                // Soft spring toward wave surface
                double springForce = error * 0.1 * config.getGlobalForceMultiplier();
                springForce = Math.max(-0.05, Math.min(0.05, springForce));

                self.setVelocity(vel.x, vel.y + gravityCounter + springForce, vel.z);
            } else {
                self.setVelocity(vel.x, vel.y + gravityCounter, vel.z);
            }
        }
    }

    /**
     * Inject after tick() to apply wave drift and player attraction
     * for XP orbs on the water surface.
     */
    @Inject(
            method = "tick",
            at = @At("TAIL")
    )
    private void qyikWaterEntity$afterXpOrbTick(CallbackInfo ci) {
        QyikWaterEntity mod = QyikWaterEntity.getInstance();
        if (mod == null || !mod.isInitialized()) return;
        if (!mod.getConfig().isItemPhysicsEnabled()) return;

        ExperienceOrbEntity self = (ExperienceOrbEntity) (Object) this;
        if (!self.isTouchingWater()) return;

        // Apply gentle wave drift to XP orbs
        Vec3d gradient = WaveForceCalculator.computeGradient(self.getX(), self.getZ());
        double driftStrength = 0.003 * mod.getConfig().getGlobalForceMultiplier();

        Vec3d vel = self.getVelocity();
        self.setVelocity(
                vel.x - gradient.x * driftStrength,
                vel.y,
                vel.z - gradient.z * driftStrength
        );

        // Clamp XP orb speed on water to prevent runaway acceleration
        vel = self.getVelocity();
        double maxSpeed = 0.2;
        double hSpeed = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
        if (hSpeed > maxSpeed) {
            double scale = maxSpeed / hSpeed;
            self.setVelocity(vel.x * scale, vel.y, vel.z * scale);
        }

        // Clamp vertical speed
        if (Math.abs(vel.y) > 0.1) {
            self.setVelocity(vel.x, Math.signum(vel.y) * 0.1, vel.z);
        }
    }
}
