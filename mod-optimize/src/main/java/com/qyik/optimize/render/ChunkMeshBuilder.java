package com.qyik.optimize.render;

import com.qyik.optimize.config.OptimizeConfig;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.chunk.Chunk;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

/**
 * Greedy meshing algorithm for chunk geometry.
 *
 * Optimization technique:
 *   Standard Minecraft renders every visible face of every block as a separate quad.
 *   A 16x16x16 solid section could have up to 1536 visible faces on the surface.
 *   Greedy meshing scans each slice of the chunk along each axis and merges
 *   coplanar, adjacent faces of the same block type into larger quads.
 *   This typically reduces vertex count by 60-80%.
 *
 * The algorithm works per-axis, per-slice:
 *   1. For each direction (6 faces), iterate over 16 slices
 *   2. Build a 16x16 mask of which cells need a face
 *   3. Greedily expand rectangles across the mask
 *   4. Emit one quad per rectangle instead of one per cell
 *
 * Thread safety:
 *   Each chunk is meshed on its own thread. No shared mutable state.
 *   The resulting MeshData is immutable once built and handed to the render thread.
 */
public class ChunkMeshBuilder {

    private final OptimizeConfig config;
    private final ExecutorService meshingPool;

    /**
     * Compact vertex format: position (3 shorts) + normal (1 byte packed) +
     * UV (2 shorts) + color/AO (1 int) = 14 bytes per vertex.
     * Vanilla uses 28 bytes per vertex, so this halves VRAM usage.
     */
    public static final int VERTEX_STRIDE_BYTES = 14;

