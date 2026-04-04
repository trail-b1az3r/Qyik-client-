package com.qyik.optimize.render;

import com.qyik.optimize.config.OptimizeConfig;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * BFS-based occlusion culling system.
 *
 * Optimization technique:
 *   In vanilla Minecraft, all chunks within render distance are rendered regardless
 *   of visibility. Underground or in buildings, most chunks are behind solid walls.
 *
 *   This culler builds a visibility graph:
 *   - Each chunk section tracks which faces can "see through" to other faces
 *     (e.g., a solid chunk section has no pass-through, while one with a cave
 *      might connect NORTH->SOUTH but not EAST->WEST)
 *   - BFS from camera chunk, only traversing edges where visibility passes through
 *   - Chunks not reached by BFS are fully occluded and can be skipped
 *
 *   This can eliminate 50-90% of chunk renders in caves and enclosed structures.
 */
public class OcclusionCuller {

    private final OptimizeConfig config;

    /**
     * Visibility data per chunk section.
     * A boolean[6][6] where [fromFace][toFace] = true means light/view can pass
     * from one face to the opposite face through this section.
     */
    private final Map<Long, boolean[][]> visibilityGraph = new ConcurrentHashMap<>();

    /**
     * Set of chunk sections visible from current camera position.
     * Recalculated each frame (or when camera moves enough).
     */
    private final Set<Long> visibleSections = ConcurrentHashMap.newKeySet();

    // Camera state for dirty checking
    private double lastCamX, lastCamY, lastCamZ;
    private float lastCamYaw, lastCamPitch;
    private static final double CAM_MOVE_THRESHOLD = 4.0; // blocks before recalc
    private static final float CAM_ROTATE_THRESHOLD = 15.0f; // degrees before recalc

    public OcclusionCuller(OptimizeConfig config) {
        this.config = config;
    }

    /**
     * Pack chunk section coordinates into a long key.
     */
    private static long sectionKey(int cx, int sy, int cz) {
        return ((long)(cx & 0x3FFFFF) << 42)
             | ((long)(sy & 0xFF) << 34)
             | ((long)(cz & 0x3FFFFF));
    }

    /**
     * Update the visibility graph for a chunk section.
     * Called when a chunk section is rebuilt (block placed/broken, chunk loaded).
     *
     * Computes face-to-face visibility by flood-filling through air blocks
     * within the 16x16x16 section.
     */
    public void updateSectionVisibility(int chunkX, int sectionY, int chunkZ,
                                         boolean[][][] solidityMap) {
        long key = sectionKey(chunkX, sectionY, chunkZ);
        boolean[][] faceVisibility = new boolean[6][6];

        // For each face of the section, BFS from all air blocks touching that face
        // and record which other faces are reachable
        for (int fromFace = 0; fromFace < 6; fromFace++) {
            Set<Integer> reachable = floodFillFromFace(solidityMap, fromFace);
            for (int toFace = 0; toFace < 6; toFace++) {
                faceVisibility[fromFace][toFace] = reachable.contains(toFace);
            }
        }

        visibilityGraph.put(key, faceVisibility);
    }

    /**
     * Flood fill from one face of a 16x16x16 section through air blocks.
     * Returns set of face indices that are reachable.
     */
    private Set<Integer> floodFillFromFace(boolean[][][] solid, int faceIndex) {
        Set<Integer> reachableFaces = new HashSet<>();
        boolean[][][] visited = new boolean[16][16][16];
        Queue<int[]> queue = new ArrayDeque<>(256);

        // Seed the BFS with all non-solid blocks on the starting face
        Direction dir = Direction.values()[faceIndex];
        for (int u = 0; u < 16; u++) {
            for (int v = 0; v < 16; v++) {
                int[] pos = facePosition(faceIndex, u, v);
                if (!solid[pos[0]][pos[1]][pos[2]]) {
                    visited[pos[0]][pos[1]][pos[2]] = true;
                    queue.add(pos);
                }
            }
        }

        // BFS through non-solid blocks
        int[] dx = {1, -1, 0, 0, 0, 0};
        int[] dy = {0, 0, 1, -1, 0, 0};
        int[] dz = {0, 0, 0, 0, 1, -1};

        while (!queue.isEmpty()) {
            int[] cur = queue.poll();

            // Check if we reached any face
            if (cur[0] == 0) reachableFaces.add(Direction.WEST.ordinal());
            if (cur[0] == 15) reachableFaces.add(Direction.EAST.ordinal());
            if (cur[1] == 0) reachableFaces.add(Direction.DOWN.ordinal());
            if (cur[1] == 15) reachableFaces.add(Direction.UP.ordinal());
            if (cur[2] == 0) reachableFaces.add(Direction.NORTH.ordinal());
            if (cur[2] == 15) reachableFaces.add(Direction.SOUTH.ordinal());

            for (int i = 0; i < 6; i++) {
                int nx = cur[0] + dx[i];
                int ny = cur[1] + dy[i];
                int nz = cur[2] + dz[i];

                if (nx < 0 || nx >= 16 || ny < 0 || ny >= 16 || nz < 0 || nz >= 16) continue;
                if (visited[nx][ny][nz]) continue;
                if (solid[nx][ny][nz]) continue;

                visited[nx][ny][nz] = true;
                queue.add(new int[]{nx, ny, nz});
            }
        }

        return reachableFaces;
    }

