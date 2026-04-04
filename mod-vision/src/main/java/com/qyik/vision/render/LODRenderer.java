package com.qyik.vision.render;

import com.qyik.vision.QyikVision;
import com.qyik.vision.config.VisionConfig;
import com.qyik.vision.lod.LODChunk;
import com.qyik.vision.lod.LODLevel;
import com.qyik.vision.lod.LODWorld;
import com.qyik.vision.util.ColorUtil;
import com.qyik.vision.util.MathUtil;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.lwjgl.opengl.*;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Main renderer for LOD terrain beyond the vanilla render distance.
 * Manages separate VBOs per region/LOD level, performs frustum culling,
 * applies atmospheric fog blending, and supports up to 512 chunk render distance.
 *
 * Rendering pipeline:
 *   1. Update camera + frustum from WorldRenderContext
 *   2. Collect visible LOD chunks from LODWorld
 *   3. Rebuild dirty region meshes via LODMeshBuilder
 *   4. Bind custom shader, set uniforms (fog, atmosphere, matrices)
 *   5. Draw each region VBO with distance-sorted order (back-to-front for translucency)
 *   6. Draw seam stitching geometry at vanilla/LOD boundary
 */
public class LODRenderer {

    private final VisionConfig config;
    private final LODWorld lodWorld;
    private final LODMeshBuilder meshBuilder;
    private final AtmosphericRenderer atmosphericRenderer;
    private final SeamStitcher seamStitcher;

    private LODShaderProgram shaderProgram;

    /** VBO handle per region key (packed regionX,regionZ). */
    private final ConcurrentHashMap<Long, RegionVBO> regionVBOs;

    /** VAO for LOD terrain rendering. */
    private int vaoId = 0;

    /** VBO for seam stitching geometry. */
    private int seamVboId = 0;
    private int seamVertexCount = 0;

    /** Current camera state. */
    private double cameraX, cameraY, cameraZ;
    private Matrix4f projectionMatrix = new Matrix4f();
    private Matrix4f modelViewMatrix = new Matrix4f();
    private Matrix4f mvpMatrix = new Matrix4f();
    private FrustumIntersection frustum;

    /** Vanilla render distance in chunks. */
    private int vanillaRenderDistance = 12;

    /** Whether GL resources have been allocated. */
    private boolean glInitialized = false;

    /** Frame counter for periodic mesh rebuilds. */
    private int frameCounter = 0;

    /** Maximum vertices per region VBO. */
    private static final int MAX_REGION_VERTICES = 32 * 32 * 36 * 6;

    public LODRenderer(VisionConfig config, LODWorld lodWorld) {
        this.config = config;
        this.lodWorld = lodWorld;
        this.meshBuilder = new LODMeshBuilder();
        this.atmosphericRenderer = new AtmosphericRenderer(config);
        this.seamStitcher = new SeamStitcher();
        this.regionVBOs = new ConcurrentHashMap<>();
    }

    /**
     * Set the shader program (called once after GL context is ready).
     */
    public void setShaderProgram(LODShaderProgram program) {
        this.shaderProgram = program;
    }

    /**
     * Update camera state from the world render context (called at START event).
     */
    public void updateCamera(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) return;

        Camera camera = context.camera();
        cameraX = camera.getPos().x;
        cameraY = camera.getPos().y;
        cameraZ = camera.getPos().z;

        projectionMatrix.set(context.projectionMatrix());
        modelViewMatrix.set(context.matrixStack().peek().getPositionMatrix());
        mvpMatrix.set(projectionMatrix).mul(modelViewMatrix);
        frustum = new FrustumIntersection(mvpMatrix);

        vanillaRenderDistance = client.options.getViewDistance().getValue();

        lodWorld.updateCameraPosition(cameraX, cameraY, cameraZ);

