package com.qyik.hacks.modules.movement;

import com.qyik.hacks.event.EventHandler;
import com.qyik.hacks.event.events.TickEvent;
import com.qyik.hacks.modules.HackModule;
import com.qyik.hacks.modules.Setting;
import com.qyik.hacks.util.PlayerUtil;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

/**
 * Automatically flies the player to specified coordinates.
 * Calculates direction, avoids obstacles when possible, and shows distance on HUD.
 */
public class AutoFlyTo extends HackModule {

    private final Setting<Double> targetX = numberSetting("Target X", "Destination X coordinate", 0.0, -30000000.0, 30000000.0);
    private final Setting<Double> targetY = numberSetting("Target Y", "Destination Y coordinate", 100.0, -64.0, 320.0);
    private final Setting<Double> targetZ = numberSetting("Target Z", "Destination Z coordinate", 0.0, -30000000.0, 30000000.0);
    private final Setting<Double> speed = numberSetting("Speed", "Flight speed", 2.0, 0.5, 10.0);
    private final Setting<Boolean> avoidObstacles = booleanSetting("Avoid Obstacles", "Try to fly around blocks", true);

    private double distanceRemaining = 0;
    private int antiKickTicks = 0;

    public AutoFlyTo() {
        super("AutoFlyTo", "Automatically fly to coordinates", Category.MOVEMENT, GLFW.GLFW_KEY_H);
    }

    @Override
    public void onEnable() {
        super.onEnable();
        antiKickTicks = 0;
        if (mc.player != null) {
            mc.player.getAbilities().allowFlying = true;
            mc.player.getAbilities().flying = true;
        }
    }

    @Override
    public void onDisable() {
        super.onDisable();
        if (mc.player != null) {
            mc.player.getAbilities().flying = false;
            mc.player.getAbilities().allowFlying = mc.player.isCreative() || mc.player.isSpectator();
            mc.player.setVelocity(Vec3d.ZERO);
        }
    }

    @Override
    @EventHandler
    public void onTick(TickEvent event) {
        if (!PlayerUtil.isInGame()) return;

        Vec3d playerPos = mc.player.getPos();
        Vec3d target = new Vec3d(targetX.getValue(), targetY.getValue(), targetZ.getValue());
        distanceRemaining = playerPos.distanceTo(target);

        // If we're close enough, stop
        if (distanceRemaining < 1.5) {
            mc.player.setVelocity(Vec3d.ZERO);
            toggle(); // Auto-disable on arrival
            return;
        }

        // Enable flying
        mc.player.getAbilities().allowFlying = true;
        mc.player.getAbilities().flying = true;
        mc.player.fallDistance = 0;

        // Calculate direction vector
        Vec3d direction = target.subtract(playerPos).normalize();
        double flySpeed = speed.getValue() * 0.25;

        // Obstacle avoidance: check if there's a block ahead and adjust path
        Vec3d motion = direction.multiply(flySpeed);

        if (avoidObstacles.getValue()) {
            motion = adjustForObstacles(playerPos, motion);
        }

        mc.player.setVelocity(motion.x, motion.y, motion.z);

        // Rotate player to face direction of travel
        float[] rotations = PlayerUtil.getRotationsTo(target);
        mc.player.setYaw(PlayerUtil.smoothRotation(mc.player.getYaw(), rotations[0], 0.3f));
        mc.player.setPitch(PlayerUtil.smoothRotation(mc.player.getPitch(), rotations[1], 0.3f));

        // Anti-kick
        antiKickTicks++;
        if (antiKickTicks >= 40) {
            antiKickTicks = 0;
            PlayerUtil.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(
                    mc.player.getX(), mc.player.getY() - 0.04, mc.player.getZ(), false
            ));
        }
    }

    /**
     * Adjust the movement vector to avoid solid blocks in the path.
     */
    private Vec3d adjustForObstacles(Vec3d pos, Vec3d motion) {
        // Check a few blocks ahead in the direction of travel
        Vec3d ahead = pos.add(motion.normalize().multiply(2.0));
        BlockPos checkPos = BlockPos.ofFloored(ahead.x, ahead.y, ahead.z);

        if (mc.world != null && !mc.world.getBlockState(checkPos).isAir()) {
            // Try going higher to clear the obstacle
            BlockPos above = checkPos.up(2);
            if (mc.world.getBlockState(above).isAir()) {
                return new Vec3d(motion.x * 0.5, Math.max(motion.y, 0.3), motion.z * 0.5);
            }

            // Try going around (shift sideways)
            Vec3d perpendicular = new Vec3d(-motion.z, 0, motion.x).normalize().multiply(0.3);
            BlockPos sidePos = BlockPos.ofFloored(pos.add(perpendicular).x, pos.y, pos.add(perpendicular).z);
            if (mc.world.getBlockState(sidePos).isAir()) {
                return motion.add(perpendicular);
            }

            // Fall back: go straight up
            return new Vec3d(0, 0.5, 0);
        }

        return motion;
    }

    @Override
    public String getHudInfo() {
        return String.format("[%.0f, %.0f, %.0f | %.1fm]",
                targetX.getValue(), targetY.getValue(), targetZ.getValue(), distanceRemaining);
    }
}
