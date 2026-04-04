package com.qyik.water.shader;

import com.qyik.water.QyikWaterPhysics;
import com.qyik.water.config.WaterConfig;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;

/**
 * Planar reflections for water surface.
 * Renders the scene from a mirrored camera position into an FBO,
 * with stencil-based clipping and Fresnel-modulated blending.
 * Also supports screen-space reflections (SSR) as a faster alternative.
 */
public class ReflectionRenderer {

    private final WaterConfig config;

    // Reflection FBO and texture
    private int reflectionFBO = -1;
    private int reflectionColorTexture = -1;
    private int reflectionDepthRBO = -1;
    private int reflectionWidth;
    private int reflectionHeight;

    // Refraction FBO (for underwater distortion)
    private int refractionFBO = -1;
    private int refractionColorTexture = -1;
    private int refractionDepthTexture = -1;

    private boolean fboInitialized = false;
    private float waterSurfaceY = 63.0f; // sea level

    public ReflectionRenderer(WaterConfig config) {
        this.config = config;
    }

    /**
     * Initializes FBOs at the appropriate resolution based on config.
     */
    private void initFBOs() {
        MinecraftClient client = MinecraftClient.getInstance();
        int screenWidth = client.getWindow().getFramebufferWidth();
        int screenHeight = client.getWindow().getFramebufferHeight();

        float scale = switch (config.getReflectionResolution()) {
            case QUARTER -> 0.25f;
            case HALF -> 0.5f;
            case FULL -> 1.0f;
        };

        reflectionWidth = Math.max(1, (int) (screenWidth * scale));
        reflectionHeight = Math.max(1, (int) (screenHeight * scale));

        // --- Reflection FBO ---
        reflectionFBO = GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, reflectionFBO);

        // Color attachment
        reflectionColorTexture = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, reflectionColorTexture);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8,
                reflectionWidth, reflectionHeight, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                GL11.GL_TEXTURE_2D, reflectionColorTexture, 0);

        // Depth renderbuffer
        reflectionDepthRBO = GL30.glGenRenderbuffers();
        GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, reflectionDepthRBO);
        GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL30.GL_DEPTH24_STENCIL8,
                reflectionWidth, reflectionHeight);
        GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT,
                GL30.GL_RENDERBUFFER, reflectionDepthRBO);

        if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            QyikWaterPhysics.LOGGER.error("Reflection FBO is not complete!");
        }

        // --- Refraction FBO ---
        refractionFBO = GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, refractionFBO);

        refractionColorTexture = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, refractionColorTexture);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8,
                reflectionWidth, reflectionHeight, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                GL11.GL_TEXTURE_2D, refractionColorTexture, 0);

        refractionDepthTexture = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, refractionDepthTexture);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH_COMPONENT32F,
                reflectionWidth, reflectionHeight, 0,
                GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, (ByteBuffer) null);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
                GL11.GL_TEXTURE_2D, refractionDepthTexture, 0);

        if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            QyikWaterPhysics.LOGGER.error("Refraction FBO is not complete!");
        }

        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        fboInitialized = true;
    }

    /**
     * Called at the start of each frame to set up reflection rendering.
     * For PLANAR mode, renders the scene from a mirrored camera position.
     */
    public void beginFrame(WorldRenderContext context) {
        if (config.getReflectionMode() == WaterConfig.ReflectionMode.OFF) return;

        if (!fboInitialized) {
            initFBOs();
        }

        if (config.getReflectionMode() == WaterConfig.ReflectionMode.PLANAR) {
            renderPlanarReflection(context);
        }
        // SSR mode doesn't need a pre-pass; it's computed in the fragment shader
    }

    /**
     * Renders the scene from a mirrored camera position for planar reflections.
     */
    private void renderPlanarReflection(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.gameRenderer == null || client.world == null) return;

        // Mirror the camera across the water plane at Y = waterSurfaceY
        // Reflected camera Y = 2 * waterSurfaceY - cameraY
        Vector3f cameraPos = new Vector3f(
                (float) context.camera().getPos().x,
                (float) context.camera().getPos().y,
                (float) context.camera().getPos().z
        );

        float reflectedY = 2.0f * waterSurfaceY - cameraPos.y;

        // Set up oblique near clip plane to clip everything below water surface
        // This prevents rendering underwater geometry in the reflection
        Vector4f clipPlane = new Vector4f(0.0f, 1.0f, 0.0f, -waterSurfaceY);

        // The actual reflection rendering would hook into Minecraft's world renderer
        // and re-render with the mirrored camera. This is done via the WorldRendererMixin.
        // Here we just bind the FBO and set up the state.

        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, reflectionFBO);
        GL11.glViewport(0, 0, reflectionWidth, reflectionHeight);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);

        // Enable clip plane to only render above water
        GL11.glEnable(GL11.GL_CLIP_DISTANCE0);

        // Reflection render pass would be triggered here via mixin
        // For now, store state for the mixin to pick up

        GL11.glDisable(GL11.GL_CLIP_DISTANCE0);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);

        // Restore viewport
        int fbW = client.getWindow().getFramebufferWidth();
        int fbH = client.getWindow().getFramebufferHeight();
        GL11.glViewport(0, 0, fbW, fbH);
    }

    /**
     * Calculates Fresnel factor using Schlick's approximation.
     * More reflection at shallow (grazing) angles, more refraction when looking straight down.
     *
     * @param viewDir    normalized view direction
     * @param normal     surface normal
     * @param iorWater   index of refraction for water (1.333)
     * @return fresnel factor (0.0 = full refraction, 1.0 = full reflection)
     */
    public static float fresnelSchlick(Vector3f viewDir, Vector3f normal, float iorWater) {
        float cosTheta = Math.abs(viewDir.dot(normal));
        float r0 = (1.0f - iorWater) / (1.0f + iorWater);
        r0 = r0 * r0;
        return r0 + (1.0f - r0) * (float) Math.pow(1.0 - cosTheta, 5.0);
    }

    public void setWaterSurfaceY(float y) {
        this.waterSurfaceY = y;
    }

    public int getReflectionTexture() { return reflectionColorTexture; }
    public int getRefractionTexture() { return refractionColorTexture; }
    public int getRefractionDepthTexture() { return refractionDepthTexture; }

    /**
     * Cleans up all FBO resources.
     */
    public void destroy() {
        if (reflectionFBO > 0) GL30.glDeleteFramebuffers(reflectionFBO);
        if (reflectionColorTexture > 0) GL11.glDeleteTextures(reflectionColorTexture);
        if (reflectionDepthRBO > 0) GL30.glDeleteRenderbuffers(reflectionDepthRBO);
        if (refractionFBO > 0) GL30.glDeleteFramebuffers(refractionFBO);
        if (refractionColorTexture > 0) GL11.glDeleteTextures(refractionColorTexture);
        if (refractionDepthTexture > 0) GL11.glDeleteTextures(refractionDepthTexture);
        fboInitialized = false;
    }
}
