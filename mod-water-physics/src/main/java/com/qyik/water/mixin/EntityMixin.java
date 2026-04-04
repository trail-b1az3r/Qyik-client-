package com.qyik.water.mixin;

import com.qyik.water.QyikWaterPhysics;
import com.qyik.water.physics.CollisionDetector;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Detects entity-water interactions for wave generation.
 * Captures fall velocity before water contact for accurate splash amplitude
 * and tracks water entry/exit transitions.
 */
@Mixin(Entity.class)
public abstract class EntityMixin {

    @Shadow
    public abstract Vec3d getVelocity();

    @Shadow
    public abstract boolean isTouchingWater();

    @Shadow
    public abstract double getX();

    @Shadow
    public abstract double getY();

    @Shadow
    public abstract double getZ();

    @Unique
    private boolean qyikWater$wasTouchingWater = false;

    @Unique
    private double qyikWater$preSplashVelocityY = 0.0;

    /**
     * Captures the entity's velocity before the tick processes water physics,
     * so we can use the pre-collision fall speed for splash amplitude.
     */
    @Inject(
            method = "tick",
            at = @At("HEAD")
    )
    private void qyikWater$beforeTick(CallbackInfo ci) {
        // Store pre-tick velocity for splash calculation
        qyikWater$preSplashVelocityY = getVelocity().y;
    }

    /**
     * After the entity tick, detect water entry transitions.
     * If the entity just entered water, generate a splash with amplitude
     * proportional to the captured fall velocity.
     */
    @Inject(
            method = "tick",
            at = @At("RETURN")
    )
    private void qyikWater$afterTick(CallbackInfo ci) {
        QyikWaterPhysics mod = QyikWaterPhysics.getInstance();
        if (mod == null) return;

        boolean touchingWater = isTouchingWater();

        // Detect water entry transition
        if (touchingWater && !qyikWater$wasTouchingWater) {
            // Entity just entered water
            if (mod.getConfig().isPlayerSplashes()) {
                double fallSpeed = Math.abs(qyikWater$preSplashVelocityY);
                if (fallSpeed > 0.1) {
                    // Scale splash by fall speed: gentle entry = small splash, terminal velocity = big splash
                    double amplitude = Math.min(fallSpeed * 0.25, 1.0);
                    mod.getWaveSimulation().splash(getX(), getZ(), amplitude);
                }
            }
        }

        qyikWater$wasTouchingWater = touchingWater;
    }
}
