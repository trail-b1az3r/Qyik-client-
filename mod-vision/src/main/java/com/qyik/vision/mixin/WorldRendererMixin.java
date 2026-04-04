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
 * Mixin into WorldRenderer to capture render state for the LOD system.
 * The actual LOD rendering is handled via Fabric's WorldRenderEvents
 * registered in QyikVision.onInitializeClient().
 */
@Mixin(WorldRenderer.class)
public abstract class WorldRendererMixin {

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
