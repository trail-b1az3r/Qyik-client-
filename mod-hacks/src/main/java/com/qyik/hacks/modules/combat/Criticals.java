package com.qyik.hacks.modules.combat;

import com.qyik.hacks.event.EventHandler;
import com.qyik.hacks.event.events.TickEvent;
import com.qyik.hacks.modules.HackModule;
import com.qyik.hacks.util.PlayerUtil;
import net.minecraft.entity.Entity;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import org.lwjgl.glfw.GLFW;

/**
 * Forces critical hits on every attack by performing a small jump before each hit.
 * Critical hits require the player to be falling and not on the ground.
 * This module spoofs the position packets to simulate a mini-jump.
 */
public class Criticals extends HackModule {

    /** Tracks whether we just attacked to apply the critical jump on the next tick. */
    private boolean justAttacked = false;
    private int jumpTicks = 0;

    public Criticals() {
        super("Criticals", "Forces critical hits on every attack", Category.COMBAT, GLFW.GLFW_KEY_C);
    }

    @Override
    @EventHandler
    public void onTick(TickEvent event) {
        if (!PlayerUtil.isInGame()) return;

        // Detect when the player attacks by checking the attack cooldown reset
        // We hook into the attack by monitoring the hand swing
        if (mc.player.handSwinging && mc.player.handSwingTicks == 0) {
            // Player just started a swing - apply critical packets
            applyCriticalPackets();
        }
    }

    /**
     * Send position packets that simulate a tiny jump to force a critical hit.
     * The server sees us as "falling" which satisfies the critical hit condition.
     *
     * Sequence: slightly up, then back to original position
     * The server calculates fall distance and awards a critical hit.
     */
    private void applyCriticalPackets() {
        if (mc.player == null || !mc.player.isOnGround()) return;

        double x = mc.player.getX();
        double y = mc.player.getY();
        double z = mc.player.getZ();

        // Send packets simulating a tiny hop
        // Jump up slightly
        PlayerUtil.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(
                x, y + 0.0625, z, false
        ));
        // Apex
        PlayerUtil.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(
                x, y + 0.0433, z, false
        ));
        // Falling
        PlayerUtil.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(
                x, y + 0.0125, z, false
        ));
        // Back to ground
        PlayerUtil.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(
                x, y, z, true
        ));
    }

    @Override
    public String getHudInfo() {
        return "";
    }
}
