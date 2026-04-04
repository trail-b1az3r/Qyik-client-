package com.qyik.hacks.modules.movement;

import com.qyik.hacks.event.EventHandler;
import com.qyik.hacks.event.events.TickEvent;
import com.qyik.hacks.modules.HackModule;
import com.qyik.hacks.modules.Setting;
import com.qyik.hacks.util.PlayerUtil;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

/**
 * Creative-style flight in survival mode with configurable speed and anti-kick.
 */
public class FlyHack extends HackModule {

    private final Setting<Double> speed = numberSetting("Speed", "Flight speed multiplier", 2.0, 0.5, 10.0);
    private final Setting<Boolean> antiKick = booleanSetting("Anti-Kick", "Small downward movement to avoid fly kick", true);

    private int tickCounter = 0;

    public FlyHack() {
        super("Fly", "Creative-style flight in survival", Category.MOVEMENT, GLFW.GLFW_KEY_G);
    }

    @Override
    public void onEnable() {
        super.onEnable();
        tickCounter = 0;
        if (mc.player != null) {
            mc.player.getAbilities().flying = true;
        }
    }

    @Override
    public void onDisable() {
        super.onDisable();
        if (mc.player != null) {
            mc.player.getAbilities().flying = false;
            mc.player.getAbilities().allowFlying = mc.player.isCreative() || mc.player.isSpectator();
        }
    }

    @Override
    @EventHandler
    public void onTick(TickEvent event) {
        if (!PlayerUtil.isInGame()) return;

        // Enable flight ability
        mc.player.getAbilities().allowFlying = true;
        mc.player.getAbilities().flying = true;
        mc.player.getAbilities().setFlySpeed((float) (speed.getValue() * 0.05f));

        // Determine vertical motion
        double motionY = 0;
        if (mc.options.jumpKey.isPressed()) {
            motionY = speed.getValue() * 0.15;
        } else if (mc.options.sneakKey.isPressed()) {
            motionY = -speed.getValue() * 0.15;
        }

        // Horizontal motion based on input
        Vec3d horizontal = PlayerUtil.getMovementVector((float) (speed.getValue() * 0.25));
        mc.player.setVelocity(horizontal.x, motionY, horizontal.z);

        // Anti-kick: send a small downward movement packet every 40 ticks
        // to prevent the server from detecting sustained flight
        if (antiKick.getValue()) {
            tickCounter++;
            if (tickCounter >= 40) {
                tickCounter = 0;
                // Send a position packet showing a tiny drop, then return to current pos
                double x = mc.player.getX();
                double y = mc.player.getY();
                double z = mc.player.getZ();
                PlayerUtil.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(
                        x, y - 0.04, z, false
                ));
                PlayerUtil.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(
                        x, y, z, false
                ));
            }
        }

        // Prevent fall damage accumulation
        mc.player.fallDistance = 0;
    }

    @Override
    public String getHudInfo() {
        return String.format("[%.1f]", speed.getValue());
    }
}
