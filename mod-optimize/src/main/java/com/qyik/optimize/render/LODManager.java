package com.qyik.optimize.render;

import com.qyik.optimize.config.OptimizeConfig;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Level-of-Detail manager for distant chunk rendering.
 *
 * Optimization technique:
 *   Distant chunks don't need full geometric detail since individual blocks
 *   are sub-pixel at long range. LOD reduces geometry complexity:
 *
 *   Level 0 (FULL):     Full block geometry, all faces, full textures
 *   Level 1 (HALF):     Greedy-merged larger quads, half UV resolution
 *   Level 2 (QUARTER):  Simplified geometry, average color per 4x4 area
 *   Level 3 (MINIMAL):  Single colored quad per visible chunk face
 *
 *   Smooth transitions blend between LOD levels at boundaries to prevent
 *   visible popping artifacts.
 */
public class LODManager {

    public enum LODLevel {
        FULL(0, 1.0f),
        HALF(1, 0.5f),
        QUARTER(2, 0.25f),
        MINIMAL(3, 0.0625f);

        public final int index;
        public final float detailFactor; // multiplier for mesh complexity

        LODLevel(int index, float detailFactor) {
            this.index = index;
            this.detailFactor = detailFactor;
        }
    }

    /**
     * LOD data for a specific chunk section.
     */
    public static class ChunkLODState {
        public LODLevel currentLevel;
        public LODLevel targetLevel;
        public float transitionProgress; // 0.0 = current, 1.0 = target
        public boolean needsRebuild;

        public ChunkLODState() {
            this.currentLevel = LODLevel.FULL;
            this.targetLevel = LODLevel.FULL;
            this.transitionProgress = 1.0f;
            this.needsRebuild = false;
        }

        /**
         * Get the effective detail factor, blending between current and target
         * during transitions.
         */
        public float getEffectiveDetail() {
            if (transitionProgress >= 1.0f) return targetLevel.detailFactor;
            return currentLevel.detailFactor
                    + (targetLevel.detailFactor - currentLevel.detailFactor) * transitionProgress;
        }
    }

    private final OptimizeConfig config;

    // Camera position (updated each tick)
    private double cameraX, cameraY, cameraZ;

    // LOD state per chunk section (keyed by packed position)
    private final Map<Long, ChunkLODState> lodStates = new ConcurrentHashMap<>();

    // Transition speed (fraction per tick, ~0.05 = 1 second transition at 20 TPS)
    private static final float TRANSITION_SPEED = 0.05f;

    // Squared distance thresholds (computed from config)
    private double fullDistSq, halfDistSq, quarterDistSq, minimalDistSq;

    public LODManager(OptimizeConfig config) {
        this.config = config;
        recalculateThresholds();
    }

    private void recalculateThresholds() {
        fullDistSq = config.getLodFullDistance() * config.getLodFullDistance();
        halfDistSq = config.getLodHalfDistance() * config.getLodHalfDistance();
        quarterDistSq = config.getLodQuarterDistance() * config.getLodQuarterDistance();
        minimalDistSq = config.getLodMinimalDistance() * config.getLodMinimalDistance();
    }

    /**
     * Update camera position. Called each tick from the main mod class.
     */
    public void updateCameraPosition(double x, double y, double z) {
        this.cameraX = x;
        this.cameraY = y;
        this.cameraZ = z;
    }

    /**
     * Determine the LOD level for a chunk section based on distance from camera.
     */
    public LODLevel determineLODLevel(int chunkX, int sectionY, int chunkZ) {
        if (!config.isLodEnabled()) return LODLevel.FULL;

        // Calculate distance from camera to chunk section center
        double centerX = (chunkX * 16) + 8.0;
        double centerY = (sectionY * 16) + 8.0;
        double centerZ = (chunkZ * 16) + 8.0;

        double dx = centerX - cameraX;
        double dy = centerY - cameraY;
        double dz = centerZ - cameraZ;
        double distSq = dx * dx + dy * dy + dz * dz;

        if (distSq <= fullDistSq) return LODLevel.FULL;
        if (distSq <= halfDistSq) return LODLevel.HALF;
        if (distSq <= quarterDistSq) return LODLevel.QUARTER;
        if (distSq <= minimalDistSq) return LODLevel.MINIMAL;

        // Beyond minimal distance - could skip entirely, but return MINIMAL
        return LODLevel.MINIMAL;
    }

