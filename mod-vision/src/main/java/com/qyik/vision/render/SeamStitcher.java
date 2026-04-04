package com.qyik.vision.render;

import com.qyik.vision.lod.LODChunk;
import com.qyik.vision.lod.LODLevel;
import com.qyik.vision.lod.LODWorld;
import com.qyik.vision.util.ColorUtil;
import com.qyik.vision.util.MathUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * Handles geometry transitions between vanilla chunks and LOD chunks,
 * and between different LOD levels.
 *
 * Generates transition geometry that:
 * - Stitches vanilla chunk edges to LOD chunk edges so no gaps appear
 * - Interpolates heights at LOD level boundaries
 * - Blends vertex colors across LOD transitions
 */
public class SeamStitcher {

    /** Width of the transition blend zone in blocks. */
    private static final float TRANSITION_BLEND_WIDTH = 32.0f;

    /** Vertex size matching LODMeshBuilder. */
    private static final int VERTEX_SIZE = 24;

    /**
     * Generate transition geometry for the boundary between vanilla and LOD rendering.
     *
     * @param lodWorld          The LOD world
     * @param vanillaRenderDist Vanilla render distance in chunks
     * @param cameraChunkX      Camera chunk X
     * @param cameraChunkZ      Camera chunk Z
     * @return ByteBuffer containing transition mesh vertices, or null
     */
    public ByteBuffer generateTransitionMesh(LODWorld lodWorld,
                                              int vanillaRenderDist,
                                              int cameraChunkX, int cameraChunkZ) {
        List<TransitionEdge> edges = findTransitionEdges(lodWorld, vanillaRenderDist,
            cameraChunkX, cameraChunkZ);

        if (edges.isEmpty()) return null;

        // Estimate buffer size: each edge produces ~12 vertices
        ByteBuffer buffer = ByteBuffer.allocateDirect(edges.size() * 12 * VERTEX_SIZE);
        buffer.order(ByteOrder.nativeOrder());

        for (TransitionEdge edge : edges) {
            emitTransitionGeometry(buffer, edge);
        }

        buffer.flip();
        return buffer.remaining() > 0 ? buffer : null;
    }

    /**
     * Generate transition geometry between two adjacent LOD chunks at different levels.
     *
     * @param fineChunk   The finer (higher detail) chunk
     * @param coarseChunk The coarser (lower detail) chunk
     * @param edge        Edge direction (0=north, 1=east, 2=south, 3=west)
     * @return ByteBuffer with transition vertices
     */
    public ByteBuffer generateLODTransition(LODChunk fineChunk, LODChunk coarseChunk, int edge) {
        if (fineChunk == null || coarseChunk == null) return null;
        if (!fineChunk.isPopulated() || !coarseChunk.isPopulated()) return null;

        int fineRes = fineChunk.getResolution();
        int coarseRes = coarseChunk.getResolution();
        int fineBlockSize = fineChunk.getLevel().getBlockSize();
        int coarseBlockSize = coarseChunk.getLevel().getBlockSize();

        int fineOriginX = fineChunk.getChunkX() * 16;
        int fineOriginZ = fineChunk.getChunkZ() * 16;
        int coarseOriginX = coarseChunk.getChunkX() * 16;
        int coarseOriginZ = coarseChunk.getChunkZ() * 16;

        // Maximum vertices for a single edge transition
        int maxVerts = Math.max(fineRes, coarseRes) * 12;
        ByteBuffer buffer = ByteBuffer.allocateDirect(maxVerts * VERTEX_SIZE);
        buffer.order(ByteOrder.nativeOrder());

        short[] fineHm = fineChunk.getHeightmap();
        short[] coarseHm = coarseChunk.getHeightmap();
        int[] fineColors = fineChunk.getColormap();
        int[] coarseColors = coarseChunk.getColormap();

        switch (edge) {
            case 0: // North: fine's z=0 row meets coarse's z=max row
                stitchHorizontalEdge(buffer,
                    fineHm, fineColors, fineRes, fineBlockSize, fineOriginX, fineOriginZ, 0,
                    coarseHm, coarseColors, coarseRes, coarseBlockSize, coarseOriginX, coarseOriginZ, coarseRes - 1);
                break;
            case 2: // South: fine's z=max row meets coarse's z=0 row
                stitchHorizontalEdge(buffer,
                    fineHm, fineColors, fineRes, fineBlockSize, fineOriginX, fineOriginZ, fineRes - 1,
                    coarseHm, coarseColors, coarseRes, coarseBlockSize, coarseOriginX, coarseOriginZ, 0);
                break;
            case 3: // West: fine's x=0 col meets coarse's x=max col
                stitchVerticalEdge(buffer,
                    fineHm, fineColors, fineRes, fineBlockSize, fineOriginX, fineOriginZ, 0,
                    coarseHm, coarseColors, coarseRes, coarseBlockSize, coarseOriginX, coarseOriginZ, coarseRes - 1);
                break;
            case 1: // East: fine's x=max col meets coarse's x=0 col
                stitchVerticalEdge(buffer,
                    fineHm, fineColors, fineRes, fineBlockSize, fineOriginX, fineOriginZ, fineRes - 1,
                    coarseHm, coarseColors, coarseRes, coarseBlockSize, coarseOriginX, coarseOriginZ, 0);
                break;
        }

        buffer.flip();
        return buffer.remaining() > 0 ? buffer : null;
    }

