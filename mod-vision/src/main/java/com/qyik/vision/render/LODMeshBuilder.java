package com.qyik.vision.render;

import com.qyik.vision.lod.LODChunk;
import com.qyik.vision.lod.LODLevel;
import com.qyik.vision.util.ColorUtil;
import com.qyik.vision.util.MathUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Builds mesh data for LOD chunks.
 *
 * Uses height-column rendering where each data point becomes a vertical quad strip.
 * Performs greedy meshing to merge adjacent columns with the same height and biome.
 * Applies biome color blending on top faces and height-appropriate colors on side faces.
 *
 * Vertex format per vertex (24 bytes):
 *   pos:    float3 (12 bytes)
 *   color:  byte4  (4 bytes) - RGBA
 *   normal: byte3  (3 bytes) - signed normalized
 *   pad:    byte1  (1 byte)
 *   fog:    float  (4 bytes) - fog weight
 */
public class LODMeshBuilder {

    /** Vertex size in bytes. */
    public static final int VERTEX_SIZE = 24;

    /** Maximum vertices per chunk mesh (generous estimate). */
    private static final int MAX_VERTICES_PER_CHUNK = 16 * 16 * 36; // 6 faces * 6 verts per face

    /** Sea level for side face coloring. */
    private static final float SEA_LEVEL = 63.0f;

    /** Stone color for deep sides. */
    private static final int STONE_COLOR = ColorUtil.packRGB(128, 128, 128);

    /** Dirt color for mid-level sides. */
    private static final int DIRT_COLOR = ColorUtil.packRGB(134, 96, 67);

    /**
     * Build a complete mesh for an LOD chunk.
     *
     * @param chunk      The LOD chunk to mesh
     * @param cameraX    Camera X position (for fog calculation)
     * @param cameraZ    Camera Z position (for fog calculation)
     * @param maxLodDist Maximum LOD render distance (for fog normalization)
     * @return ByteBuffer with vertex data, or null if chunk is empty/unpopulated
     */
    public ByteBuffer buildMesh(LODChunk chunk, double cameraX, double cameraZ, float maxLodDist) {
        if (!chunk.isPopulated()) return null;

        int resolution = chunk.getResolution();
        int blockSize = chunk.getLevel().getBlockSize();
        int originX = chunk.getChunkX() * 16;
        int originZ = chunk.getChunkZ() * 16;

        short[] heightmap = chunk.getHeightmap();
        int[] colormap = chunk.getColormap();
        short[] waterLevel = chunk.getWaterLevel();

        // Try greedy meshing first
        ByteBuffer greedyResult = buildGreedyMesh(chunk, heightmap, colormap, waterLevel,
            resolution, blockSize, originX, originZ, cameraX, cameraZ, maxLodDist);
        if (greedyResult != null) return greedyResult;

        // Fallback: simple per-column mesh
        return buildSimpleMesh(chunk, heightmap, colormap, waterLevel,
            resolution, blockSize, originX, originZ, cameraX, cameraZ, maxLodDist);
    }

