package com.qyik.waterentity.physics;

import com.qyik.waterentity.QyikWaterEntity;
import com.qyik.waterentity.config.WaterEntityConfig;
import com.qyik.waterentity.entity.EntityClassifier;
import com.qyik.waterentity.entity.EntityClassifier.EntityCategory;
import com.qyik.waterentity.entity.EntityWaterTracker;
import com.qyik.waterentity.util.PhysicsConstants;
import com.qyik.waterentity.util.WaterPhysicsBridge;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Random;

/**
 * Generates splash effects when entities interact with water.
 *
 * Splashes create both visual particles and actual wave disturbances
 * in the qyik-water WaveSimulation, so splashes from one entity
 * ripple outward and affect other entities.
 *
 * Splash magnitude scales with:
 * - Entry speed: faster impact = bigger splash
 * - Entity mass: heavier entity = more water displacement
 * - Config intensity: global splash scaling factor
 *
 * Three types of splash events:
 * 1. <b>Entry splash</b>: Entity enters water. Big splash, wave disturbance.
 * 2. <b>Exit splash</b>: Entity leaves water. Smaller upward spray.
 * 3. <b>Continuous disturbance</b>: Swimming/moving in water creates ongoing
 *    small ripples proportional to speed.
 */
public class SplashGenerator {

    private final Random random = new Random();

    /**
     * Process a splash event based on entity water state transition.
     *
     * @param entity   the entity
     * @param data     the entity's water physics data
     * @param category the entity's physics category
     */
    public void processSplash(Entity entity, EntityWaterTracker.EntityPhysicsData data,
                               EntityCategory category) {
        WaterEntityConfig config = QyikWaterEntity.getInstance().getConfig();
        if (config.getSplashIntensity() <= 0.0) return;
        if (!EntityClassifier.generatesSplash(category)) return;

        switch (data.state) {
            case ENTERING -> generateEntrySplash(entity, data, config);
            case SWIMMING, SURFACE -> {
                if (config.isSplashContinuousSwimDisturbance()) {
                    generateSwimDisturbance(entity, data, config);
                }
            }
            case EXITING -> generateExitSplash(entity, data, config);
            default -> {}
        }
    }

    /**
     * Generate a splash when an entity enters water.
     *
     * Splash amplitude is proportional to impact speed and entity mass:
     *   amplitude = speed * sqrt(mass) * intensity * 0.1
     *
     * The square root of mass is used so that very heavy entities don't
     * create unreasonably large waves, while still being noticeably bigger
     * than light entity splashes.
     */
    private void generateEntrySplash(Entity entity, EntityWaterTracker.EntityPhysicsData data,
                                      WaterEntityConfig config) {
        double speed = data.lastSpeedAtEntry;
        if (speed < 0.1) return; // too slow for a visible splash

        double mass = PhysicsConstants.estimateMass(entity);
        double intensity = config.getSplashIntensity();
        double amplitude = speed * Math.sqrt(mass / 100.0) * intensity * 0.1;

        // Clamp amplitude to prevent extreme wave disturbance
        amplitude = Math.min(amplitude, 2.0);

        // Create wave disturbance in the simulation
        if (config.isSplashWaveDisturbanceEnabled()) {
            WaterPhysicsBridge.disturb(entity.getX(), entity.getZ(), amplitude);

            // For large splashes, disturb nearby points too for a wider ripple
            if (amplitude > 0.5) {
                double spread = 0.4;
                double sideAmp = amplitude * 0.4;
                WaterPhysicsBridge.disturb(entity.getX() + spread, entity.getZ(), sideAmp);
                WaterPhysicsBridge.disturb(entity.getX() - spread, entity.getZ(), sideAmp);
                WaterPhysicsBridge.disturb(entity.getX(), entity.getZ() + spread, sideAmp);
                WaterPhysicsBridge.disturb(entity.getX(), entity.getZ() - spread, sideAmp);
            }
        }

        // Spawn particles
        spawnSplashParticles(entity, data.waterSurfaceY, speed, config);
    }

    /**
     * Generate a smaller splash when an entity exits water.
     * Exit splashes are about 30% the amplitude of entry splashes.
     */
    private void generateExitSplash(Entity entity, EntityWaterTracker.EntityPhysicsData data,
                                     WaterEntityConfig config) {
        double speed = entity.getVelocity().length();
        if (speed < 0.15) return;

        double amplitude = speed * 0.03 * config.getSplashIntensity();
        amplitude = Math.min(amplitude, 0.5);

        if (config.isSplashWaveDisturbanceEnabled()) {
            WaterPhysicsBridge.disturb(entity.getX(), entity.getZ(), amplitude);
        }

        // Fewer particles for exit
        int particleCount = (int) (config.getSplashParticleCount() * 0.3 * speed);
        particleCount = Math.max(1, Math.min(particleCount, config.getSplashParticleCount()));
        spawnParticlesAt(entity.getX(), data.waterSurfaceY, entity.getZ(), particleCount, 0.15);
    }

