package com.qyik.vision.chunk;

import com.qyik.vision.lod.LODChunk;
import com.qyik.vision.lod.LODLevel;
import com.qyik.vision.util.MathUtil;

/**
 * Generates heightmaps for LOD chunks at various detail levels.
 * Supports exact heightmaps from loaded chunks, cached data from .qvision files,
 * and mipmap-style downsampling for coarser LOD levels.
 */
public class HeightmapGenerator {

    /**
     * Heightmap types matching Minecraft's heightmap categories.
     */
    public enum HeightmapType {
        /** Highest non-air block. */
        WORLD_SURFACE,
        /** Highest block that blocks ocean floor visibility. */
        OCEAN_FLOOR,
        /** Highest block that blocks motion (includes water/lava). */
        MOTION_BLOCKING
    }

    /**
     * Downsample a full-resolution (16x16) heightmap to a lower LOD level
     * using mipmap-style 2x2 averaging.
     *
     * @param fullHeightmap The source 16x16 heightmap (256 entries, z*16+x)
     * @param targetLevel   The target LOD level to downsample to
     * @return Downsampled heightmap with targetLevel.getTotalDataPoints() entries
     */
    public static short[] downsample(short[] fullHeightmap, LODLevel targetLevel) {
        if (targetLevel == LODLevel.FULL) {
            return fullHeightmap.clone();
        }

        int targetRes = targetLevel.getResolution();
        int blockSize = targetLevel.getBlockSize();
        short[] result = new short[targetRes * targetRes];

        for (int tz = 0; tz < targetRes; tz++) {
            for (int tx = 0; tx < targetRes; tx++) {
                int startX = tx * blockSize;
                int startZ = tz * blockSize;

                // Average the block region
                long sum = 0;
                int count = 0;
                int maxBlockX = Math.min(startX + blockSize, 16);
                int maxBlockZ = Math.min(startZ + blockSize, 16);

                for (int bz = startZ; bz < maxBlockZ; bz++) {
                    for (int bx = startX; bx < maxBlockX; bx++) {
                        sum += fullHeightmap[bz * 16 + bx];
                        count++;
                    }
                }

                result[tz * targetRes + tx] = (count > 0) ? (short) (sum / count) : 0;
            }
        }

        return result;
    }

    /**
     * Downsample a heightmap by exactly 2x in each dimension (mipmap reduction).
     * Takes an NxN heightmap and produces an (N/2)x(N/2) heightmap.
     *
     * @param source Source heightmap
     * @param sourceRes Source resolution (side length)
     * @return Downsampled heightmap at half resolution
     */
    public static short[] mipmapReduce(short[] source, int sourceRes) {
        int targetRes = sourceRes / 2;
        if (targetRes < 1) {
            // Can't reduce further - return single-value average
            long sum = 0;
            for (short h : source) sum += h;
            return new short[] { (short) (sum / source.length) };
        }

        short[] target = new short[targetRes * targetRes];

        for (int tz = 0; tz < targetRes; tz++) {
            for (int tx = 0; tx < targetRes; tx++) {
                int sx = tx * 2;
                int sz = tz * 2;

                // Average 2x2 block
                int h00 = source[sz * sourceRes + sx];
                int h10 = source[sz * sourceRes + sx + 1];
                int h01 = source[(sz + 1) * sourceRes + sx];
                int h11 = source[(sz + 1) * sourceRes + sx + 1];

                target[tz * targetRes + tx] = (short) ((h00 + h10 + h01 + h11) / 4);
            }
        }

        return target;
    }

    /**
     * Generate a complete mipmap chain from a full-resolution heightmap.
     * Returns an array where index 0 is the 16x16 original, index 1 is 8x8, etc.
     *
     * @param fullHeightmap Source 16x16 heightmap
     * @return Array of heightmaps at decreasing resolutions [16x16, 8x8, 4x4, 2x2, 1x1]
     */
    public static short[][] generateMipmapChain(short[] fullHeightmap) {
        short[][] chain = new short[5][];
        chain[0] = fullHeightmap.clone();

        int res = 16;
        for (int level = 1; level < 5; level++) {
            chain[level] = mipmapReduce(chain[level - 1], res);
            res /= 2;
        }

        return chain;
    }