    /**
     * Convert face index + UV to block position within the section.
     */
    private int[] facePosition(int face, int u, int v) {
        switch (face) {
            case 0: return new int[]{15, u, v}; // EAST (+X face)
            case 1: return new int[]{0, u, v};  // WEST (-X face)
            case 2: return new int[]{u, 15, v}; // UP (+Y face)
            case 3: return new int[]{u, 0, v};  // DOWN (-Y face)
            case 4: return new int[]{u, v, 15}; // SOUTH (+Z face)
            case 5: return new int[]{u, v, 0};  // NORTH (-Z face)
            default: return new int[]{0, 0, 0};
        }
    }

    /**
     * Perform BFS occlusion culling from the camera position.
     * Returns the set of visible chunk section keys.
     *
     * Algorithm:
     *   1. Start at the chunk section containing the camera
     *   2. BFS to all 6 neighbors
     *   3. For each neighbor, check if the face we entered through can see
     *      through to any other face of that section
     *   4. If yes, continue BFS through those exit faces
     *   5. Stop when render distance is exceeded or no more reachable sections
     */
    public Set<Long> computeVisibleSections(double camX, double camY, double camZ,
                                             float yaw, float pitch,
                                             int renderDistance) {
        if (!config.isOcclusionCullingEnabled()) {
            return null; // Null means "render everything"
        }

        // Check if we need to recalculate
        double dx = camX - lastCamX;
        double dy = camY - lastCamY;
        double dz = camZ - lastCamZ;
        double distMoved = dx*dx + dy*dy + dz*dz;
        float yawDelta = Math.abs(yaw - lastCamYaw);
        float pitchDelta = Math.abs(pitch - lastCamPitch);

        if (distMoved < CAM_MOVE_THRESHOLD * CAM_MOVE_THRESHOLD
                && yawDelta < CAM_ROTATE_THRESHOLD
                && pitchDelta < CAM_ROTATE_THRESHOLD
                && !visibleSections.isEmpty()) {
            return visibleSections;
        }

        lastCamX = camX;
        lastCamY = camY;
        lastCamZ = camZ;
        lastCamYaw = yaw;
        lastCamPitch = pitch;

        visibleSections.clear();

        // Camera chunk section
        int camCX = (int)Math.floor(camX) >> 4;
        int camCZ = (int)Math.floor(camZ) >> 4;
        int camSY = (int)Math.floor(camY) >> 4;

        // BFS state: (chunkX, sectionY, chunkZ, entryFace)
        // entryFace = -1 for camera section (can exit any face)
        Queue<int[]> bfsQueue = new ArrayDeque<>(512);
        Set<Long> visited = new HashSet<>(512);

        long startKey = sectionKey(camCX, camSY, camCZ);
        bfsQueue.add(new int[]{camCX, camSY, camCZ, -1});
        visited.add(startKey);
        visibleSections.add(startKey);

        // Direction offsets: EAST, WEST, UP, DOWN, SOUTH, NORTH
        int[][] dirOffsets = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
        };
        // Opposite face mapping
        int[] oppositeFace = {1, 0, 3, 2, 5, 4};

        while (!bfsQueue.isEmpty()) {
            int[] cur = bfsQueue.poll();
            int cx = cur[0], sy = cur[1], cz = cur[2], entryFace = cur[3];
            long curKey = sectionKey(cx, sy, cz);

            // Distance check
            int dcx = cx - camCX;
            int dcz = cz - camCZ;
            if (dcx * dcx + dcz * dcz > renderDistance * renderDistance) {
                continue;
            }

            boolean[][] vis = visibilityGraph.get(curKey);

            // Try all 6 exit directions
            for (int exitFace = 0; exitFace < 6; exitFace++) {
                // Check if we can pass through this section from entryFace to exitFace
                if (entryFace >= 0 && vis != null) {
                    if (!vis[entryFace][exitFace]) {
                        continue; // Occluded - can't see through
                    }
                }

                int ncx = cx + dirOffsets[exitFace][0];
                int nsy = sy + dirOffsets[exitFace][1];
                int ncz = cz + dirOffsets[exitFace][2];

                // Bounds check for section Y
                if (nsy < -4 || nsy > 19) continue; // Reasonable Y section range

                long neighborKey = sectionKey(ncx, nsy, ncz);
                if (visited.contains(neighborKey)) continue;

                visited.add(neighborKey);
                visibleSections.add(neighborKey);

                // The entry face of the neighbor is opposite to our exit face
                int neighborEntryFace = oppositeFace[exitFace];
                bfsQueue.add(new int[]{ncx, nsy, ncz, neighborEntryFace});
            }
        }

        return visibleSections;
    }

    /**
     * Check if a specific chunk section is visible.
     */
    public boolean isSectionVisible(int chunkX, int sectionY, int chunkZ) {
        if (!config.isOcclusionCullingEnabled()) return true;
        if (visibleSections.isEmpty()) return true; // Not yet computed
        return visibleSections.contains(sectionKey(chunkX, sectionY, chunkZ));
    }

    /**
     * Invalidate visibility data for a section (e.g., after block change).
     */
    public void invalidateSection(int chunkX, int sectionY, int chunkZ) {
        visibilityGraph.remove(sectionKey(chunkX, sectionY, chunkZ));
        // Force recalc on next frame
        visibleSections.clear();
    }

    /**
     * Clear all cached data.
     */
    public void clear() {
        visibilityGraph.clear();
        visibleSections.clear();
    }
}