        // Update atmospheric state
        float skyAngle = client.world.getSkyAngle(context.tickCounter().getTickDelta(true));
        long worldTime = client.world.getTimeOfDay();
        int skyColor = client.world.getSkyColor(camera.getPos(), context.tickCounter().getTickDelta(true)).toVector3f().hashCode();
        // Use approximated sky color from the world
        float[] skyRGB = {
            (float) client.world.getSkyColor(camera.getPos(), context.tickCounter().getTickDelta(true)).toVector3f().x(),
            (float) client.world.getSkyColor(camera.getPos(), context.tickCounter().getTickDelta(true)).toVector3f().y(),
            (float) client.world.getSkyColor(camera.getPos(), context.tickCounter().getTickDelta(true)).toVector3f().z()
        };
        int packedSky = ColorUtil.packRGB(
            MathUtil.clamp(Math.round(skyRGB[0] * 255), 0, 255),
            MathUtil.clamp(Math.round(skyRGB[1] * 255), 0, 255),
            MathUtil.clamp(Math.round(skyRGB[2] * 255), 0, 255)
        );
        atmosphericRenderer.updateState(packedSky, worldTime, skyAngle);
    }

    /**
     * Main render call - draws all LOD terrain.
     * Invoked from WorldRenderEvents.AFTER_TRANSLUCENT.
     */
    public void render(WorldRenderContext context) {
        if (shaderProgram == null || !shaderProgram.isReady()) return;

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null) return;

        frameCounter++;

        if (!glInitialized) {
            initializeGL();
        }

        // Collect visible LOD chunks
        List<LODChunk> visibleChunks = lodWorld.getVisibleChunks(vanillaRenderDistance);
        if (visibleChunks.isEmpty()) return;

        // Group by region and rebuild dirty VBOs
        Map<Long, List<LODChunk>> chunksByRegion = groupByRegion(visibleChunks);
        rebuildDirtyRegions(chunksByRegion);

        // Begin LOD render pass
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_CULL_FACE);
        GL11.glCullFace(GL11.GL_BACK);

        // Bind shader and set uniforms
        shaderProgram.bind();
        setShaderUniforms();

        // Bind VAO
        GL30.glBindVertexArray(vaoId);

        // Draw regions sorted by distance (back-to-front for translucency)
        List<Map.Entry<Long, RegionVBO>> sortedRegions = new ArrayList<>(regionVBOs.entrySet());
        sortedRegions.sort((a, b) -> {
            double distA = regionDistSq(a.getKey());
            double distB = regionDistSq(b.getKey());
            return Double.compare(distB, distA); // Back to front
        });

        int totalVertices = 0;
        for (Map.Entry<Long, RegionVBO> entry : sortedRegions) {
            RegionVBO vbo = entry.getValue();
            if (vbo.vertexCount <= 0) continue;

            // Frustum cull entire region
            long key = entry.getKey();
            int regionX = MathUtil.unpackLongX(key);
            int regionZ = MathUtil.unpackLongZ(key);
            float minX = regionX * 32 * 16;
            float minZ = regionZ * 32 * 16;
            float maxX = minX + 32 * 16;
            float maxZ = minZ + 32 * 16;

            if (!MathUtil.frustumTestAABB(frustum, minX, -64f, minZ, maxX, 320f, maxZ)) {
                continue;
            }

            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo.vboId);
            setupVertexAttribs();
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, vbo.vertexCount);
            totalVertices += vbo.vertexCount;
        }

        // Draw seam stitching geometry
        if (config.isSeamStitching() && seamVertexCount > 0) {
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, seamVboId);
            setupVertexAttribs();
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, seamVertexCount);
        }

        // Cleanup GL state
        GL30.glBindVertexArray(0);
        shaderProgram.unbind();
        GL11.glDisable(GL11.GL_BLEND);
    }

    /**
     * Invalidate all cached VBOs (called on world change).
     */
    public void invalidateAll() {
        for (RegionVBO vbo : regionVBOs.values()) {
            if (vbo.vboId != 0) {
                GL15.glDeleteBuffers(vbo.vboId);
            }
        }
        regionVBOs.clear();
        seamVertexCount = 0;
    }

    /**
     * Clean up all GL resources.
     */
    public void cleanup() {
        invalidateAll();
        if (vaoId != 0) {
            GL30.glDeleteVertexArrays(vaoId);
            vaoId = 0;
        }
        if (seamVboId != 0) {
            GL15.glDeleteBuffers(seamVboId);
            seamVboId = 0;
        }
        glInitialized = false;
    }

    // --- Internal Methods ---

    private void initializeGL() {
        vaoId = GL30.glGenVertexArrays();
        seamVboId = GL15.glGenBuffers();
        glInitialized = true;
        QyikVision.LOGGER.debug("[QyikVision] LODRenderer GL resources allocated (VAO={}, seamVBO={})", vaoId, seamVboId);
    }

    private void setShaderUniforms() {
        shaderProgram.setModelViewProjection(mvpMatrix);
        shaderProgram.setModelView(modelViewMatrix);
        shaderProgram.setCameraPosition((float) cameraX, (float) cameraY, (float) cameraZ);

        float[] skyColor = atmosphericRenderer.getSkyColorFloat();
        shaderProgram.setSkyColor(skyColor[0], skyColor[1], skyColor[2]);

        shaderProgram.setSunDirection(
            atmosphericRenderer.getSunDirX(),
            atmosphericRenderer.getSunDirY(),
            atmosphericRenderer.getSunDirZ()
        );

        float[] sunColor = atmosphericRenderer.getSunColorFloat();
        shaderProgram.setSunColor(sunColor[0], sunColor[1], sunColor[2]);

        float vanDistBlocks = vanillaRenderDistance * 16.0f;
        shaderProgram.applyConfig(config, vanDistBlocks);

        // Normalize time-of-day to [0,1]
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world != null) {
            float timeNorm = (client.world.getTimeOfDay() % 24000) / 24000.0f;
            shaderProgram.setTimeOfDay(timeNorm);
        }
    }

    private void setupVertexAttribs() {
        int stride = LODMeshBuilder.VERTEX_SIZE; // 24 bytes

        // Position: 3 floats at offset 0
        GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, stride, 0);
        GL20.glEnableVertexAttribArray(0);

        // Color: 4 unsigned bytes at offset 12, normalized
        GL20.glVertexAttribPointer(1, 4, GL11.GL_UNSIGNED_BYTE, true, stride, 12);
        GL20.glEnableVertexAttribArray(1);

        // Normal: 3 signed bytes at offset 16, normalized
        GL20.glVertexAttribPointer(2, 3, GL11.GL_BYTE, true, stride, 16);
        GL20.glEnableVertexAttribArray(2);

        // Fog weight: 1 float at offset 20
        GL20.glVertexAttribPointer(3, 1, GL11.GL_FLOAT, false, stride, 20);
        GL20.glEnableVertexAttribArray(3);
    }

    private Map<Long, List<LODChunk>> groupByRegion(List<LODChunk> chunks) {
        Map<Long, List<LODChunk>> grouped = new HashMap<>();
        for (LODChunk chunk : chunks) {
            int regionX = MathUtil.chunkToRegion(chunk.getChunkX());
            int regionZ = MathUtil.chunkToRegion(chunk.getChunkZ());
            long key = MathUtil.packLong(regionX, regionZ);
            grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(chunk);
        }
        return grouped;
    }

    private void rebuildDirtyRegions(Map<Long, List<LODChunk>> chunksByRegion) {
        float maxLodDist = config.getLodRenderDistanceBlocks();

        for (Map.Entry<Long, List<LODChunk>> entry : chunksByRegion.entrySet()) {
            long key = entry.getKey();
            List<LODChunk> chunks = entry.getValue();

            // Check if any chunk in this region is dirty
            boolean needsRebuild = !regionVBOs.containsKey(key);
            if (!needsRebuild) {
                for (LODChunk chunk : chunks) {
                    if (chunk.isDirty()) {
                        needsRebuild = true;
                        break;
                    }
                }
            }

            // Only rebuild periodically to avoid frame hitches
            if (!needsRebuild && frameCounter % 60 != 0) continue;
            if (!needsRebuild) continue;

            // Build combined mesh for all chunks in this region
            ByteBuffer combinedBuffer = ByteBuffer.allocateDirect(
                chunks.size() * 16 * 16 * 36 * LODMeshBuilder.VERTEX_SIZE);
            combinedBuffer.order(java.nio.ByteOrder.nativeOrder());

            for (LODChunk chunk : chunks) {
                ByteBuffer chunkMesh = meshBuilder.buildMesh(chunk, cameraX, cameraZ, maxLodDist);
                if (chunkMesh != null && chunkMesh.remaining() > 0) {
                    if (combinedBuffer.remaining() >= chunkMesh.remaining()) {
                        combinedBuffer.put(chunkMesh);
                    }
                }
            }

            combinedBuffer.flip();
            int vertexCount = combinedBuffer.remaining() / LODMeshBuilder.VERTEX_SIZE;

            if (vertexCount > 0) {
                RegionVBO vbo = regionVBOs.computeIfAbsent(key, k -> {
                    RegionVBO newVbo = new RegionVBO();
                    newVbo.vboId = GL15.glGenBuffers();
                    return newVbo;
                });

                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo.vboId);
                GL15.glBufferData(GL15.GL_ARRAY_BUFFER, combinedBuffer, GL15.GL_DYNAMIC_DRAW);
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
                vbo.vertexCount = vertexCount;
            }

            MemoryUtil.memFree(combinedBuffer);
        }

        // Remove VBOs for regions no longer visible
        Set<Long> visibleKeys = chunksByRegion.keySet();
        Iterator<Map.Entry<Long, RegionVBO>> it = regionVBOs.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, RegionVBO> entry = it.next();
            if (!visibleKeys.contains(entry.getKey())) {
                GL15.glDeleteBuffers(entry.getValue().vboId);
                it.remove();
            }
        }

        // Rebuild seam stitching geometry
        if (config.isSeamStitching()) {
            rebuildSeamGeometry();
        }
    }

    private void rebuildSeamGeometry() {
        int camChunkX = MathUtil.blockToChunk((int) cameraX);
        int camChunkZ = MathUtil.blockToChunk((int) cameraZ);

        ByteBuffer seamBuffer = seamStitcher.generateTransitionMesh(
            lodWorld, vanillaRenderDistance, camChunkX, camChunkZ);

        if (seamBuffer != null && seamBuffer.remaining() > 0) {
            seamVertexCount = seamBuffer.remaining() / LODMeshBuilder.VERTEX_SIZE;
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, seamVboId);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, seamBuffer, GL15.GL_DYNAMIC_DRAW);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        } else {
            seamVertexCount = 0;
        }
    }

    private double regionDistSq(long regionKey) {
        int regionX = MathUtil.unpackLongX(regionKey);
        int regionZ = MathUtil.unpackLongZ(regionKey);
        double centerX = (regionX * 32 + 16) * 16.0;
        double centerZ = (regionZ * 32 + 16) * 16.0;
        return MathUtil.horizontalDistanceSquared(cameraX, cameraZ, centerX, centerZ);
    }

    /**
     * Internal class tracking a per-region VBO and its vertex count.
     */
    private static class RegionVBO {
        int vboId;
        int vertexCount;
    }
}
