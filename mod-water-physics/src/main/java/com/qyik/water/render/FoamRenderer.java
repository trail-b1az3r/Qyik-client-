package com.qyik.water.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.qyik.water.config.WaterConfig;
import com.qyik.water.physics.WaveGrid;
import com.qyik.water.physics.WaveSimulation;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Map;

/**
 * Renders white foam at wave crests and shorelines.
 * Foam intensity is driven by wave height gradient magnitude and
 * proximity to solid blocks (shoreline detection).
 * Includes animated scrolling foam texture and distance-based fading.
 */
public class FoamRenderer {

    private final WaveSimulation simulation;
    private final WaterConfig config;

    // Foam animation
    private float foamScrollOffset = 0.0f;
    private static final float FOAM_SCROLL_SPEED = 0.02f;

    // Foam rendering thresholds
    private static final float GRADIENT_THRESHOLD = 0.25f;
    private static final float CREST_HEIGHT_THRESHOLD = 0.4f;
    private static final float SHORELINE_DISTANCE = 1.5f;
    private static final float MAX_FOAM_RENDER_DISTANCE = 96.0f;

    public FoamRenderer(WaveSimulation simulation, WaterConfig config) {
        this.simulation = simulation;
        this.config = config;
    }

    /**
     * Renders foam overlays on top of the water surface.
     */
    public void render(WorldRenderContext context, float tickDelta) {
        if (!config.isFoamEnabled() || config.getFoamIntensity() <= 0.0f) return;

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return;

        Camera camera = context.camera();
        double camX = camera.getPos().x;
        double camY = camera.getPos().y;
        double camZ = camera.getPos().z;

        // Advance foam animation
        foamScrollOffset += FOAM_SCROLL_SPEED * tickDelta;
        if (foamScrollOffset > 1000.0f) foamScrollOffset -= 1000.0f;

        MatrixStack matrices = context.matrixStack();

        // Set up additive blending for foam overlay
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GL_SRC_ALPHA, GL_ONE); // additive
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false); // don't write to depth buffer

        for (Map.Entry<Long, WaveGrid> entry : simulation.getGrids().entrySet()) {
            WaveGrid grid = entry.getValue();
            renderFoamForGrid(grid, matrices, camera, tickDelta);
        }

        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    // GL blend constants
    private static final int GL_SRC_ALPHA = 0x0302;
    private static final int GL_ONE = 1;

    /**
     * Renders foam particles/quads for a single water body grid.
     */
    private void renderFoamForGrid(WaveGrid grid, MatrixStack matrices, Camera camera, float tickDelta) {
        double camX = camera.getPos().x;
        double camY = camera.getPos().y;
        double camZ = camera.getPos().z;

        int gridW = grid.getWidth();
        int gridD = grid.getDepth();
        float originX = grid.getOriginX();
        float originZ = grid.getOriginZ();
        float surfaceY = grid.getSurfaceY();

        matrices.push();
        matrices.translate(-camX, -camY, -camZ);

        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL);

        boolean hasVertices = false;

        // Scan grid for foam-worthy locations
        for (int gz = 1; gz < gridD - 1; gz++) {
            for (int gx = 1; gx < gridW - 1; gx++) {
                float worldX = originX + gx;
                float worldZ = originZ + gz;

                // Distance culling
                double dx = worldX + 0.5 - camX;
                double dz = worldZ + 0.5 - camZ;
                double distSq = dx * dx + dz * dz;
                if (distSq > MAX_FOAM_RENDER_DISTANCE * MAX_FOAM_RENDER_DISTANCE) continue;

                // Compute foam intensity at this cell
                float foamIntensity = computeFoamIntensity(grid, gx, gz);
                if (foamIntensity < 0.05f) continue;

                // Distance-based fade
                float distFade = 1.0f - (float) (Math.sqrt(distSq) / MAX_FOAM_RENDER_DISTANCE);
                foamIntensity *= distFade;

                // Wave height at this position
                float waveHeight = (float) grid.getHeightAt(gx, gz);
                float y = surfaceY + waveHeight + 0.01f; // slight offset above water

                // Animated UV based on wave motion
                float scrollU = foamScrollOffset + gx * 0.1f;
                float scrollV = foamScrollOffset * 0.7f + gz * 0.1f;

                // Foam alpha
                int alpha = (int) (foamIntensity * 200 * config.getFoamIntensity());
                alpha = Math.min(255, Math.max(0, alpha));

                if (alpha < 5) continue;

                hasVertices = true;

                // Emit a foam quad slightly above the water surface
                float halfSize = 0.5f;
                float x0 = worldX, x1 = worldX + 1.0f;
                float z0 = worldZ, z1 = worldZ + 1.0f;

                // Normal pointing up (foam is always on top of water)
                int light = LightmapTextureManager.pack(15, 15);

                buffer.vertex(x0, y, z0).color(255, 255, 255, alpha)
                        .texture(scrollU, scrollV).light(light).normal(0, 1, 0);
                buffer.vertex(x0, y, z1).color(255, 255, 255, alpha)
                        .texture(scrollU, scrollV + 1).light(light).normal(0, 1, 0);
                buffer.vertex(x1, y, z1).color(255, 255, 255, alpha)
                        .texture(scrollU + 1, scrollV + 1).light(light).normal(0, 1, 0);
                buffer.vertex(x1, y, z0).color(255, 255, 255, alpha)
                        .texture(scrollU + 1, scrollV).light(light).normal(0, 1, 0);
            }
        }

        if (hasVertices) {
            BufferRenderer.drawWithGlobalProgram(buffer.end());
        }

        matrices.pop();
    }

    /**
     * Computes the foam intensity at a grid cell.
     * Combines gradient-based crest foam and shoreline foam.
     *
     * @return foam intensity in [0, 1]
     */
    private float computeFoamIntensity(WaveGrid grid, int gx, int gz) {
        double[] gradient = grid.getGradientAt(gx, gz);
        double gradientMag = Math.sqrt(gradient[0] * gradient[0] + gradient[1] * gradient[1]);
        double height = grid.getHeightAt(gx, gz);

        // 1. Crest foam: where wave gradient is steep (breaking waves)
        float crestFoam = 0.0f;
        if (gradientMag > GRADIENT_THRESHOLD) {
            crestFoam = (float) ((gradientMag - GRADIENT_THRESHOLD) * 3.0);
        }

        // 2. Height-based foam: at the peaks of tall waves
        float heightFoam = 0.0f;
        double maxAmp = config.getMaxWaveAmplitude();
        if (height > maxAmp * CREST_HEIGHT_THRESHOLD) {
            heightFoam = (float) ((height - maxAmp * CREST_HEIGHT_THRESHOLD) / (maxAmp * 0.5));
        }

        // 3. Shoreline foam: where water meets solid blocks (from waterMask)
        float shorelineFoam = 0.0f;
        boolean[] mask = grid.getWaterMask();
        int w = grid.getWidth();
        // Check if any neighbor is solid
        if (gx > 0 && !mask[gz * w + (gx - 1)]) shorelineFoam = 0.8f;
        if (gx < w - 1 && !mask[gz * w + (gx + 1)]) shorelineFoam = 0.8f;
        if (gz > 0 && !mask[(gz - 1) * w + gx]) shorelineFoam = 0.8f;
        if (gz < grid.getDepth() - 1 && !mask[(gz + 1) * w + gx]) shorelineFoam = 0.8f;

        // Animate shoreline foam with a subtle wave pattern
        if (shorelineFoam > 0) {
            shorelineFoam *= 0.5f + 0.5f * (float) Math.sin(foamScrollOffset * 3.0 + gx * 0.5 + gz * 0.7);
        }

        return Math.min(1.0f, crestFoam + heightFoam + shorelineFoam);
    }
}
