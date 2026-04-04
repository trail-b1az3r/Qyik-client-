package com.qyik.hacks.modules.combat;

import com.qyik.hacks.event.EventHandler;
import com.qyik.hacks.event.events.TickEvent;
import com.qyik.hacks.modules.HackModule;
import com.qyik.hacks.modules.Setting;
import com.qyik.hacks.util.PlayerUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import org.lwjgl.glfw.GLFW;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Automatically attacks the nearest valid entity within range.
 * Features rotation smoothing to look natural, configurable targeting priority,
 * and attack speed synchronization with the vanilla cooldown.
 */
public class KillAura extends HackModule {

    private final Setting<Double> range = numberSetting("Range", "Attack range in blocks", 4.0, 2.0, 6.0);
    private final Setting<Double> rotationSpeed = numberSetting("Rotation Speed", "How fast to rotate (0.1=slow, 1.0=instant)", 0.5, 0.1, 1.0);
    private final Setting<TargetPriority> priority = enumSetting("Priority", "Target selection priority", TargetPriority.CLOSEST);
    private final Setting<Boolean> playersOnly = booleanSetting("Players Only", "Only target other players", false);
    private final Setting<Boolean> waitForCooldown = booleanSetting("Wait for Cooldown", "Wait for attack cooldown before swinging", true);
    private final Setting<Boolean> targetHostile = booleanSetting("Target Hostile", "Attack hostile mobs", true);
    private final Setting<Boolean> targetPassive = booleanSetting("Target Passive", "Attack passive mobs", false);

    private Entity currentTarget = null;
    private float targetYaw = 0;
    private float targetPitch = 0;

    public KillAura() {
        super("KillAura", "Auto-attack nearest entity", Category.COMBAT, GLFW.GLFW_KEY_K);
    }

    @Override
    public void onDisable() {
        super.onDisable();
        currentTarget = null;
    }

    @Override
    @EventHandler
    public void onTick(TickEvent event) {
        if (!PlayerUtil.isInGame()) return;

        // Find valid targets
        List<LivingEntity> targets = findTargets();

        if (targets.isEmpty()) {
            currentTarget = null;
            return;
        }

        // Select best target based on priority
        currentTarget = selectTarget(targets);
        if (currentTarget == null) return;

        // Smooth rotation towards target
        float[] rotations = PlayerUtil.getRotationsTo(currentTarget);
        targetYaw = rotations[0];
        targetPitch = rotations[1];

        float speed = (float) rotationSpeed.getValue().doubleValue();
        mc.player.setYaw(PlayerUtil.smoothRotation(mc.player.getYaw(), targetYaw, speed));
        mc.player.setPitch(PlayerUtil.smoothRotation(mc.player.getPitch(), targetPitch, speed));

        // Check attack cooldown
        if (waitForCooldown.getValue()) {
            if (mc.player.getAttackCooldownProgress(0) < 1.0f) {
                return; // Wait for full cooldown
            }
        }

        // Check if we're close enough to facing the target before attacking
        float yawDiff = Math.abs(mc.player.getYaw() - targetYaw) % 360;
        if (yawDiff > 180) yawDiff = 360 - yawDiff;
        if (yawDiff > 30) return; // Not facing target closely enough

        // Attack
        mc.interactionManager.attackEntity(mc.player, currentTarget);
        mc.player.swingHand(Hand.MAIN_HAND);
    }

    /**
     * Find all valid living entities within range.
     */
    private List<LivingEntity> findTargets() {
        double r = range.getValue();
        Box searchBox = mc.player.getBoundingBox().expand(r);

        return mc.world.getEntitiesByClass(LivingEntity.class, searchBox, entity -> {
            if (entity == mc.player) return false;
            if (!entity.isAlive()) return false;
            if (entity.isInvisible()) return false;
            if (mc.player.distanceTo(entity) > r) return false;

            // Filter by entity type
            if (playersOnly.getValue()) {
                return entity instanceof PlayerEntity;
            }

            if (entity instanceof PlayerEntity) return true;
            if (entity instanceof HostileEntity && targetHostile.getValue()) return true;
            if (entity instanceof PassiveEntity && targetPassive.getValue()) return true;

            return false;
        }).stream().collect(Collectors.toList());
    }

    /**
     * Select the best target from the valid targets list based on priority setting.
     */
    private LivingEntity selectTarget(List<LivingEntity> targets) {
        switch (priority.getValue()) {
            case CLOSEST:
                return targets.stream()
                        .min(Comparator.comparingDouble(e -> mc.player.distanceTo(e)))
                        .orElse(null);
            case LOWEST_HP:
                return targets.stream()
                        .min(Comparator.comparingDouble(LivingEntity::getHealth))
                        .orElse(null);
            case PLAYERS_FIRST:
                // Prefer players, then sort by distance
                return targets.stream()
                        .sorted(Comparator
                                .<LivingEntity, Boolean>comparing(e -> !(e instanceof PlayerEntity))
                                .thenComparingDouble(e -> mc.player.distanceTo(e)))
                        .findFirst()
                        .orElse(null);
            default:
                return targets.isEmpty() ? null : targets.get(0);
        }
    }

    @Override
    public String getHudInfo() {
        if (currentTarget != null) {
            return String.format("[%s %.1fm]", currentTarget.getName().getString(),
                    mc.player.distanceTo(currentTarget));
        }
        return "";
    }

    public enum TargetPriority {
        CLOSEST,
        LOWEST_HP,
        PLAYERS_FIRST
    }
}