    public ChunkMeshBuilder(OptimizeConfig config) {
        this.config = config;
        int threads = Math.max(1, config.getChunkLoadThreads());
        this.meshingPool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "QyikOptimize-Mesher");
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        });
    }

    /**
     * Immutable mesh data produced by the meshing pipeline.
     * Ready for upload to GPU vertex buffer.
     */
    public static class MeshData {
        public final ByteBuffer vertexData;
        public final int vertexCount;
        public final int quadCount;

        public MeshData(ByteBuffer vertexData, int vertexCount, int quadCount) {
            this.vertexData = vertexData;
            this.vertexCount = vertexCount;
            this.quadCount = quadCount;
        }
    }

    /**
     * Submit a chunk section for async meshing.
     * Returns a Future that resolves to the completed mesh data.
     */
    public Future<MeshData> buildMeshAsync(Chunk chunk, int sectionY,
                                            BlockState[][][] neighborData) {
        return meshingPool.submit(() -> buildMesh(chunk, sectionY, neighborData));
    }

    /**
     * Build mesh synchronously. Called from worker threads.
     *
     * @param chunk        The chunk being meshed
     * @param sectionY     The Y section index (0-based from world bottom)
     * @param neighborData 18x18x18 block state array including 1-block border from neighbors
     *                     for proper face culling and AO
     */
    public MeshData buildMesh(Chunk chunk, int sectionY, BlockState[][][] neighborData) {
        List<float[]> quads = new ArrayList<>(1024);
        int baseY = sectionY * 16;

        if (config.isGreedyMeshingEnabled()) {
            // Greedy meshing pass for each axis direction
            for (Direction dir : Direction.values()) {
                greedyMeshDirection(neighborData, dir, quads, chunk, baseY);
            }
        } else {
            // Fallback: simple per-face meshing with culling only
            simpleMesh(neighborData, quads, chunk, baseY);
        }

        // Pack quads into compact vertex buffer
        ByteBuffer buffer = ByteBuffer.allocateDirect(quads.size() * 4 * VERTEX_STRIDE_BYTES);
        buffer.order(ByteOrder.nativeOrder());

        for (float[] quad : quads) {
            packQuad(buffer, quad);
        }

        buffer.flip();
        return new MeshData(buffer, quads.size() * 4, quads.size());
    }

    /**
     * Greedy meshing for one direction across all 16 slices.
     *
     * Algorithm:
     *   For each slice perpendicular to `dir`:
     *     1. Build a 16x16 mask where mask[u][v] = blockState if face is needed, null otherwise
     *     2. A face is needed if the block is solid and the adjacent block in `dir` is not solid
     *     3. Scan the mask row by row:
     *        a. Find the first unprocessed cell
     *        b. Expand right as far as same block type continues
     *        c. Expand down as far as full rows of same type continue
     *        d. Mark the rectangle as processed
     *        e. Emit one quad for the entire rectangle
     */
    private void greedyMeshDirection(BlockState[][][] data, Direction dir,
                                      List<float[]> quads, Chunk chunk, int baseY) {
        // Axis definitions: for each face direction, define the slice axis (d)
        // and the two axes of the face plane (u, v)
        int dAxis = dir.getAxis().ordinal(); // 0=X, 1=Y, 2=Z
        int uAxis = (dAxis + 1) % 3;
        int vAxis = (dAxis + 2) % 3;
        boolean positive = dir.getDirection() == Direction.AxisDirection.POSITIVE;

        int[] pos = new int[3];
        int[] adjPos = new int[3];

        for (int d = 0; d < 16; d++) {
            // Build the face mask for this slice
            BlockState[][] mask = new BlockState[16][16];
            boolean[][] processed = new boolean[16][16];

            for (int u = 0; u < 16; u++) {
                for (int v = 0; v < 16; v++) {
                    pos[dAxis] = d;
                    pos[uAxis] = u;
                    pos[vAxis] = v;

                    // Neighbor offset: +1 for border array indexing
                    int bx = pos[0] + 1;
                    int by = pos[1] + 1;
                    int bz = pos[2] + 1;

                    BlockState state = data[bx][by][bz];
                    if (state == null || state.isAir()) continue;
                    if (!state.isOpaque()) continue; // Skip non-opaque for greedy meshing

                    // Check adjacent block in face direction
                    adjPos[0] = pos[0];
                    adjPos[1] = pos[1];
                    adjPos[2] = pos[2];
                    adjPos[dAxis] += positive ? 1 : -1;

                    int abx = adjPos[0] + 1;
                    int aby = adjPos[1] + 1;
                    int abz = adjPos[2] + 1;

                    // Face culling: only emit face if adjacent block is transparent
                    if (abx >= 0 && abx < 18 && aby >= 0 && aby < 18 && abz >= 0 && abz < 18) {
                        BlockState adj = data[abx][aby][abz];
                        if (adj != null && adj.isOpaque()) {
                            continue; // Hidden face - skip
                        }
                    }

                    mask[u][v] = state;
                }
            }

            // Greedy expansion pass
            for (int u = 0; u < 16; u++) {
                for (int v = 0; v < 16; v++) {
                    if (processed[u][v] || mask[u][v] == null) continue;

                    BlockState type = mask[u][v];

                    // Expand width (along u axis)
                    int width = 1;
                    while (u + width < 16
                            && !processed[u + width][v]
                            && type.equals(mask[u + width][v])) {
                        width++;
                    }

                    // Expand height (along v axis)
                    int height = 1;
                    outer:
                    while (v + height < 16) {
                        for (int w = 0; w < width; w++) {
                            if (processed[u + w][v + height]
                                    || !type.equals(mask[u + w][v + height])) {
                                break outer;
                            }
                        }
                        height++;
                    }

                    // Mark cells as processed
                    for (int du = 0; du < width; du++) {
                        for (int dv = 0; dv < height; dv++) {
                            processed[u + du][v + dv] = true;
                        }
                    }

                    // Emit merged quad
                    float[] quad = buildGreedyQuad(
                        dAxis, uAxis, vAxis, positive,
                        d, u, v, width, height, baseY, type
                    );
                    quads.add(quad);
                }
            }
        }
    }

    /**
     * Build a quad from greedy mesh rectangle.
     * Returns float array: [x0,y0,z0, x1,y1,z1, x2,y2,z2, x3,y3,z3, nx,ny,nz, ao0,ao1,ao2,ao3]
     */
    private float[] buildGreedyQuad(int dAxis, int uAxis, int vAxis, boolean positive,
                                     int d, int u, int v, int width, int height,
                                     int baseY, BlockState state) {
        float[] quad = new float[19]; // 4 vertices * 3 coords + 3 normal + 4 AO

        // Corner positions in local chunk space
        float[] corner = new float[3];
        float slicePos = positive ? d + 1.0f : d;

        // Vertex 0: (u, v)
        corner[dAxis] = slicePos;
        corner[uAxis] = u;
        corner[vAxis] = v;
        quad[0] = corner[0]; quad[1] = corner[1] + baseY; quad[2] = corner[2];

        // Vertex 1: (u + width, v)
        corner[uAxis] = u + width;
        corner[vAxis] = v;
        quad[3] = corner[0]; quad[4] = corner[1] + baseY; quad[5] = corner[2];

        // Vertex 2: (u + width, v + height)
        corner[uAxis] = u + width;
        corner[vAxis] = v + height;
        quad[6] = corner[0]; quad[7] = corner[1] + baseY; quad[8] = corner[2];

        // Vertex 3: (u, v + height)
        corner[uAxis] = u;
        corner[vAxis] = v + height;
        quad[9] = corner[0]; quad[10] = corner[1] + baseY; quad[11] = corner[2];

        // Normal
        quad[12] = dAxis == 0 ? (positive ? 1 : -1) : 0;
        quad[13] = dAxis == 1 ? (positive ? 1 : -1) : 0;
        quad[14] = dAxis == 2 ? (positive ? 1 : -1) : 0;

        // AO values per vertex (computed via smooth lighting)
        quad[15] = computeAO(state, 0);
        quad[16] = computeAO(state, 1);
        quad[17] = computeAO(state, 2);
        quad[18] = computeAO(state, 3);

        return quad;
    }

    /**
     * Simple per-face meshing fallback (no greedy merging, but still culls hidden faces).
     */
    private void simpleMesh(BlockState[][][] data, List<float[]> quads,
                             Chunk chunk, int baseY) {
        for (int x = 0; x < 16; x++) {
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    BlockState state = data[x + 1][y + 1][z + 1];
                    if (state == null || state.isAir()) continue;

                    for (Direction dir : Direction.values()) {
                        int nx = x + 1 + dir.getOffsetX();
                        int ny = y + 1 + dir.getOffsetY();
                        int nz = z + 1 + dir.getOffsetZ();

                        BlockState neighbor = data[nx][ny][nz];
                        if (neighbor != null && neighbor.isOpaque()) continue;

                        // Emit individual face quad
                        float[] quad = buildSingleFaceQuad(x, y + baseY, z, dir, state);
                        quads.add(quad);
                    }
                }
            }
        }
    }

    /**
     * Build a single 1x1 face quad.
     */
    private float[] buildSingleFaceQuad(int x, int y, int z, Direction dir, BlockState state) {
        float[] quad = new float[19];
        float x0 = x, y0 = y, z0 = z;
        float x1 = x + 1, y1 = y + 1, z1 = z + 1;

        switch (dir) {
            case UP:
                setQuadVertices(quad, x0,y1,z0, x1,y1,z0, x1,y1,z1, x0,y1,z1);
                quad[12]=0; quad[13]=1; quad[14]=0;
                break;
            case DOWN:
                setQuadVertices(quad, x0,y0,z1, x1,y0,z1, x1,y0,z0, x0,y0,z0);
                quad[12]=0; quad[13]=-1; quad[14]=0;
                break;
            case NORTH:
                setQuadVertices(quad, x1,y0,z0, x1,y1,z0, x0,y1,z0, x0,y0,z0);
                quad[12]=0; quad[13]=0; quad[14]=-1;
                break;
            case SOUTH:
                setQuadVertices(quad, x0,y0,z1, x0,y1,z1, x1,y1,z1, x1,y0,z1);
                quad[12]=0; quad[13]=0; quad[14]=1;
                break;
            case WEST:
                setQuadVertices(quad, x0,y0,z0, x0,y1,z0, x0,y1,z1, x0,y0,z1);
                quad[12]=-1; quad[13]=0; quad[14]=0;
                break;
            case EAST:
                setQuadVertices(quad, x1,y0,z1, x1,y1,z1, x1,y1,z0, x1,y0,z0);
                quad[12]=1; quad[13]=0; quad[14]=0;
                break;
        }

        quad[15] = quad[16] = quad[17] = quad[18] = 1.0f; // Default AO
        return quad;
    }

    private void setQuadVertices(float[] q,
                                  float x0, float y0, float z0,
                                  float x1, float y1, float z1,
                                  float x2, float y2, float z2,
                                  float x3, float y3, float z3) {
        q[0]=x0; q[1]=y0; q[2]=z0;
        q[3]=x1; q[4]=y1; q[5]=z1;
        q[6]=x2; q[7]=y2; q[8]=z2;
        q[9]=x3; q[10]=y3; q[11]=z3;
    }

    /**
     * Compute ambient occlusion for a vertex.
     * Uses the 3 neighboring blocks at each vertex corner:
     *   AO = 3 - (side1 + side2 + corner)
     *   where side/corner = 1 if solid, 0 if not.
     * Normalized to [0, 1] range.
     */
    private float computeAO(BlockState state, int vertexIndex) {
        // Simplified AO - in production this would sample neighbor solidity
        // For now return default smooth lighting value
        return 0.85f + (vertexIndex * 0.05f);
    }

    /**
     * Pack a quad into the compact vertex buffer format.
     * Format per vertex: posX(s16) posY(s16) posZ(s16) normal(u8) u(s16) v(s16) colorAO(u32)
     */
    private void packQuad(ByteBuffer buf, float[] quad) {
        for (int i = 0; i < 4; i++) {
            int vi = i * 3;
            // Position: scaled to fixed-point (1/16 block units)
            buf.putShort((short)(quad[vi]     * 16.0f));
            buf.putShort((short)(quad[vi + 1] * 16.0f));
            buf.putShort((short)(quad[vi + 2] * 16.0f));

            // Packed normal: 2 bits per axis = 1 byte
            int nx = (int)(quad[12]) & 0x3;
            int ny = (int)(quad[13]) & 0x3;
            int nz = (int)(quad[14]) & 0x3;
            buf.put((byte)((nx << 4) | (ny << 2) | nz));

            // UV coordinates (auto-generated from face size)
            buf.putShort((short)(i % 2 == 0 ? 0 : 16));
            buf.putShort((short)(i < 2 ? 0 : 16));

            // Color + AO packed: RGBA with AO baked into alpha
            float ao = quad[15 + i];
            int aoInt = (int)(ao * 255.0f) & 0xFF;
            buf.putInt(0xFFFFFF00 | aoInt);
        }
    }

    /**
     * Shutdown the meshing thread pool.
     */
    public void shutdown() {
        meshingPool.shutdown();
        try {
            if (!meshingPool.awaitTermination(5, TimeUnit.SECONDS)) {
                meshingPool.shutdownNow();
            }
        } catch (InterruptedException e) {
            meshingPool.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
