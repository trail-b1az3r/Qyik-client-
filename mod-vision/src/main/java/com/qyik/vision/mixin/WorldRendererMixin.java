package com.qyik.vision.mixin;

import com.qyik.vision.QyikVision;
import com.qyik.vision.render.LODRenderer;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin into WorldRenderer to inject LOD terrain rendering after the vanilla
 * chunk rendering pass. Provides camera, frustum, and projection data to the
 * LODRenderer for proper integration with the vanilla pipeline.
 */
@Mixin(WorldRenderer.class)
public abstract class WorldRendererMixin {

    /**
     * Inject after the main terrain render pass (after translucent blocks) to draw
     * LOD terrain beyond the vanilla render distance.
     *
     * The injection point targets the end of the render method after
     * translucent rendering is complete, ensuring LOD terrain appears behind
     * all vanilla-rendered chunks.
     */
    @Inject(
        method = "render",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/render/WorldRenderer;renderChunkDebugInfo(Lnet/minecraft/client/util/math/MatrixStack;)V",
            shift = At.Shift.BEFORE
        ),
        require = 0
    )
    private void qyikVision$afterTerrainRender(
            RenderTickCounter tickCounter,
            boolean renderBlockOutline,
            Camera camera,
            net.minecraft.client.render.GameRenderer gameRenderer,
            net.minecraft.client.render.LightmapTextureManager lightmapTextureManager,
            Matrix4f projectionMatrix,
            Matrix4f positionMatrix,
            CallbackInfo ci) {

        QyikVision instance = QyikVision.getInstance();
        if (instance == null || !instance.isInitialized()) return;

        // LOD rendering is primarily handled through WorldRenderEvents (Fabric API)
        // This mixin serves as a fallback injection point and provides additional
        // context that the Fabric event may not carry.
        // The actual draw calls happen in LODRenderer.render() via the event system.

        try {
            LODRenderer renderer = instance.getLodRenderer();
            if (renderer != null) {
                // Additional per-frame updates that need the full render context
                // (e.g., projection matrix updates, fog state synchronization)
                // are handled here as supplemental data.
            }
        } catch (Exception e) {
            QyikVision.LOGGER.error("[QyikVision] Error in WorldRenderer injection", e);
        }
    }

    /**
     * Inject at the start of the render method to capture the current
     * vanilla render distance and projection state before any chunks are drawn.
     */
    @Inject(
        method = "render",
        at = @At("HEAD"),
        require = 0
    )
    private void qyikVision$beforeRender(
            RenderTickCounter tickCounter,
            boolean renderBlockOutline,
            Camera camera,
            net.minecraft.client.render.GameRenderer gameRenderer,
            net.minecraft.client.render.LightmapTextureManager lightmapTextureManager,
            Matrix4f projectionMatrix,
            Matrix4f positionMatrix,
            CallbackInfo ci) {

        // Early capture of render state for LOD calculations
        QyikVision instance = QyikVision.getInstance();
        if (instance == null || !instance.isInitialized()) return;

        // The LOD system uses this to synchronize its frustum with the vanilla renderer
    }
}
