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
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.util.Map;

/**
 * Replaces vanilla flat water rendering with a wave-displaced subdivided mesh.
 * Each water block is tessellated into a configurable NxN grid of vertices
 * whose Y positions are displaced by the wave simulation heights.
 * Recalculates normals per-vertex for correct wave lighting,
 * and computes foam/whitecap factors at wave crests.
 */
public class WaterRenderer {

    private final WaveSimulation simulation;
    private final WaterShaderManager shaderManager;
    private final WaterConfig config;

    public WaterRenderer(WaveSimulation simulation, WaterShaderManager shaderManager, WaterConfig config) {
        this.simulation = simulation;
        this.shaderManager = shaderManager;
        this.config = config;
    }

    /**
     * Renders all active water bodies with wave-displaced meshes.
     */
    public void render(WorldRenderContext context, float tickDelta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null) return;

        Camera camera = context.camera();
        double camX = camera.getPos().x;
        double camY = camera.getPos().y;
        double camZ = camera.getPos().z;

        MatrixStack matrices = context.matrixStack();
        Matrix4f projMatrix = context.projectionMatrix();

        for (Map.Entry<Long, WaveGrid> entry : simulation.getGrids().entrySet()) {
            long bodyId = entry.getKey();
            WaveGrid grid = entry.getValue();

            // Frustum cull: skip grids entirely outside the view
            if (!isGridVisible(grid, camX, camY, camZ, context)) {
                continue;
            }

            renderWaterBody(bodyId, grid, matrices, projMatrix, camera, tickDelta);
        }
    }

    /**
     * Renders a single water body as a subdivided wave mesh.
     */
    private void renderWaterBody(long bodyId, WaveGrid grid, MatrixStack matrices,
                                  Matrix4f projMatrix, Camera camera, float tickDelta) {
        int subdivision = config.getMeshSubdivision();
        int gridW = grid.getWidth();
        int gridD = grid.getDepth();
        float surfaceY = grid.getSurfaceY();
        float originX = grid.getOriginX();
        float originZ = grid.getOriginZ();

        double camX = camera.getPos().x;
        double camY = camera.getPos().y;
        double camZ = camera.getPos().z;

        // Compute model-view-projection matrix
        matrices.push();
        matrices.translate(-camX, -camY, -camZ);

        Matrix4f modelView = new Matrix4f(matrices.peek().getPositionMatrix());
        Matrix4f mvp = new Matrix4f(projMatrix).mul(modelView);

        Vector3f cameraPos = new Vector3f((float) camX, (float) camY, (float) camZ);
        Vector3f sunDir = computeSunDirection();

        // Bind water shader with all uniforms
        shaderManager.bindWaterShader(mvp, modelView, cameraPos, sunDir, bodyId);

        // Set up rendering state
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);

        // Build and render the subdivided water mesh
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_COLOR_TEXTURE_LIGHT_NORMAL);

        float invSubdiv = 1.0f / subdivision;

        // Iterate over each water block in the grid
        for (int gz = 0; gz < gridD - 1; gz++) {
            for (int gx = 0; gx < gridW - 1; gx++) {
                float worldX = originX + gx;
                float worldZ = originZ + gz;

                // Distance-based LOD: reduce subdivision for distant blocks
                double distSq = (worldX + 0.5 - camX) * (worldX + 0.5 - camX)
                        + (worldZ + 0.5 - camZ) * (worldZ + 0.5 - camZ);
                int localSubdiv = subdivision;
                if (distSq > 64 * 64) localSubdiv = Math.max(1, subdivision / 2);
                if (distSq > 128 * 128) localSubdiv = 1;

                float localInvSubdiv = 1.0f / localSubdiv;

                // Generate subdivided triangles for this block
                for (int sz = 0; sz < localSubdiv; sz++) {
                    for (int sx = 0; sx < localSubdiv; sx++) {
                        float u0 = sx * localInvSubdiv;
                        float u1 = (sx + 1) * localInvSubdiv;
                        float v0 = sz * localInvSubdiv;
                        float v1 = (sz + 1) * localInvSubdiv;

                        // Four corners of this sub-quad
                        float lx0 = gx + u0, lx1 = gx + u1;
                        float lz0 = gz + v0, lz1 = gz + v1;

                        // Sample wave heights with bilinear interpolation
                        float h00 = (float) grid.getHeightAt(lx0, lz0);
                        float h10 = (float) grid.getHeightAt(lx1, lz0);
                        float h01 = (float) grid.getHeightAt(lx0, lz1);
                        float h11 = (float) grid.getHeightAt(lx1, lz1);

                        // Compute normals from height gradient
                        Vector3f n00 = computeNormal(grid, lx0, lz0);
                        Vector3f n10 = computeNormal(grid, lx1, lz0);
                        Vector3f n01 = computeNormal(grid, lx0, lz1);
                        Vector3f n11 = computeNormal(grid, lx1, lz1);

                        // Foam factor based on wave height gradient magnitude
                        float foam00 = computeFoamFactor(grid, lx0, lz0);
                        float foam10 = computeFoamFactor(grid, lx1, lz0);
                        float foam01 = computeFoamFactor(grid, lx0, lz1);
                        float foam11 = computeFoamFactor(grid, lx1, lz1);

                        // Water color with depth-based absorption
                        // Deeper water absorbs more red/green, leaving blue
                        int waterAlpha = 180;

                        // World positions
                        float wx0 = originX + lx0, wx1 = originX + lx1;
                        float wz0 = originZ + lz0, wz1 = originZ + lz1;
                        float wy00 = surfaceY + h00, wy10 = surfaceY + h10;
                        float wy01 = surfaceY + h01, wy11 = surfaceY + h11;

                        // Triangle 1: (00, 10, 01)
                        emitVertex(buffer, wx0, wy00, wz0, u0, v0, n00, foam00, waterAlpha);
                        emitVertex(buffer, wx1, wy10, wz0, u1, v0, n10, foam10, waterAlpha);
                        emitVertex(buffer, wx0, wy01, wz1, u0, v1, n01, foam01, waterAlpha);

                        // Triangle 2: (10, 11, 01)
                        emitVertex(buffer, wx1, wy10, wz0, u1, v0, n10, foam10, waterAlpha);
                        emitVertex(buffer, wx1, wy11, wz1, u1, v1, n11, foam11, waterAlpha);
                        emitVertex(buffer, wx0, wy01, wz1, u0, v1, n01, foam01, waterAlpha);
                    }
                }
            }
        }

        // Draw the mesh
        BufferRenderer.drawWithGlobalProgram(buffer.end());

        shaderManager.unbindShader();

        RenderSystem.disableBlend();
        matrices.pop();
    }

    /**
     * Emits a single vertex into the buffer with position, color, UV, light, and normal.
     */
    private void emitVertex(BufferBuilder buffer, float x, float y, float z,
                            float u, float v, Vector3f normal, float foamFactor, int alpha) {
        // Blend water color with white based on foam
        int r = (int) (30 + foamFactor * 225);
        int g = (int) (80 + foamFactor * 175);
        int b = (int) (160 + foamFactor * 95);
        r = Math.min(255, r);
        g = Math.min(255, g);
        b = Math.min(255, b);

        int light = LightmapTextureManager.pack(15, 15); // full brightness for water surface
        buffer.vertex(x, y, z)
                .color(r, g, b, alpha)
                .texture(u, v)
                .light(light)
                .normal(normal.x, normal.y, normal.z);
    }

    /**
     * Computes the surface normal at a grid position from the wave height gradient.
     * Normal = normalize(-dh/dx, 1, -dh/dz)
     */
    private Vector3f computeNormal(WaveGrid grid, float localX, float localZ) {
        double[] gradient = grid.getGradientAt(localX, localZ);
        Vector3f normal = new Vector3f((float) -gradient[0], 1.0f, (float) -gradient[1]);
        normal.normalize();
        return normal;
    }

    /**
     * Computes the foam/whitecap factor at a position.
     * Foam appears where the wave height gradient is steep (wave crests)
     * and where wave height exceeds a threshold.
     */
    private float computeFoamFactor(WaveGrid grid, float localX, float localZ) {
        if (!config.isFoamEnabled()) return 0.0f;

        double[] gradient = grid.getGradientAt(localX, localZ);
        double gradientMag = Math.sqrt(gradient[0] * gradient[0] + gradient[1] * gradient[1]);
        double height = grid.getHeightAt(localX, localZ);

        // Foam at steep wave fronts
        float gradientFoam = (float) Math.max(0, (gradientMag - 0.3) * 2.0);

        // Foam at wave crests (positive height above threshold)
        float crestFoam = (float) Math.max(0, (height - config.getMaxWaveAmplitude() * 0.5) * 3.0);

        float foam = Math.min(1.0f, (gradientFoam + crestFoam) * config.getFoamIntensity());
        return foam;
    }

    /**
     * Computes the sun direction based on world time.
     */
    private Vector3f computeSunDirection() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return new Vector3f(0.0f, 1.0f, 0.0f);

        float timeOfDay = client.world.getSkyAngle(1.0f);
        float sunAngle = timeOfDay * (float) Math.PI * 2.0f;

        return new Vector3f(
                (float) Math.cos(sunAngle),
                (float) Math.sin(sunAngle),
                0.3f
        ).normalize();
    }

    /**
     * Basic frustum culling for a water grid.
     */
    private boolean isGridVisible(WaveGrid grid, double camX, double camY, double camZ,
                                  WorldRenderContext context) {
        double dx = (grid.getOriginX() + grid.getWidth() * 0.5) - camX;
        double dz = (grid.getOriginZ() + grid.getDepth() * 0.5) - camZ;
        double distSq = dx * dx + dz * dz;
        double maxDist = config.getMaxSimulationDistance() * 16.0 + grid.getWidth();
        return distSq < maxDist * maxDist;
    }
}
