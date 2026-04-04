package com.qyik.hacks.modules.world;

import com.qyik.hacks.event.EventHandler;
import com.qyik.hacks.event.events.TickEvent;
import com.qyik.hacks.modules.HackModule;
import com.qyik.hacks.modules.Setting;
import com.qyik.hacks.util.PlayerUtil;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import org.lwjgl.glfw.GLFW;

/**
 * Forces chunk loading in a configurable radius around the player.
 * Works by periodically sending position packets at chunk boundary positions,
 * encouraging the server to load and send chunks in that radius.
 */
public class ChunkLoaderHack extends HackModule {

    private final Setting<Integer> radius = intSetting("Radius", "Chunk load radius (in chunks)", 8, 2, 32);
    private final Setting<Integer> interval = intSetting("Interval", "Ticks between load requests", 20, 5, 100);

    private int tickCounter = 0;
    private int currentChunkX = 0;
    private int currentChunkZ = 0;
    private int loadPhase = 0;

    public ChunkLoaderHack() {
        super("ChunkLoader", "Forces chunk loading in radius", Category.WORLD, GLFW.GLFW_KEY_L);
    }

    @Override
    public void onEnable() {
        super.onEnable();
        tickCounter = 0;
        loadPhase = 0;
        if (mc.player != null) {
            currentChunkX = mc.player.getChunkPos().x;
            currentChunkZ = mc.player.getChunkPos().z;
        }
    }

    @Override
    @EventHandler
    public void onTick(TickEvent event) {
        if (!PlayerUtil.isInGame()) return;

        tickCounter++;
        if (tickCounter < interval.getValue()) return;
        tickCounter = 0;

        int playerChunkX = mc.player.getChunkPos().x;
        int playerChunkZ = mc.player.getChunkPos().z;
        int r = radius.getValue();

        // Cycle through chunk positions around the player in a spiral pattern
        // Each tick interval, we "visit" a different chunk position
        int totalChunks = (2 * r + 1) * (2 * r + 1);
        loadPhase = (loadPhase + 1) % totalChunks;

        // Convert loadPhase to chunk offset using a simple grid scan
        int offsetX = (loadPhase % (2 * r + 1)) - r;
        int offsetZ = (loadPhase / (2 * r + 1)) - r;

        int targetChunkX = playerChunkX + offsetX;
        int targetChunkZ = playerChunkZ + offsetZ;

        // Convert chunk coords to block coords (center of chunk)
        double blockX = targetChunkX * 16 + 8;
        double blockZ = targetChunkZ * 16 + 8;

        // Send a position packet at the target chunk to encourage loading
        // The server processes position updates and loads nearby chunks
        PlayerUtil.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(
                blockX, mc.player.getY(), blockZ, mc.player.isOnGround()
        ));

        // Immediately send real position back to avoid teleporting server-side
        PlayerUtil.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(
                mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.isOnGround()
        ));
    }

    @Override
    public String getHudInfo() {
        return String.format("[%d chunks]", radius.getValue());
    }
}
