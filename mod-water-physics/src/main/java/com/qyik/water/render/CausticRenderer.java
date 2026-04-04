package com.qyik.water.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.qyik.water.config.WaterConfig;
import com.qyik.water.physics.WaveGrid;
import com.qyik.water.physics.WaveSimulation;
import com.qyik.water.shader.WaterShaderManager;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.joml.Matrix4f;

import java.util.Map;

/**
 * Projects caustic light patterns on underwater terrain.
 * Uses wave normal map to calculate refraction directions, producing
 * animated light patterns (caustics) on the sea floor and submerged blocks.
 * Intensity decreases with depth from the water surface.
 */
public class CausticRenderer {

    private final WaveSimulation simulation;
    private final WaterShaderManager shaderManager;
    private final WaterConfig config;

    private static final float MAX_CAUSTIC_DEPTH = 16.0f;
    private static final float MAX_CAUSTIC_RENDER_DISTANCE = 64.0f;
    private static final int CAUSTIC_RESOLUTION = 4; // samples per block

    public CausticRenderer(WaveSimulation simulation, WaterShaderManager shaderManager, WaterConfig config) {
        this.simulation = simulation;
        this.shaderManager = shaderManager;
        this.config = config;
    }

    /**
     * Renders caustic light overlays on underwater surfaces.
     */
    public void render(WorldRenderContext context, float tickDelta) {
        if (!config.isCausticsEnabled() || config.getCausticIntensity() <= 0.0f) return;

        MinecraftClient client = MinecraftClient.getInstance();
        World world = client.world;
        if (world == null) return;

        Camera camera = context.camera();
        double camX = camera.getPos().x;
        double camY = camera.getPos().y;
        double camZ = camera.getPos().z;

        MatrixStack matrices = context.matrixStack();
        Matrix4f projMatrix = context.projectionMatrix();

        // Additive blending for light caustics
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GL_SRC_ALPHA, GL_ONE);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);

        for (Map.Entry<Long, WaveGrid> entry : simulation.getGrids().entrySet()) {
            long bodyId = entry.getKey();
            WaveGrid grid = entry.getValue();
            renderCausticsForGrid(bodyId, grid, world, matrices, projMatrix, camera, tickDelta);
        }

        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();

        shaderManager.unbindShader();
    }

    private static final int GL_SRC_ALPHA = 0x0302;
    private static final int GL_ONE = 1;

    /**
     * Renders caustic patterns for a single water body onto underwater terrain.
     */
    private void renderCausticsForGrid(long bodyId, WaveGrid grid, World world,
                                        MatrixStack matrices, Matrix4f projMatrix,
                                        Camera camera, float tickDelta) {
        double camX = camera.getPos().x;
        double camY = camera.getPos().y;
        double camZ = camera.getPos().z;

        int gridW = grid.getWidth();
        int gridD = grid.getDepth();
        int originX = grid.getOriginX();
        int originZ = grid.getOriginZ();
        int surfaceY = grid.getSurfaceY();

        matrices.push();
        matrices.translate(-camX, -camY, -camZ);

        Matrix4f modelView = new Matrix4f(matrices.peek().getPositionMatrix());
        Matrix4f mvp = new Matrix4f(projMatrix).mul(modelView);

        // Bind caustic shader
        shaderManager.bindCausticShader(mvp, bodyId);

        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL);

        boolean hasVertices = false;
        float time = shaderManager.getGlobalTime();

        // Scan underwater blocks near the camera
        int scanRadius = (int) Math.min(MAX_CAUSTIC_RENDER_DISTANCE, config.getMaxSimulationDistance() * 16);
        int startX = Math.max(originX, (int) camX - scanRadius);
        int endX = Math.min(originX + gridW, (int) camX + scanRadius);
        int startZ = Math.max(originZ, (int) camZ - scanRadius);
        int endZ = Math.min(originZ + gridD, (int) camZ + scanRadius);

        for (int bx = startX; bx < endX; bx++) {
            for (int bz = startZ; bz < endZ; bz++) {
                // Distance check
                double dx = bx + 0.5 - camX;
                double dz = bz + 0.5 - camZ;
                if (dx * dx + dz * dz > MAX_CAUSTIC_RENDER_DISTANCE * MAX_CAUSTIC_RENDER_DISTANCE) continue;

                // Find the top solid block below water surface
                int localX = bx - originX;
                int localZ = bz - originZ;
                if (localX < 0 || localX >= gridW || localZ < 0 || localZ >= gridD) continue;

                for (int by = surfaceY - 1; by >= surfaceY - (int) MAX_CAUSTIC_DEPTH; by--) {
                    BlockPos pos = new BlockPos(bx, by, bz);
                    if (world.getBlockState(pos).isOpaque()) {
                        // Found solid surface - project caustic here
                        float depth = surfaceY - by;
                        float depthFade = 1.0f - (depth / MAX_CAUSTIC_DEPTH);
                        if (depthFade <= 0) break;

                        // Compute caustic intensity from wave refraction
                        float causticValue = computeCausticIntensity(grid, localX, localZ, depth, time);
                        float intensity = causticValue * depthFade * config.getCausticIntensity();

                        if (intensity < 0.02f) break;

                        int alpha = (int) (intensity * 180);
                        alpha = Math.min(255, Math.max(0, alpha));

                        // Caustic color: bright blue-white
                        int r = (int) (180 + intensity * 75);
                        int g = (int) (200 + intensity * 55);
                        int b = 255;
                        r = Math.min(255, r);
                        g = Math.min(255, g);

                        float y = by + 1.001f; // slightly above the surface
                        int light = LightmapTextureManager.pack(15, 15);

                        hasVertices = true;

                        buffer.vertex(bx, y, bz).color(r, g, b, alpha)
                                .texture(0, 0).light(light).normal(0, 1, 0);
                        buffer.vertex(bx, y, bz + 1).color(r, g, b, alpha)
                                .texture(0, 1).light(light).normal(0, 1, 0);
                        buffer.vertex(bx + 1, y, bz + 1).color(r, g, b, alpha)
                                .texture(1, 1).light(light).normal(0, 1, 0);
                        buffer.vertex(bx + 1, y, bz).color(r, g, b, alpha)
                                .texture(1, 0).light(light).normal(0, 1, 0);

                        break; // only project on topmost solid block
                    }
                }
            }
        }

        if (hasVertices) {
            BufferRenderer.drawWithGlobalProgram(buffer.end());
        }

        matrices.pop();
    }

    /**
     * Computes caustic light intensity at a point using wave normals.
     * Caustics form where refracted light rays converge (focusing effect).
     * This is approximated by computing the Jacobian of the refraction mapping.
     *
     * @param grid   wave grid
     * @param localX local X in grid
     * @param localZ local Z in grid
     * @param depth  depth below water surface
     * @param time   animation time
     * @return caustic intensity in [0, 1+]
     */
    private float computeCausticIntensity(WaveGrid grid, int localX, int localZ, float depth, float time) {
        // Get wave surface normal at this position
        double[] gradient = grid.getGradientAt(localX, localZ);
        float dhdx = (float) gradient[0];
        float dhdz = (float) gradient[1];

        // Refraction direction (Snell's law approximation for small angles)
        // n_water = 1.333, n_air = 1.0
        // For small angles: refracted offset ~= gradient * depth / n_water
        float refrFactor = depth / 1.333f;
        float refractedX = localX + dhdx * refrFactor;
        float refractedZ = localZ + dhdz * refrFactor;

        // Caustic intensity from the Jacobian determinant of the refraction mapping
        // |J| = |d(refractedX)/dx * d(refractedZ)/dz - d(refractedX)/dz * d(refractedZ)/dx|
        // For our simple refraction model:
        // d(refractedX)/dx = 1 + d2h/dx2 * depth/n
        // d(refractedZ)/dz = 1 + d2h/dz2 * depth/n
        float epsilon = 1.0f;
        double[] gradPX = grid.getGradientAt(localX + epsilon, localZ);
        double[] gradMX = grid.getGradientAt(localX - epsilon, localZ);
        double[] gradPZ = grid.getGradientAt(localX, localZ + epsilon);
        double[] gradMZ = grid.getGradientAt(localX, localZ - epsilon);

        float d2hdx2 = (float) ((gradPX[0] - gradMX[0]) / (2.0 * epsilon));
        float d2hdz2 = (float) ((gradPZ[1] - gradMZ[1]) / (2.0 * epsilon));
        float d2hdxdz = (float) ((gradPX[1] - gradMX[1]) / (2.0 * epsilon));

        float jxx = 1.0f + d2hdx2 * refrFactor;
        float jzz = 1.0f + d2hdz2 * refrFactor;
        float jxz = d2hdxdz * refrFactor;

        float jacobian = Math.abs(jxx * jzz - jxz * jxz);

        // Caustic intensity is inverse of Jacobian (light concentrates where J < 1)
        float caustic;
        if (jacobian < 0.01f) {
            caustic = 1.0f; // cap at maximum (avoid division by near-zero)
        } else {
            caustic = 1.0f / jacobian;
        }

        // Normalize: values above 1 indicate light concentration (caustic)
        caustic = Math.max(0, caustic - 0.5f) * 2.0f;

        // Add subtle animated noise for visual richness
        float noise = 0.5f + 0.5f * (float) Math.sin(localX * 3.7f + time * 2.0f)
                * (float) Math.cos(localZ * 2.9f + time * 1.7f);
        caustic *= (0.7f + 0.3f * noise);

        return Math.min(1.5f, caustic);
    }
}
