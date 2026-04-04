package com.qyik.hacks.modules.combat;

import com.qyik.hacks.event.EventHandler;
import com.qyik.hacks.event.events.TickEvent;
import com.qyik.hacks.modules.HackModule;
import com.qyik.hacks.modules.Setting;
import com.qyik.hacks.util.PlayerUtil;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.*;
import net.minecraft.entity.TntEntity;
import net.minecraft.item.Items;
import net.minecraft.item.ShieldItem;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Automatically raises the player's shield when threats are detected:
 * - Incoming projectiles (arrows, tridents, fireballs)
 * - Players swinging within melee range
 * - Nearby explosions (TNT, creepers)
 *
 * Has a configurable reaction delay for realism.
 */
public class AutoShield extends HackModule {

    private final Setting<Integer> reactionDelay = intSetting("Reaction Delay", "Delay in ms before blocking (0-200)", 50, 0, 200);
    private final Setting<Double> projectileRange = numberSetting("Projectile Range", "Distance to detect projectiles", 15.0, 5.0, 30.0);
    private final Setting<Double> meleeRange = numberSetting("Melee Range", "Distance to detect melee swings", 5.0, 3.0, 8.0);
    private final Setting<Double> explosionRange = numberSetting("Explosion Range", "Distance to detect explosions", 8.0, 3.0, 15.0);
    private final Setting<Boolean> detectProjectiles = booleanSetting("Projectiles", "Block incoming projectiles", true);
    private final Setting<Boolean> detectMelee = booleanSetting("Melee", "Block melee attacks", true);
    private final Setting<Boolean> detectExplosions = booleanSetting("Explosions", "Block nearby explosions", true);

    private long threatDetectedTime = 0;
    private boolean shouldBlock = false;
    private boolean isBlocking = false;

    public AutoShield() {
        super("AutoShield", "Auto-raise shield against threats", Category.COMBAT, GLFW.GLFW_KEY_J);
    }

    @Override
    public void onDisable() {
        super.onDisable();
        stopBlocking();
    }

    @Override
    @EventHandler
    public void onTick(TickEvent event) {
        if (!PlayerUtil.isInGame()) return;

        // Check if player has a shield
        boolean hasShield = mc.player.getOffHandStack().getItem() instanceof ShieldItem
                || mc.player.getMainHandStack().getItem() instanceof ShieldItem;
        if (!hasShield) {
            if (isBlocking) stopBlocking();
            return;
        }

        boolean threatFound = false;

        if (detectProjectiles.getValue()) {
            threatFound |= checkProjectiles();
        }
        if (detectMelee.getValue()) {
            threatFound |= checkMeleeThreats();
        }
        if (detectExplosions.getValue()) {
            threatFound |= checkExplosions();
        }

        if (threatFound) {
            if (!shouldBlock) {
                shouldBlock = true;
                threatDetectedTime = System.currentTimeMillis();
            }

            // Apply reaction delay
            long elapsed = System.currentTimeMillis() - threatDetectedTime;
            if (elapsed >= reactionDelay.getValue() && !isBlocking) {
                startBlocking();
            }
        } else {
            if (isBlocking) {
                stopBlocking();
            }
            shouldBlock = false;
        }
    }

    /**
     * Check for incoming projectiles heading towards the player.
     */
    private boolean checkProjectiles() {
        double range = projectileRange.getValue();
        Box searchBox = mc.player.getBoundingBox().expand(range);

        for (Entity entity : mc.world.getEntitiesByClass(Entity.class, searchBox, e -> true)) {
            if (entity instanceof ProjectileEntity projectile) {
                // Check if the projectile is heading towards us
                Vec3d projectileVel = projectile.getVelocity();
                Vec3d toPlayer = mc.player.getPos().subtract(projectile.getPos()).normalize();
                double dot = projectileVel.normalize().dotProduct(toPlayer);

                // Dot product > 0.5 means the projectile is heading roughly towards us
                if (dot > 0.5) {
                    double dist = mc.player.distanceTo(projectile);
                    if (dist < range) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Check for players who are swinging at us within melee range.
     */
    private boolean checkMeleeThreats() {
        double range = meleeRange.getValue();

        for (Entity entity : mc.world.getEntitiesByClass(PlayerEntity.class,
                mc.player.getBoundingBox().expand(range), e -> e != mc.player)) {
            PlayerEntity other = (PlayerEntity) entity;

            if (other.handSwinging) {
                // Check if they're facing us
                Vec3d lookVec = other.getRotationVec(1.0f);
                Vec3d toUs = mc.player.getEyePos().subtract(other.getEyePos()).normalize();
                double dot = lookVec.dotProduct(toUs);

                if (dot > 0.7 && mc.player.distanceTo(other) <= range) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Check for nearby TNT entities or other explosive threats.
     */
    private boolean checkExplosions() {
        double range = explosionRange.getValue();

        for (Entity entity : mc.world.getEntitiesByClass(Entity.class,
                mc.player.getBoundingBox().expand(range), e -> true)) {
            if (entity instanceof TntEntity tnt) {
                if (mc.player.distanceTo(tnt) < range) {
                    return true;
                }
            }
            // Check for creepers by class name to avoid hard dependency issues
            if (entity instanceof LivingEntity living && entity.getType().toString().contains("creeper")) {
                if (mc.player.distanceTo(living) < range) {
                    return true;
                }
            }
        }
        return false;
    }

    private void startBlocking() {
        if (mc.interactionManager != null) {
            // Use the shield (right-click hold)
            Hand shieldHand = mc.player.getOffHandStack().getItem() instanceof ShieldItem
                    ? Hand.OFF_HAND : Hand.MAIN_HAND;
            mc.interactionManager.interactItem(mc.player, shieldHand);
            isBlocking = true;
        }
    }

    private void stopBlocking() {
        if (isBlocking && mc.interactionManager != null) {
            mc.player.stopUsingItem();
            isBlocking = false;
        }
    }

    @Override
    public String getHudInfo() {
        return isBlocking ? "[BLOCKING]" : "";
    }
}
