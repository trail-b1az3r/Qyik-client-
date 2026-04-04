package com.qyik.hacks.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.network.packet.Packet;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Utility methods for player interaction, rotation calculations, and packet sending.
 */
public final class PlayerUtil {

    private static final MinecraftClient mc = MinecraftClient.getInstance();

    private PlayerUtil() {
    }

    /**
     * Get the local player entity, or null if not in a world.
     */
    public static ClientPlayerEntity getPlayer() {
        return mc.player;
    }

    /**
     * Get the client world, or null if not connected.
     */
    public static ClientWorld getWorld() {
        return mc.world;
    }

    /**
     * Check if the player is in-game and connected.
     */
    public static boolean isInGame() {
        return mc.player != null && mc.world != null;
    }

    /**
     * Send a packet to the server.
     */
    public static void sendPacket(Packet<?> packet) {
        if (mc.getNetworkHandler() != null) {
            mc.getNetworkHandler().sendPacket(packet);
        }
    }

    /**
     * Set the player's velocity directly.
     */
    public static void setMotion(double x, double y, double z) {
        if (mc.player != null) {
            mc.player.setVelocity(x, y, z);
        }
    }

    /**
     * Set the player's velocity from a Vec3d.
     */
    public static void setMotion(Vec3d motion) {
        if (mc.player != null) {
            mc.player.setVelocity(motion);
        }
    }

    /**
     * Calculate yaw angle from the player to a target position.
     */
    public static float getYawTo(Vec3d target) {
        if (mc.player == null) return 0;
        double dx = target.x - mc.player.getX();
        double dz = target.z - mc.player.getZ();
        return (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
    }

    /**
     * Calculate pitch angle from the player to a target position.
     */
    public static float getPitchTo(Vec3d target) {
        if (mc.player == null) return 0;
        double dx = target.x - mc.player.getX();
        double dy = target.y - (mc.player.getY() + mc.player.getEyeHeight(mc.player.getPose()));
        double dz = target.z - mc.player.getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);
        return (float) -Math.toDegrees(Math.atan2(dy, dist));
    }

    /**
     * Calculate yaw and pitch to look at a target position.
     *
     * @return float array [yaw, pitch]
     */
    public static float[] getRotationsTo(Vec3d target) {
        return new float[]{getYawTo(target), getPitchTo(target)};
    }

    /**
     * Calculate yaw and pitch to look at an entity's eye position.
     */
    public static float[] getRotationsTo(Entity entity) {
        Vec3d eyePos = entity.getEyePos();
        return getRotationsTo(eyePos);
    }

    /**
     * Smoothly interpolate current rotation towards a target rotation.
     *
     * @param current  current angle in degrees
     * @param target   target angle in degrees
     * @param speed    interpolation speed (0.0 - 1.0)
     * @return interpolated angle
     */
    public static float smoothRotation(float current, float target, float speed) {
        float delta = MathHelper.wrapDegrees(target - current);
        return current + delta * MathHelper.clamp(speed, 0.0f, 1.0f);
    }

    /**
     * Compute the horizontal distance between two positions.
     */
    public static double horizontalDistance(Vec3d a, Vec3d b) {
        double dx = a.x - b.x;
        double dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * Compute the 3D distance between two positions.
     */
    public static double distance3D(Vec3d a, Vec3d b) {
        return a.distanceTo(b);
    }

    /**
     * Get the direction vector based on the player's current yaw, for movement calculations.
     */
    public static Vec3d getDirectionVector(float yaw) {
        float rad = (float) Math.toRadians(yaw);
        return new Vec3d(-MathHelper.sin(rad), 0, MathHelper.cos(rad));
    }

    /**
     * Get the forward movement vector at a given speed, accounting for strafe and forward input.
     */
    public static Vec3d getMovementVector(float speed) {
        if (mc.player == null) return Vec3d.ZERO;
        float forward = mc.player.input.movementForward;
        float strafe = mc.player.input.movementSideways;

        if (forward == 0 && strafe == 0) {
            return Vec3d.ZERO;
        }

        float yaw = mc.player.getYaw();
        if (forward != 0) {
            if (strafe > 0) yaw -= (forward > 0 ? 45 : -45);
            else if (strafe < 0) yaw += (forward > 0 ? 45 : -45);
            strafe = 0;
            forward = forward > 0 ? 1 : -1;
        }

        float sin = MathHelper.sin((float) Math.toRadians(yaw));
        float cos = MathHelper.cos((float) Math.toRadians(yaw));
        return new Vec3d(
                (forward * -sin + strafe * cos) * speed,
                0,
                (forward * cos + strafe * sin) * speed
        );
    }
}