    /**
     * Blend vertex colors across LOD transition boundaries.
     *
     * @param color      Original color
     * @param distance   Distance from camera
     * @param innerDist  Inner LOD boundary distance
     * @param outerDist  Outer LOD boundary distance
     * @param innerColor Color at inner boundary
     * @return Blended color
     */
    public static int blendTransitionColor(int color, float distance,
                                           float innerDist, float outerDist, int innerColor) {
        float blendRange = TRANSITION_BLEND_WIDTH;
        float t = MathUtil.smoothstep(innerDist - blendRange, innerDist + blendRange, distance);
        return ColorUtil.blend(innerColor, color, t);
    }

    // --- Internal ---

    private List<TransitionEdge> findTransitionEdges(LODWorld lodWorld,
                                                      int vanillaRenderDist,
                                                      int camCX, int camCZ) {
        List<TransitionEdge> edges = new ArrayList<>();

        // Scan the ring of chunks at the vanilla render distance boundary
        for (int dx = -vanillaRenderDist; dx <= vanillaRenderDist; dx++) {
            for (int dz = -vanillaRenderDist; dz <= vanillaRenderDist; dz++) {
                int distSq = dx * dx + dz * dz;
                int vanDistSq = vanillaRenderDist * vanillaRenderDist;

                // Only interested in the boundary ring
                if (distSq < (vanillaRenderDist - 1) * (vanillaRenderDist - 1) || distSq > vanDistSq) {
                    continue;
                }

                int cx = camCX + dx;
                int cz = camCZ + dz;

                // Check each neighbor - if it's outside vanilla range, we need a seam
                int[][] neighbors = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
                for (int i = 0; i < 4; i++) {
                    int ncx = cx + neighbors[i][0];
                    int ncz = cz + neighbors[i][1];
                    int ndx = ncx - camCX;
                    int ndz = ncz - camCZ;
                    int neighborDistSq = ndx * ndx + ndz * ndz;

                    if (neighborDistSq > vanDistSq) {
                        LODChunk lodChunk = lodWorld.getChunk(ncx, ncz);
                        if (lodChunk != null && lodChunk.isPopulated()) {
                            edges.add(new TransitionEdge(cx, cz, ncx, ncz, i, lodChunk));
                        }
                    }
                }
            }
        }

        return edges;
    }

    private void emitTransitionGeometry(ByteBuffer buffer, TransitionEdge edge) {
        LODChunk lodChunk = edge.lodChunk;
        int blockSize = lodChunk.getLevel().getBlockSize();
        int resolution = lodChunk.getResolution();
        int originX = lodChunk.getChunkX() * 16;
        int originZ = lodChunk.getChunkZ() * 16;

        // Generate a thin strip of geometry at the boundary
        // that interpolates between vanilla edge and LOD data
        short[] heights = lodChunk.getHeightmap();
        int[] colors = lodChunk.getColormap();

        for (int i = 0; i < resolution; i++) {
            int idx;
            float x0, z0, x1, z1;

            switch (edge.direction) {
                case 0: // North edge
                    idx = i;
                    x0 = originX + i * blockSize;
                    z0 = originZ;
                    x1 = x0 + blockSize;
                    z1 = z0;
                    break;
                case 1: // East edge
                    idx = i * resolution + (resolution - 1);
                    x0 = originX + 16;
                    z0 = originZ + i * blockSize;
                    x1 = x0;
                    z1 = z0 + blockSize;
                    break;
                case 2: // South edge
                    idx = (resolution - 1) * resolution + i;
                    x0 = originX + i * blockSize;
                    z0 = originZ + 16;
                    x1 = x0 + blockSize;
                    z1 = z0;
                    break;
                case 3: // West edge
                default:
                    idx = i * resolution;
                    x0 = originX;
                    z0 = originZ + i * blockSize;
                    x1 = x0;
                    z1 = z0 + blockSize;
                    break;
            }

            if (idx >= 0 && idx < heights.length) {
                float y = heights[idx];
                int color = ColorUtil.multiply(colors[idx], 0.9f); // Slight darkening for transition

                // Emit a small connecting quad
                putVertex(buffer, x0, y, z0, color, 0, 1, 0, 0.5f);
                putVertex(buffer, x1, y, z1, color, 0, 1, 0, 0.5f);
            }
        }
    }