    /**
     * Generate continuous small disturbances from an entity swimming in water.
     *
     * The disturbance amplitude is proportional to the entity's speed.
     * Only generates disturbance if the entity is actually moving.
     * Frequency is throttled: only every 3 ticks for performance.
     */
    private void generateSwimDisturbance(Entity entity, EntityWaterTracker.EntityPhysicsData data,
                                          WaterEntityConfig config) {
        // Throttle: only every 3 ticks
        if (data.ticksInWater % 3 != 0) return;

        Vec3d velocity = entity.getVelocity();
        double horizontalSpeed = Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z);
        if (horizontalSpeed < 0.02) return; // essentially stationary

        double amplitude = horizontalSpeed * 0.05 * config.getSplashIntensity();
        amplitude = Math.min(amplitude, 0.3);

        if (config.isSplashWaveDisturbanceEnabled()) {
            WaterPhysicsBridge.disturb(entity.getX(), entity.getZ(), amplitude);
        }

        // Occasional swim bubble particles
        if (random.nextInt(4) == 0) {
            spawnParticlesAt(entity.getX(), data.waterSurfaceY, entity.getZ(), 1, 0.1);
        }
    }

    /**
     * Generate splash for a falling block entering water.
     * Called separately from the state machine since falling blocks
     * are destroyed on impact.
     *
     * @param x         impact world X
     * @param y         water surface Y
     * @param z         impact world Z
     * @param fallSpeed speed of the falling block at impact
     */
    public void generateFallingBlockSplash(double x, double y, double z, double fallSpeed) {
        WaterEntityConfig config = QyikWaterEntity.getInstance().getConfig();
        double amplitude = Math.abs(fallSpeed) * 0.15 * config.getSplashIntensity();
        amplitude = Math.min(amplitude, 1.5);

        if (config.isSplashWaveDisturbanceEnabled()) {
            WaterPhysicsBridge.disturb(x, z, amplitude);
        }

        int particles = (int) (config.getSplashParticleCount() * Math.abs(fallSpeed) * 0.5);
        spawnParticlesAt(x, y, z, Math.min(particles, config.getSplashParticleCount()), 0.3);
    }

    /**
     * Spawn visual splash particles at a position.
     */
    private void spawnSplashParticles(Entity entity, double surfaceY, double speed,
                                       WaterEntityConfig config) {
        int count = (int) (config.getSplashParticleCount() * speed * 0.5);
        count = Math.max(2, Math.min(count, config.getSplashParticleCount()));
        double spread = Math.min(entity.getWidth() * 0.5, 1.0);

        spawnParticlesAt(entity.getX(), surfaceY, entity.getZ(), count, spread);
    }

    /**
     * Spawn water splash particles at a world position.
     *
     * @param x      center X
     * @param y      surface Y
     * @param z      center Z
     * @param count  number of particles
     * @param spread horizontal spread radius
     */
    private void spawnParticlesAt(double x, double y, double z, int count, double spread) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || client.particleManager == null) return;

        double safeY = Double.isNaN(y) ? 0.0 : y;

        for (int i = 0; i < count; i++) {
            double px = x + (random.nextDouble() - 0.5) * spread * 2.0;
            double pz = z + (random.nextDouble() - 0.5) * spread * 2.0;
            double vy = 0.1 + random.nextDouble() * 0.2;

            client.world.addParticle(
                    ParticleTypes.SPLASH,
                    px, safeY + 0.05, pz,
                    (random.nextDouble() - 0.5) * 0.1,
                    vy,
                    (random.nextDouble() - 0.5) * 0.1
            );
        }

        // Add a few bubble particles underwater for variety
        if (count > 4) {
            for (int i = 0; i < count / 4; i++) {
                double px = x + (random.nextDouble() - 0.5) * spread;
                double pz = z + (random.nextDouble() - 0.5) * spread;
                client.world.addParticle(
                        ParticleTypes.BUBBLE,
                        px, safeY - 0.1 - random.nextDouble() * 0.3, pz,
                        0, 0.05, 0
                );
            }
        }
    }
}