    /**
     * Interpolate a height value at a fractional position within a heightmap.
     * Uses bilinear interpolation for smooth LOD transitions.
     *
     * @param heightmap Heightmap data
     * @param resolution Heightmap resolution (side length)
     * @param fracX Fractional X position (0.0 to resolution-1)
     * @param fracZ Fractional Z position (0.0 to resolution-1)
     * @return Interpolated height value
     */
    public static float interpolateHeight(short[] heightmap, int resolution, float fracX, float fracZ) {
        int x0 = MathUtil.clamp((int) fracX, 0, resolution - 1);
        int z0 = MathUtil.clamp((int) fracZ, 0, resolution - 1);
        int x1 = Math.min(x0 + 1, resolution - 1);
        int z1 = Math.min(z0 + 1, resolution - 1);

        float tx = fracX - x0;
        float tz = fracZ - z0;

        float h00 = heightmap[z0 * resolution + x0];
        float h10 = heightmap[z0 * resolution + x1];
        float h01 = heightmap[z1 * resolution + x0];
        float h11 = heightmap[z1 * resolution + x1];

        return MathUtil.bilinearInterp(h00, h10, h01, h11, tx, tz);
    }

    /**
     * Get the maximum height in a region of the heightmap.
     * Used for AABB calculations in frustum culling.
     */
    public static short getMaxHeight(short[] heightmap, int resolution,
                                     int startX, int startZ, int sizeX, int sizeZ) {
        short maxH = Short.MIN_VALUE;
        int endX = Math.min(startX + sizeX, resolution);
        int endZ = Math.min(startZ + sizeZ, resolution);

        for (int z = startZ; z < endZ; z++) {
            for (int x = startX; x < endX; x++) {
                maxH = (short) Math.max(maxH, heightmap[z * resolution + x]);
            }
        }
        return maxH;
    }

    /**
     * Get the minimum height in a region of the heightmap.
     */
    public static short getMinHeight(short[] heightmap, int resolution,
                                     int startX, int startZ, int sizeX, int sizeZ) {
        short minH = Short.MAX_VALUE;
        int endX = Math.min(startX + sizeX, resolution);
        int endZ = Math.min(startZ + sizeZ, resolution);

        for (int z = startZ; z < endZ; z++) {
            for (int x = startX; x < endX; x++) {
                minH = (short) Math.min(minH, heightmap[z * resolution + x]);
            }
        }
        return minH;
    }

    /**
     * Stitch heights at the boundary between two LOD chunks.
     * Modifies the edge of the finer chunk to match the coarser chunk's edge heights.
     *
     * @param fineChunk  The finer (higher detail) LOD chunk
     * @param coarseChunk The coarser (lower detail) LOD chunk
     * @param edge Which edge to stitch (0=north, 1=east, 2=south, 3=west)
     */
    public static void stitchEdge(LODChunk fineChunk, LODChunk coarseChunk, int edge) {
        int fineRes = fineChunk.getResolution();
        int coarseRes = coarseChunk.getResolution();
        short[] fineHm = fineChunk.getHeightmap();
        short[] coarseHm = coarseChunk.getHeightmap();

        float ratio = (float) coarseRes / fineRes;

        switch (edge) {
            case 0: // North edge (z=0 of fine chunk, z=coarseRes-1 of coarse chunk)
                for (int fx = 0; fx < fineRes; fx++) {
                    float coarseX = fx * ratio;
                    float coarseH = interpolateHeight(coarseHm, coarseRes, coarseX, coarseRes - 1);
                    float fineH = fineHm[fx]; // z=0 row
                    // Blend the boundary
                    fineHm[fx] = (short) MathUtil.lerp(coarseH, fineH, 0.5f);
                }
                break;
            case 1: // East edge (x=fineRes-1)
                for (int fz = 0; fz < fineRes; fz++) {
                    float coarseZ = fz * ratio;
                    float coarseH = interpolateHeight(coarseHm, coarseRes, 0, coarseZ);
                    float fineH = fineHm[fz * fineRes + (fineRes - 1)];
                    fineHm[fz * fineRes + (fineRes - 1)] = (short) MathUtil.lerp(coarseH, fineH, 0.5f);
                }
                break;
            case 2: // South edge (z=fineRes-1)
                for (int fx = 0; fx < fineRes; fx++) {
                    float coarseX = fx * ratio;
                    float coarseH = interpolateHeight(coarseHm, coarseRes, coarseX, 0);
                    float fineH = fineHm[(fineRes - 1) * fineRes + fx];
                    fineHm[(fineRes - 1) * fineRes + fx] = (short) MathUtil.lerp(coarseH, fineH, 0.5f);
                }
                break;
            case 3: // West edge (x=0)
                for (int fz = 0; fz < fineRes; fz++) {
                    float coarseZ = fz * ratio;
                    float coarseH = interpolateHeight(coarseHm, coarseRes, coarseRes - 1, coarseZ);
                    float fineH = fineHm[fz * fineRes];
                    fineHm[fz * fineRes] = (short) MathUtil.lerp(coarseH, fineH, 0.5f);
                }
                break;
        }

        fineChunk.markDirty();
    }
}