    private void stitchHorizontalEdge(ByteBuffer buffer,
                                       short[] fineHm, int[] fineColors, int fineRes, int fineBlockSize,
                                       int fineOriginX, int fineOriginZ, int fineRow,
                                       short[] coarseHm, int[] coarseColors, int coarseRes, int coarseBlockSize,
                                       int coarseOriginX, int coarseOriginZ, int coarseRow) {

        // For each fine data point along the row, interpolate with the coarse data
        for (int fx = 0; fx < fineRes; fx++) {
            int fineIdx = fineRow * fineRes + fx;
            float fineH = fineHm[fineIdx];
            int fineColor = fineColors[fineIdx];

            // Find corresponding coarse data point
            float coarseX = (float) fx * fineBlockSize / coarseBlockSize;
            int cx0 = MathUtil.clamp((int) coarseX, 0, coarseRes - 1);
            int cx1 = Math.min(cx0 + 1, coarseRes - 1);
            float ct = coarseX - cx0;

            int coarseIdx0 = coarseRow * coarseRes + cx0;
            int coarseIdx1 = coarseRow * coarseRes + cx1;
            float coarseH = MathUtil.lerp(coarseHm[coarseIdx0], coarseHm[coarseIdx1], ct);
            int coarseColor = ColorUtil.blend(coarseColors[coarseIdx0], coarseColors[coarseIdx1], ct);

            // Interpolate between fine and coarse
            float blendedH = MathUtil.lerp(fineH, coarseH, 0.5f);
            int blendedColor = ColorUtil.blend(fineColor, coarseColor, 0.5f);

            float worldX = fineOriginX + fx * fineBlockSize;
            float worldZ = fineOriginZ + fineRow * fineBlockSize;

            // Emit a small transition quad
            putVertex(buffer, worldX, fineH, worldZ, fineColor, 0, 1, 0, 0.3f);
            putVertex(buffer, worldX + fineBlockSize, fineH, worldZ, fineColor, 0, 1, 0, 0.3f);
            putVertex(buffer, worldX + fineBlockSize, blendedH, worldZ, blendedColor, 0, 1, 0, 0.5f);

            putVertex(buffer, worldX, fineH, worldZ, fineColor, 0, 1, 0, 0.3f);
            putVertex(buffer, worldX + fineBlockSize, blendedH, worldZ, blendedColor, 0, 1, 0, 0.5f);
            putVertex(buffer, worldX, blendedH, worldZ, blendedColor, 0, 1, 0, 0.5f);
        }
    }

    private void stitchVerticalEdge(ByteBuffer buffer,
                                     short[] fineHm, int[] fineColors, int fineRes, int fineBlockSize,
                                     int fineOriginX, int fineOriginZ, int fineCol,
                                     short[] coarseHm, int[] coarseColors, int coarseRes, int coarseBlockSize,
                                     int coarseOriginX, int coarseOriginZ, int coarseCol) {

        for (int fz = 0; fz < fineRes; fz++) {
            int fineIdx = fz * fineRes + fineCol;
            float fineH = fineHm[fineIdx];
            int fineColor = fineColors[fineIdx];

            float coarseZ = (float) fz * fineBlockSize / coarseBlockSize;
            int cz0 = MathUtil.clamp((int) coarseZ, 0, coarseRes - 1);
            int cz1 = Math.min(cz0 + 1, coarseRes - 1);
            float ct = coarseZ - cz0;

            int coarseIdx0 = cz0 * coarseRes + coarseCol;
            int coarseIdx1 = cz1 * coarseRes + coarseCol;
            float coarseH = MathUtil.lerp(coarseHm[coarseIdx0], coarseHm[coarseIdx1], ct);
            int coarseColor = ColorUtil.blend(coarseColors[coarseIdx0], coarseColors[coarseIdx1], ct);

            float blendedH = MathUtil.lerp(fineH, coarseH, 0.5f);
            int blendedColor = ColorUtil.blend(fineColor, coarseColor, 0.5f);

            float worldX = fineOriginX + fineCol * fineBlockSize;
            float worldZ = fineOriginZ + fz * fineBlockSize;

            putVertex(buffer, worldX, fineH, worldZ, fineColor, 0, 1, 0, 0.3f);
            putVertex(buffer, worldX, fineH, worldZ + fineBlockSize, fineColor, 0, 1, 0, 0.3f);
            putVertex(buffer, worldX, blendedH, worldZ + fineBlockSize, blendedColor, 0, 1, 0, 0.5f);

            putVertex(buffer, worldX, fineH, worldZ, fineColor, 0, 1, 0, 0.3f);
            putVertex(buffer, worldX, blendedH, worldZ + fineBlockSize, blendedColor, 0, 1, 0, 0.5f);
            putVertex(buffer, worldX, blendedH, worldZ, blendedColor, 0, 1, 0, 0.5f);
        }
    }

    private void putVertex(ByteBuffer buf, float x, float y, float z,
                           int argb, int nx, int ny, int nz, float fog) {
        if (buf.remaining() < VERTEX_SIZE) return;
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
        buf.put((byte) 0);
        buf.putFloat(fog);
    }

    private record TransitionEdge(int vanillaChunkX, int vanillaChunkZ,
                                   int lodChunkX, int lodChunkZ,
                                   int direction, LODChunk lodChunk) {}
}
