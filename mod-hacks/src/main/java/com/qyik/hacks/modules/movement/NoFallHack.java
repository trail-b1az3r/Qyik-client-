package com.qyik.hacks.modules.movement;

import com.qyik.hacks.event.EventHandler;
import com.qyik.hacks.event.events.TickEvent;
import com.qyik.hacks.modules.HackModule;
import com.qyik.hacks.util.PlayerUtil;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import org.lwjgl.glfw.GLFW;

/**
 * Prevents fall damage by sending a ground-state packet to the server before impact.
 * The server believes the player is on the ground, so no fall damage is applied.
 */
public class NoFallHack extends HackModule {

    public NoFallHack() {
        super("NoFall", "Prevents fall damage", Category.MOVEMENT, GLFW.GLFW_KEY_N);
    }

    @Override
    @EventHandler
    public void onTick(TickEvent event) {
        if (!PlayerUtil.isInGame()) return;

        // If the player is falling and has accumulated enough fall distance to take damage
        if (mc.player.fallDistance > 2.5f) {
            // Send a position packet claiming the player is on the ground
            // The server will reset the fall distance counter
            PlayerUtil.sendPacket(new PlayerMoveC2SPacket.OnGroundOnly(true));

            // Also check if we're about to land (within a few blocks of ground)
            if (isNearGround(3)) {
                // Extra safety: send full position with onGround=true
                PlayerUtil.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(
                        mc.player.getX(),
                        mc.player.getY(),
                        mc.player.getZ(),
                        true
                ));
            }
        }
    }

    /**
     * Check if there is solid ground within the specified number of blocks below the player.
     */
    private boolean isNearGround(int distance) {
        if (mc.world == null || mc.player == null) return false;

        for (int i = 0; i <= distance; i++) {
            net.minecraft.util.math.BlockPos below = mc.player.getBlockPos().down(i);
            if (!mc.world.getBlockState(below).isAir()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String getHudInfo() {
        if (mc.player != null && mc.player.fallDistance > 0) {
            return String.format("[%.1f]", mc.player.fallDistance);
        }
        return "";
    }
}
