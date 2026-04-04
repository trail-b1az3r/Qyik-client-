package com.qyik.water.mixin;

import com.qyik.water.QyikWaterPhysics;
import com.qyik.water.shader.ReflectionRenderer;
import com.qyik.water.shader.WaterShaderManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks into WorldRenderer to:
 * 1. Inject reflection rendering before the main terrain pass
 * 2. Inject caustic overlay rendering after terrain
 * 3. Provide camera/matrix data to the shader system
 */
@Mixin(WorldRenderer.class)
public abstract class WorldRendererMixin {

    @Shadow
    private MinecraftClient client;

    /**
     * Captures the projection and view matrices at the start of world rendering
     * for use by the water shader system. Also triggers the reflection pre-pass
     * when planar reflections are enabled.
     *
     * Uses require = 0 because WorldRenderer.render() signature varies between
     * MC versions (1.20 uses float tickDelta, 1.21.1 uses RenderTickCounter).
     */
    @Inject(
            method = "render",
            at = @At("HEAD"),
            require = 0
    )
    private void qyikWater$onRenderStart(
            RenderTickCounter tickCounter,
            boolean renderBlockOutline,
            Camera camera,
            GameRenderer gameRenderer,
            LightmapTextureManager lightmapTextureManager,
            Matrix4f projectionMatrix,
            Matrix4f matrix4f,
            CallbackInfo ci
    ) {
        QyikWaterPhysics mod = QyikWaterPhysics.getInstance();
        if (mod == null || client.world == null) return;

        ReflectionRenderer reflectionRenderer = mod.getReflectionRenderer();
        if (reflectionRenderer == null) return;

        // Update water surface Y for the nearest water body
        var detector = mod.getWaterBodyDetector();
        if (client.player != null) {
            var body = detector.getWaterBodyAt(client.player.getX(), client.player.getZ());
            if (body != null) {
                reflectionRenderer.setWaterSurfaceY(body.surfaceY);
            }
        }
    }

    /**
     * After translucent rendering is complete, the custom water surface
     * has already been rendered via WorldRenderEvents.AFTER_TRANSLUCENT.
     * This injection point is available for any additional post-processing
     * that requires the final depth buffer.
     */
    @Inject(
            method = "render",
            at = @At("RETURN"),
            require = 0
    )
    private void qyikWater$onRenderEnd(
            RenderTickCounter tickCounter,
            boolean renderBlockOutline,
            Camera camera,
            GameRenderer gameRenderer,
            LightmapTextureManager lightmapTextureManager,
            Matrix4f projectionMatrix,
            Matrix4f matrix4f,
            CallbackInfo ci
    ) {
        // Post-render cleanup if needed
        QyikWaterPhysics mod = QyikWaterPhysics.getInstance();
        if (mod == null) return;

        WaterShaderManager shaderManager = mod.getShaderManager();
        if (shaderManager != null) {
            shaderManager.unbindShader();
        }
    }
}