    /**
     * Get or create LOD state for a chunk section, updating its target level.
     */
    public ChunkLODState getLODState(int chunkX, int sectionY, int chunkZ) {
        long key = packKey(chunkX, sectionY, chunkZ);
        ChunkLODState state = lodStates.computeIfAbsent(key, k -> new ChunkLODState());

        LODLevel desiredLevel = determineLODLevel(chunkX, sectionY, chunkZ);

        if (desiredLevel != state.targetLevel) {
            // Start transition to new LOD level
            if (config.isLodSmoothTransitions()) {
                state.currentLevel = state.targetLevel;
                state.targetLevel = desiredLevel;
                state.transitionProgress = 0.0f;
                state.needsRebuild = true;
            } else {
                // Instant switch
                state.currentLevel = desiredLevel;
                state.targetLevel = desiredLevel;
                state.transitionProgress = 1.0f;
                state.needsRebuild = true;
            }
        }

        return state;
    }

    /**
     * Advance transitions for all tracked sections. Called each tick.
     */
    public void tickTransitions() {
        if (!config.isLodSmoothTransitions()) return;

        lodStates.forEach((key, state) -> {
            if (state.transitionProgress < 1.0f) {
                state.transitionProgress = Math.min(1.0f,
                        state.transitionProgress + TRANSITION_SPEED);

                // When transition completes, snap to target
                if (state.transitionProgress >= 1.0f) {
                    state.currentLevel = state.targetLevel;
                }
            }
        });
    }

    /**
     * Check if a section needs its mesh rebuilt for LOD change.
     */
    public boolean needsRebuild(int chunkX, int sectionY, int chunkZ) {
        long key = packKey(chunkX, sectionY, chunkZ);
        ChunkLODState state = lodStates.get(key);
        if (state == null) return false;
        if (state.needsRebuild) {
            state.needsRebuild = false;
            return true;
        }
        return false;
    }

    /**
     * Get the mesh detail factor for a section.
     * Used by ChunkMeshBuilder to decide how many faces to emit.
     *
     * At HALF detail: skip every other block face
     * At QUARTER detail: merge 2x2 blocks into single colored quads
     * At MINIMAL detail: single quad per chunk face
     */
    public float getDetailFactor(int chunkX, int sectionY, int chunkZ) {
        if (!config.isLodEnabled()) return 1.0f;

        long key = packKey(chunkX, sectionY, chunkZ);
        ChunkLODState state = lodStates.get(key);
        if (state == null) return 1.0f;
        return state.getEffectiveDetail();
    }

    /**
     * Remove LOD tracking for an unloaded chunk.
     */
    public void removeSection(int chunkX, int sectionY, int chunkZ) {
        lodStates.remove(packKey(chunkX, sectionY, chunkZ));
    }

    /**
     * Clear all LOD state (e.g., on dimension change).
     */
    public void clear() {
        lodStates.clear();
    }

    /**
     * Get the number of sections at each LOD level (for debug display).
     */
    public int[] getLevelCounts() {
        int[] counts = new int[4];
        lodStates.values().forEach(state -> {
            counts[state.targetLevel.index]++;
        });
        return counts;
    }

    private static long packKey(int cx, int sy, int cz) {
        return ((long)(cx & 0x3FFFFF) << 42)
             | ((long)(sy & 0xFF) << 34)
             | ((long)(cz & 0x3FFFFF));
    }
}
