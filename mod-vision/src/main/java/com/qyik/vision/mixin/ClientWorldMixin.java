package com.qyik.vision.mixin;

import com.qyik.vision.QyikVision;
import com.qyik.vision.chunk.ChunkDataExtractor;
import com.qyik.vision.lod.LODWorld;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.registry.RegistryKey;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin into ClientWorld to hook chunk load/unload events and dimension changes.
 * Feeds loaded chunk data into the ChunkDataExtractor for LOD generation,
 * and triggers LODWorld swaps on dimension changes.
 *
 * Entity tracking, chunk color reset, and disconnect handling are done via
 * Fabric API events registered in QyikVision.onInitializeClient().
 */
@Mixin(ClientWorld.class)
public abstract class ClientWorldMixin {

    @Unique
    private ChunkDataExtractor qyikVision$extractor;

    @Unique
    private boolean qyikVision$extractorInitialized = false;

    /**
     * Capture world initialization to set up the LOD extraction pipeline
     * and trigger dimension change handling.
     */
    @Inject(
        method = "<init>",
        at = @At("RETURN")
    )
    private void qyikVision$onWorldInit(CallbackInfo ci) {
        QyikVision instance = QyikVision.getInstance();
        if (instance == null) return;

        ClientWorld self = (ClientWorld) (Object) this;
        LODWorld lodWorld = instance.getLodWorld();
        if (lodWorld == null) return;

        qyikVision$extractor = new ChunkDataExtractor(lodWorld);
        qyikVision$extractorInitialized = true;

        // Notify the mod of the dimension/world change
        RegistryKey<World> dimKey = self.getRegistryKey();
        String dimensionId = dimKey.getValue().toString();
        instance.onWorldChanged(dimensionId);

        QyikVision.LOGGER.debug("[QyikVision] ClientWorld initialized for dimension: {}", dimensionId);
    }

    /**
     * Extracts LOD data from a world chunk. Called from ChunkStatusMixin
     * or can be invoked directly when a chunk is loaded.
     */
    @Unique
    public void qyikVision$extractChunkForLOD(WorldChunk chunk) {
        if (!qyikVision$extractorInitialized || qyikVision$extractor == null) return;
        if (chunk == null) return;

        try {
            ClientWorld self = (ClientWorld) (Object) this;
            qyikVision$extractor.extractChunkData(self, chunk);
        } catch (Exception e) {
            QyikVision.LOGGER.error("[QyikVision] Failed to extract chunk data at ({}, {})",
                chunk.getPos().x, chunk.getPos().z, e);
        }
    }
}