    /**
     * Build mesh using greedy meshing - merge adjacent same-height, same-biome columns.
     */
    private ByteBuffer buildGreedyMesh(LODChunk chunk,
                                        short[] heightmap, int[] colormap, short[] waterLevel,
                                        int resolution, int blockSize,
                                        int originX, int originZ,
                                        double cameraX, double cameraZ, float maxLodDist) {

        ByteBuffer buffer = ByteBuffer.allocateDirect(MAX_VERTICES_PER_CHUNK * VERTEX_SIZE);
        buffer.order(ByteOrder.nativeOrder());

        int[] biomeData = chunk.getBiomeData();
        boolean[] merged = new boolean[resolution * resolution];
        Arrays.fill(merged, false);

        // Greedy merge top faces: scan rows, merge adjacent columns with same height & biome
        for (int dz = 0; dz < resolution; dz++) {
            int dx = 0;
            while (dx < resolution) {
                int idx = dz * resolution + dx;
                if (merged[idx]) { dx++; continue; }

                short h = heightmap[idx];
                int color = colormap[idx];
                int biome = biomeData[idx];

                // Extend right as far as possible
                int endX = dx + 1;
                while (endX < resolution) {
                    int nextIdx = dz * resolution + endX;
                    if (merged[nextIdx]) break;
                    if (heightmap[nextIdx] != h) break;
                    if (biomeData[nextIdx] != biome) break;
                    if (Math.abs(colormap[nextIdx] - color) > 0x040404) break; // Allow minor color variation
                    endX++;
                }

                // Extend downward as far as the whole row matches
                int endZ = dz + 1;
                outer:
                while (endZ < resolution) {
                    for (int sx = dx; sx < endX; sx++) {
                        int checkIdx = endZ * resolution + sx;
                        if (merged[checkIdx]) break outer;
                        if (heightmap[checkIdx] != h) break outer;
                        if (biomeData[checkIdx] != biome) break outer;
                    }
                    endZ++;
                }

                // Mark all cells in this rectangle as merged
                for (int mz = dz; mz < endZ; mz++) {
                    for (int mx = dx; mx < endX; mx++) {
                        merged[mz * resolution + mx] = true;
                    }
                }

                // Emit the merged top face
                float x0 = originX + dx * blockSize;
                float z0 = originZ + dz * blockSize;
                float x1 = originX + endX * blockSize;
                float z1 = originZ + endZ * blockSize;
                float y = h;

                // Biome-blended color for top face
                int topColor = color;
                float fogWeight = calculateFogWeight(
                    (x0 + x1) * 0.5, (z0 + z1) * 0.5, cameraX, cameraZ, maxLodDist);

                // Apply AO approximation - slightly darken edges
                int aoColor = applyAO(topColor, heightmap, resolution, dx, dz, endX - 1, endZ - 1);

                emitQuad(buffer, x0, y, z0, x1, y, z1, aoColor, 0, 1, 0, fogWeight);

                dx = endX;
            }
        }

        // Emit side faces for each column individually (not merged, as heights vary)
        for (int dz = 0; dz < resolution; dz++) {
            for (int dx = 0; dx < resolution; dx++) {
                int idx = dz * resolution + dx;
                float y = heightmap[idx];
                float x = originX + dx * blockSize;
                float z = originZ + dz * blockSize;
                float w = blockSize;

                float fogWeight = calculateFogWeight(x + w * 0.5, z + w * 0.5, cameraX, cameraZ, maxLodDist);

                // North (z-)
                float nHeight = (dz > 0) ? heightmap[(dz - 1) * resolution + dx] : y - 16;
                if (nHeight < y) {
                    int sideColor = getSideColor(colormap[idx], nHeight, y);
                    emitSideQuad(buffer, x, nHeight, z, x + w, y, z, sideColor, 0, 0, -1, fogWeight);
                }

                // South (z+)
                float sHeight = (dz < resolution - 1) ? heightmap[(dz + 1) * resolution + dx] : y - 16;
                if (sHeight < y) {
                    int sideColor = getSideColor(colormap[idx], sHeight, y);
                    emitSideQuad(buffer, x, sHeight, z + w, x + w, y, z + w, sideColor, 0, 0, 1, fogWeight);
                }

                // West (x-)
                float wHeight = (dx > 0) ? heightmap[dz * resolution + (dx - 1)] : y - 16;
                if (wHeight < y) {
                    int sideColor = getSideColor(colormap[idx], wHeight, y);
                    emitSideQuad(buffer, x, wHeight, z, x, y, z + w, sideColor, -1, 0, 0, fogWeight);
                }

                // East (x+)
                float eHeight = (dx < resolution - 1) ? heightmap[dz * resolution + (dx + 1)] : y - 16;
                if (eHeight < y) {
                    int sideColor = getSideColor(colormap[idx], eHeight, y);
                    emitSideQuad(buffer, x + w, eHeight, z, x + w, y, z + w, sideColor, 1, 0, 0, fogWeight);
                }

                // Water surface
                if (waterLevel[idx] > 0) {
                    float wy = waterLevel[idx];
                    int waterColor = ColorUtil.packARGB(160, 40, 80, 200);
                    emitQuad(buffer, x, wy, z, x + w, wy, z + w, waterColor, 0, 1, 0, fogWeight);
                }
            }
        }

        buffer.flip();
        return buffer;
    }

    /**
     * Simple per-column mesh builder (fallback).
     */
    private ByteBuffer buildSimpleMesh(LODChunk chunk,
                                        short[] heightmap, int[] colormap, short[] waterLevel,
                                        int resolution, int blockSize,
                                        int originX, int originZ,
                                        double cameraX, double cameraZ, float maxLodDist) {
        // Delegate to LODChunk's built-in vertex data generation
        return chunk.getVertexData(originX, originZ);
    }

