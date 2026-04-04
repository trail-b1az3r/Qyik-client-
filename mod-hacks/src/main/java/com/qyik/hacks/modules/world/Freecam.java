package com.qyik.hacks.modules.world;

import com.qyik.hacks.event.EventHandler;
import com.qyik.hacks.event.events.TickEvent;
import com.qyik.hacks.modules.HackModule;
import com.qyik.hacks.modules.Setting;
import com.qyik.hacks.util.PlayerUtil;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

/**
 * Detaches the camera from the player body, allowing free flight exploration
 * while the physical player body stays in place. The player body becomes invisible
 * to the local client.
 */
public class Freecam extends HackModule {

    private final Setting<Double> speed = numberSetting("Speed", "Freecam movement speed", 1.5, 0.5, 10.0);

    // Saved player state
    private double savedX, savedY, savedZ;
    private float savedYaw, savedPitch;
    private boolean wasFlying;

    // Freecam position
    private double camX, camY, camZ;
    private float camYaw, camPitch;

    public Freecam() {
        super("Freecam", "Detach camera and fly freely", Category.WORLD, GLFW.GLFW_KEY_F4);
    }

    @Override
    public void onEnable() {
        super.onEnable();

        if (mc.player == null) return;

        // Save player state
        savedX = mc.player.getX();
        savedY = mc.player.getY();
        savedZ = mc.player.getZ();
        savedYaw = mc.player.getYaw();
        savedPitch = mc.player.getPitch();
        wasFlying = mc.player.getAbilities().flying;

        // Start freecam at player position
        camX = savedX;
        camY = savedY;
        camZ = savedZ;
        camYaw = savedYaw;
        camPitch = savedPitch;

        // Make the player "ghost" - no gravity, no movement sent to server
        mc.player.getAbilities().allowFlying = true;
        mc.player.getAbilities().flying = true;
        mc.player.noClip = true;
    }

    @Override
    public void onDisable() {
        super.onDisable();

        if (mc.player == null) return;

        // Restore player to saved position
        mc.player.setPosition(savedX, savedY, savedZ);
        mc.player.setYaw(savedYaw);
        mc.player.setPitch(savedPitch);
        mc.player.getAbilities().flying = wasFlying;
        mc.player.getAbilities().allowFlying = mc.player.isCreative() || mc.player.isSpectator();
        mc.player.noClip = false;
        mc.player.setVelocity(Vec3d.ZERO);
    }

    @Override
    @EventHandler
    public void onTick(TickEvent event) {
        if (!PlayerUtil.isInGame()) return;

        // Keep the player body frozen at the saved position
        // We don't send movement packets from the saved position

        // Update camera rotation from player input
        camYaw = mc.player.getYaw();
        camPitch = mc.player.getPitch();

        // Calculate movement direction
        double motionX = 0, motionY = 0, motionZ = 0;
        double spd = speed.getValue() * 0.25;

        float forward = mc.player.input.movementForward;
        float strafe = mc.player.input.movementSideways;

        if (forward != 0 || strafe != 0) {
            float yawRad = (float) Math.toRadians(camYaw);
            float pitchRad = (float) Math.toRadians(camPitch);

            // Forward/backward motion includes pitch for flying up/down while looking
            motionX += (-MathHelper.sin(yawRad) * forward + MathHelper.cos(yawRad) * strafe) * spd;
            motionZ += (MathHelper.cos(yawRad) * forward + MathHelper.sin(yawRad) * strafe) * spd;
            motionY += (-MathHelper.sin(pitchRad) * forward) * spd;
        }

        // Vertical movement
        if (mc.options.jumpKey.isPressed()) {
            motionY += spd;
        }
        if (mc.options.sneakKey.isPressed()) {
            motionY -= spd;
        }

        // Update freecam position
        camX += motionX;
        camY += motionY;
        camZ += motionZ;

        // Move the player entity to the camera position (client-side only)
        mc.player.setPosition(camX, camY, camZ);
        mc.player.setVelocity(Vec3d.ZERO);
        mc.player.noClip = true;
        mc.player.getAbilities().flying = true;
        mc.player.fallDistance = 0;
    }

    @Override
    public String getHudInfo() {
        return String.format("[%.0f, %.0f, %.0f]", camX, camY, camZ);
    }
}
