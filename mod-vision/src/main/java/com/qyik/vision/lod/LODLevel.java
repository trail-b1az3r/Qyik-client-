package com.qyik.vision.lod;

/**
 * Level-of-detail levels for distant terrain rendering.
 * Each level defines how many real blocks map to one LOD block,
 * the vertex reduction factor, and the color sampling strategy.
 */
public enum LODLevel {

    /**
     * Full detail - 1:1 block mapping, used near the vanilla render distance boundary.
     */
    FULL(1, 1, ColorSamplingMode.PER_BLOCK),

    /**
     * Half detail - 2x2 blocks per LOD block, modest reduction.
     */
    HALF(2, 4, ColorSamplingMode.BILINEAR),

    /**
     * Quarter detail - 4x4 blocks per LOD block.
     */
    QUARTER(4, 16, ColorSamplingMode.BILINEAR),

    /**
     * Eighth detail - 8x8 blocks per LOD block.
     */
    EIGHTH(8, 64, ColorSamplingMode.AVERAGE),

    /**
     * Sixteenth detail - 16x16 blocks (one per column), very distant terrain.
     */
    SIXTEENTH(16, 256, ColorSamplingMode.AVERAGE),

    /**
     * Region detail - 64x64 blocks per LOD block, extreme distance silhouettes.
     */
    REGION(64, 4096, ColorSamplingMode.DOMINANT);

    /**
     * How many real blocks are represented by one LOD block in each horizontal axis.
     */
    private final int blockSize;

    /**
     * Factor by which vertices are reduced compared to FULL level.
     */
    private final int vertexReduction;

    /**
     * How colors are sampled/combined for this LOD level.
     */
    private final ColorSamplingMode colorSampling;

    LODLevel(int blockSize, int vertexReduction, ColorSamplingMode colorSampling) {
        this.blockSize = blockSize;
        this.vertexReduction = vertexReduction;
        this.colorSampling = colorSampling;
    }

    public int getBlockSize() {
        return blockSize;
    }

    public int getVertexReduction() {
        return vertexReduction;
    }

    public ColorSamplingMode getColorSampling() {
        return colorSampling;
    }

    /**
     * Number of data points per chunk side at this LOD level.
     * A chunk is 16 blocks wide, so at blockSize=4, we get 4 data points per side.
     */
    public int getResolution() {
        return Math.max(1, 16 / blockSize);
    }

    /**
     * Total number of data points per chunk at this LOD level.
     */
    public int getTotalDataPoints() {
        int res = getResolution();
        return res * res;
    }

    /**
     * Get the next coarser LOD level, or null if already at REGION.
     */
    public LODLevel coarser() {
        int nextOrd = ordinal() + 1;
        LODLevel[] values = values();
        return (nextOrd < values.length) ? values[nextOrd] : null;
    }

    /**
     * Get the next finer LOD level, or null if already at FULL.
     */
    public LODLevel finer() {
        int prevOrd = ordinal() - 1;
        return (prevOrd >= 0) ? values()[prevOrd] : null;
    }

    /**
     * Select the appropriate LOD level for a given distance in blocks.
     *
     * @param distanceBlocks Horizontal distance from camera in blocks
     * @param maxDistance     Maximum LOD render distance in blocks
     * @return Appropriate LOD level
     */
    public static LODLevel forDistance(double distanceBlocks, double maxDistance) {
        double ratio = distanceBlocks / maxDistance;

        if (ratio < 0.05) return FULL;
        if (ratio < 0.10) return HALF;
        if (ratio < 0.20) return QUARTER;
        if (ratio < 0.40) return EIGHTH;
        if (ratio < 0.70) return SIXTEENTH;
        return REGION;
    }

    /**
     * Color sampling strategy for each LOD level.
     */
    public enum ColorSamplingMode {
        /** Sample every block individually (full detail). */
        PER_BLOCK,
        /** Bilinear interpolation of corner samples. */
        BILINEAR,
        /** Simple average of all blocks in the LOD cell. */
        AVERAGE,
        /** Use the most common color (dominant color). */
        DOMINANT
    }
}