    /**
     * Get the side face color based on height.
     * Below Y60 = stone gray, Y60-Y80 = dirt, above = darkened surface color.
     */
    private int getSideColor(int surfaceColor, float bottomY, float topY) {
        float midY = (bottomY + topY) * 0.5f;

        if (midY < 40) {
            return ColorUtil.multiply(STONE_COLOR, 0.6f);
        } else if (midY < 60) {
            float t = (midY - 40) / 20.0f;
            return ColorUtil.blend(
                ColorUtil.multiply(STONE_COLOR, 0.6f),
                ColorUtil.multiply(DIRT_COLOR, 0.7f), t);
        } else if (midY < 80) {
            float t = (midY - 60) / 20.0f;
            return ColorUtil.blend(
                ColorUtil.multiply(DIRT_COLOR, 0.7f),
                ColorUtil.multiply(surfaceColor, 0.7f), t);
        } else {
            return ColorUtil.multiply(surfaceColor, 0.65f);
        }
    }

    /**
     * Apply ambient occlusion approximation based on neighbor heights.
     */
    private int applyAO(int color, short[] heightmap, int resolution, int x, int z, int endX, int endZ) {
        int centerIdx = z * resolution + x;
        float centerH = heightmap[centerIdx];

        // Check if any neighbors are taller (causes shadow)
        float aoFactor = 1.0f;
        int[][] offsets = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
        for (int[] off : offsets) {
            int nx = x + off[0];
            int nz = z + off[1];
            if (nx >= 0 && nx < resolution && nz >= 0 && nz < resolution) {
                float nh = heightmap[nz * resolution + nx];
                if (nh > centerH + 2) {
                    aoFactor -= 0.05f;
                }
            }
        }

        aoFactor = MathUtil.clamp(aoFactor, 0.7f, 1.0f);
        return ColorUtil.multiply(color, aoFactor);
    }

    /**
     * Calculate fog weight for a position (0.0 = no fog, 1.0 = fully fogged).
     */
    private float calculateFogWeight(double x, double z, double cameraX, double cameraZ, float maxDist) {
        double dx = x - cameraX;
        double dz = z - cameraZ;
        double dist = Math.sqrt(dx * dx + dz * dz);
        return MathUtil.clamp((float) (dist / maxDist), 0.0f, 1.0f);
    }

    /**
     * Emit a horizontal quad (two triangles) into the buffer.
     */
    private void emitQuad(ByteBuffer buf,
                          float x0, float y, float z0,
                          float x1, float yIgnored, float z1,
                          int color, int nx, int ny, int nz, float fog) {
        putVertex(buf, x0, y, z0, color, nx, ny, nz, fog);
        putVertex(buf, x1, y, z0, color, nx, ny, nz, fog);
        putVertex(buf, x1, y, z1, color, nx, ny, nz, fog);

        putVertex(buf, x0, y, z0, color, nx, ny, nz, fog);
        putVertex(buf, x1, y, z1, color, nx, ny, nz, fog);
        putVertex(buf, x0, y, z1, color, nx, ny, nz, fog);
    }

    /**
     * Emit a vertical side quad into the buffer.
     */
    private void emitSideQuad(ByteBuffer buf,
                              float x0, float yBottom, float z0,
                              float x1, float yTop, float z1,
                              int color, int nx, int ny, int nz, float fog) {
        putVertex(buf, x0, yBottom, z0, color, nx, ny, nz, fog);
        putVertex(buf, x1, yBottom, z1, color, nx, ny, nz, fog);
        putVertex(buf, x1, yTop, z1, color, nx, ny, nz, fog);

        putVertex(buf, x0, yBottom, z0, color, nx, ny, nz, fog);
        putVertex(buf, x1, yTop, z1, color, nx, ny, nz, fog);
        putVertex(buf, x0, yTop, z0, color, nx, ny, nz, fog);
    }

    /**
     * Write a single vertex to the buffer.
     */
    private void putVertex(ByteBuffer buf, float x, float y, float z,
                           int argb, int nx, int ny, int nz, float fog) {
        if (buf.remaining() < VERTEX_SIZE) return; // Safety check

        buf.putFloat(x);
        buf.putFloat(y);
        buf.putFloat(z);
        buf.put((byte) ColorUtil.getRed(argb));
        buf.put((byte) ColorUtil.getGreen(argb));
        buf.put((byte) ColorUtil.getBlue(argb));
        buf.put((byte) ColorUtil.getAlpha(argb));
        buf.put((byte) (nx * 127));
        buf.put((byte) (ny * 127));
        buf.put((byte) (nz * 127));
        buf.put((byte) 0); // padding
        buf.putFloat(fog);
    }
}
