package com.qyik.vision.mixin;

import com.qyik.vision.QyikVision;
import com.qyik.vision.chunk.ChunkDataExtractor;
import com.qyik.vision.lod.LODWorld;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientChunkManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.s2c.play.ChunkData;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Consumer;

/**
 * Mixin into ClientChunkManager to capture chunk data as it arrives from the server.
 * When chunks are loaded or replaced, extracts LOD-relevant data (heightmap, colors,
 * biomes) and feeds it into the LOD generation pipeline.
 *
 * This is the primary data capture point for the LOD system - every chunk the client
 * receives passes through here and gets its LOD representation generated.
 */
@Mixin(ClientChunkManager.class)
public abstract class ChunkStatusMixin {

    @Shadow
    private ClientWorld world;

    @Unique
    private ChunkDataExtractor qyikVision$extractor;

    @Unique
    private boolean qyikVision$initialized = false;

    /**
     * Ensure the extractor is initialized lazily (world may not be set at construction time).
     */
    @Unique
    private void qyikVision$ensureInitialized() {
        if (qyikVision$initialized) return;

        QyikVision instance = QyikVision.getInstance();
        if (instance == null || instance.getLodWorld() == null) return;

        qyikVision$extractor = new ChunkDataExtractor(instance.getLodWorld());
        qyikVision$initialized = true;
    }

    /**
     * Hook into chunk loading from the network.
     * This is called when the server sends a full chunk data packet to the client.
     * The chunk is fully decoded and ready for LOD extraction at this point.
     */
    @Inject(
        method = "loadChunkFromPacket",
        at = @At("RETURN"),
        require = 0
    )
    private void qyikVision$onChunkLoaded(
            int x, int z,
            PacketByteBuf buf,
            NbtCompound nbt,
            Consumer<ChunkData.BlockEntityVisitor> consumer,
            CallbackInfoReturnable<WorldChunk> cir) {

        WorldChunk chunk = cir.getReturnValue();
        if (chunk == null) return;

        qyikVision$ensureInitialized();
        if (qyikVision$extractor == null) return;

        try {
            // Extract LOD data on the render thread to avoid threading issues
            // with block state access. The LODWorld will move the actual processing
            // to a background thread.
            qyikVision$extractor.extractChunkData(world, chunk);
        } catch (Exception e) {
            QyikVision.LOGGER.error("[QyikVision] Failed to extract LOD data for chunk ({}, {})",
                x, z, e);
        }
    }

    /**
     * Hook into chunk unloading.
     * We keep the LOD data (that's the whole purpose), but log it for debugging.
     */
    @Inject(
        method = "unload",
        at = @At("HEAD"),
        require = 0
    )
    private void qyikVision$onChunkUnloaded(int chunkX, int chunkZ, CallbackInfo ci) {
        // LOD data is intentionally retained after chunk unload.
        // The LODWorld handles eviction based on distance from camera.
        if (qyikVision$extractor != null) {
            qyikVision$extractor.onChunkUnload(chunkX, chunkZ);
        }
    }
}
