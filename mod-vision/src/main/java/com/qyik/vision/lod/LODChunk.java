package com.qyik.vision.lod;

import com.qyik.vision.util.ColorUtil;
import com.qyik.vision.util.MathUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Represents a single LOD chunk at a specific detail level.
 * Stores simplified terrain data: heightmap, colormap, biome info, and lighting.
 *
 * At FULL level, stores 16x16 = 256 data points (one per column).
 * At higher LOD levels, stores fewer points (e.g., QUARTER = 4x4 = 16 points).
 */
public class LODChunk {

    /** Chunk position in chunk coordinates. */
    private final int chunkX;
    private final int chunkZ;

    /** LOD level this chunk data is stored at. */
    private final LODLevel level;

    /** Number of data points per side (16 for FULL, 8 for HALF, etc.). */
    private final int resolution;

    /**
     * Heightmap: Y values for the top solid block at each data point.
     * Indexed as [z * resolution + x]. Uses short for range -2048 to 2047.
     */
    private final short[] heightmap;

    /**
     * Color map: ARGB color of the top block at each data point.
     * Biome-tinted grass/foliage colors, stone gray for stone, etc.
     */
    private final int[] colormap;

    /**
     * Biome data: packed biome ID at each data point.
     * Used for biome blending at boundaries.
     */
    private final int[] biomeData;

    /**
     * Average sky/block light at each data point (0-15).
     */
    private final byte[] lightmap;

    /**
     * Water level at each data point. 0 = no water, >0 = water surface Y level.
     */
    private final short[] waterLevel;

    /** Whether this chunk has been populated with data. */
    private volatile boolean populated = false;

    /** Whether this chunk's mesh data needs rebuilding. */
    private volatile boolean dirty = true;

    /** Timestamp of last update for cache eviction. */
    private long lastAccessTime;

    public LODChunk(int chunkX, int chunkZ, LODLevel level) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.level = level;
        this.resolution = level.getResolution();

        int totalPoints = resolution * resolution;
        this.heightmap = new short[totalPoints];
        this.colormap = new int[totalPoints];
        this.biomeData = new int[totalPoints];
        this.lightmap = new byte[totalPoints];
        this.waterLevel = new short[totalPoints];
        this.lastAccessTime = System.currentTimeMillis();

        // Initialize to sea level
        Arrays.fill(heightmap, (short) 63);
    }

    /**
     * Build LOD data from full-resolution chunk data arrays.
     *
     * @param fullHeightmap  16x16 heightmap (256 entries, indexed z*16+x)
     * @param fullColormap   16x16 color map (256 ARGB entries)
     * @param fullBiomeData  16x16 biome IDs
     * @param fullLightmap   16x16 light levels
     * @param fullWaterLevel 16x16 water levels (0 = no water)
     */
    public void buildFromFullChunk(short[] fullHeightmap, int[] fullColormap,
                                   int[] fullBiomeData, byte[] fullLightmap,
                                   short[] fullWaterLevel) {
        if (level == LODLevel.FULL) {
            // Direct copy for full resolution
            System.arraycopy(fullHeightmap, 0, heightmap, 0, 256);
            System.arraycopy(fullColormap, 0, colormap, 0, 256);
            System.arraycopy(fullBiomeData, 0, biomeData, 0, 256);
            System.arraycopy(fullLightmap, 0, lightmap, 0, 256);
            System.arraycopy(fullWaterLevel, 0, waterLevel, 0, 256);
        } else {
            // Downsample based on LOD level
            int blockSize = level.getBlockSize();
            for (int dz = 0; dz < resolution; dz++) {
                for (int dx = 0; dx < resolution; dx++) {
                    int dataIdx = dz * resolution + dx;
                    int startX = dx * blockSize;
                    int startZ = dz * blockSize;

                    // Sample the source data based on color sampling mode
                    sampleRegion(fullHeightmap, fullColormap, fullBiomeData,
                                 fullLightmap, fullWaterLevel,
                                 startX, startZ, blockSize, dataIdx);
                }
            }
        }

        populated = true;
        dirty = true;
        lastAccessTime = System.currentTimeMillis();
    }

    /**
     * Sample a rectangular region of the full 16x16 data into a single LOD data point.
     */
    private void sampleRegion(short[] srcHeight, int[] srcColor, int[] srcBiome,
                              byte[] srcLight, short[] srcWater,
                              int startX, int startZ, int size, int destIdx) {
        int maxBlockX = Math.min(startX + size, 16);
        int maxBlockZ = Math.min(startZ + size, 16);
        int count = 0;

        long heightSum = 0;
        int lightSum = 0;
        long waterSum = 0;
        int waterCount = 0;
        int[] colorSamples = new int[(maxBlockX - startX) * (maxBlockZ - startZ)];
        int colorIdx = 0;

        // Most frequent biome tracking
        int[] biomeCounts = new int[256]; // Simple histogram
        int dominantBiome = 0;
        int maxBiomeCount = 0;

        for (int bz = startZ; bz < maxBlockZ; bz++) {
            for (int bx = startX; bx < maxBlockX; bx++) {
                int srcIdx = bz * 16 + bx;
                heightSum += srcHeight[srcIdx];
                lightSum += srcLight[srcIdx] & 0xFF;
                colorSamples[colorIdx++] = srcColor[srcIdx];

                int biome = srcBiome[srcIdx] & 0xFF;
                biomeCounts[biome]++;
                if (biomeCounts[biome] > maxBiomeCount) {
                    maxBiomeCount = biomeCounts[biome];
                    dominantBiome = biome;
                }

                if (srcWater[srcIdx] > 0) {
                    waterSum += srcWater[srcIdx];
                    waterCount++;
                }
                count++;
            }
        }

        if (count == 0) return;

        heightmap[destIdx] = (short) (heightSum / count);
        lightmap[destIdx] = (byte) (lightSum / count);
        biomeData[destIdx] = dominantBiome;
        waterLevel[destIdx] = waterCount > count / 2
            ? (short) (waterSum / waterCount) : 0;

        // Color sampling based on mode
        switch (level.getColorSampling()) {
            case PER_BLOCK:
                colormap[destIdx] = colorSamples[0];
                break;
            case BILINEAR:
                // Sample four corners and interpolate
                if (colorIdx >= 4) {
                    int c00 = colorSamples[0];
                    int c10 = colorSamples[Math.min(size - 1, colorIdx - 1)];
                    int c01 = colorSamples[Math.min(size * (size - 1), colorIdx - 1)];
                    int c11 = colorSamples[colorIdx - 1];
                    colormap[destIdx] = ColorUtil.average(c00, c10, c01, c11);
                } else {
                    colormap[destIdx] = ColorUtil.average(Arrays.copyOf(colorSamples, colorIdx));
                }
                break;
            case AVERAGE:
                colormap[destIdx] = ColorUtil.average(Arrays.copyOf(colorSamples, colorIdx));
                break;
            case DOMINANT:
                // Use the color at the center of the sampled region
                int centerIdx = (size / 2) * 16 + (size / 2);
                if (centerIdx < colorIdx) {
                    colormap[destIdx] = colorSamples[centerIdx];
                } else {
                    colormap[destIdx] = colorSamples[0];
                }
                break;
        }
    }

    /**
     * Create a simplified version of this chunk at a coarser LOD level.
     *
     * @param targetLevel The coarser LOD level to simplify to
     * @return A new LODChunk at the target level, or null if invalid
     */
    public LODChunk simplify(LODLevel targetLevel) {
        if (targetLevel.ordinal() <= level.ordinal()) {
            return null; // Can't simplify to same or finer level
        }

        LODChunk simplified = new LODChunk(chunkX, chunkZ, targetLevel);
        int targetRes = targetLevel.getResolution();
        int ratio = resolution / targetRes;

        if (ratio < 1) {
            // Target is coarser than entire chunk, just average everything
            simplified.heightmap[0] = averageHeights();
            simplified.colormap[0] = averageColors();
            simplified.biomeData[0] = dominantBiome();
            simplified.lightmap[0] = averageLight();
            simplified.waterLevel[0] = averageWater();
            simplified.populated = true;
            simplified.dirty = true;
            return simplified;
        }

        for (int tz = 0; tz < targetRes; tz++) {
            for (int tx = 0; tx < targetRes; tx++) {
                int targetIdx = tz * targetRes + tx;
                int srcStartX = tx * ratio;
                int srcStartZ = tz * ratio;

                long hSum = 0;
                int lSum = 0;
                int count = 0;
                int[] colors = new int[ratio * ratio];
                int ci = 0;

                for (int sz = 0; sz < ratio && (srcStartZ + sz) < resolution; sz++) {
                    for (int sx = 0; sx < ratio && (srcStartX + sx) < resolution; sx++) {
                        int srcIdx = (srcStartZ + sz) * resolution + (srcStartX + sx);
                        hSum += heightmap[srcIdx];
                        lSum += lightmap[srcIdx] & 0xFF;
                        colors[ci++] = colormap[srcIdx];
                        count++;
                    }
                }

                if (count > 0) {
                    simplified.heightmap[targetIdx] = (short) (hSum / count);
                    simplified.lightmap[targetIdx] = (byte) (lSum / count);
                    simplified.colormap[targetIdx] = ColorUtil.average(Arrays.copyOf(colors, ci));
                    simplified.biomeData[targetIdx] = biomeData[(srcStartZ + ratio / 2) * resolution + srcStartX + ratio / 2];
                }
            }
        }

        simplified.populated = true;
        simplified.dirty = true;
        return simplified;
    }

    /**
     * Generate vertex data for rendering this LOD chunk.
     * Format per vertex: pos(float3), color(byte4), normal(byte3), fog(float) = 24 bytes
     *
     * @param originBlockX Block X of chunk origin (chunkX * 16)
     * @param originBlockZ Block Z of chunk origin (chunkZ * 16)
     * @return ByteBuffer containing vertex data, or null if not populated
     */
    public ByteBuffer getVertexData(int originBlockX, int originBlockZ) {
        if (!populated) return null;

        lastAccessTime = System.currentTimeMillis();
        int blockSize = level.getBlockSize();

        // Estimate max vertices: each column can produce up to 10 vertices (top + 4 sides * 2 tris)
        // Top face: 6 vertices, each side face: 6 vertices max
        int maxVertices = resolution * resolution * 30;
        int vertexSize = 24; // 3 floats + 4 bytes + 3 bytes + 1 float = 12 + 4 + 3 + 4 = 23, padded to 24
        ByteBuffer buffer = ByteBuffer.allocateDirect(maxVertices * vertexSize);
        buffer.order(ByteOrder.nativeOrder());

        for (int dz = 0; dz < resolution; dz++) {
            for (int dx = 0; dx < resolution; dx++) {
                int idx = dz * resolution + dx;
                float x = originBlockX + dx * blockSize;
                float z = originBlockZ + dz * blockSize;
                float y = heightmap[idx];
                float width = blockSize;
                int color = colormap[idx];

                // Top face (two triangles)
                putVertex(buffer, x, y, z, color, 0, 1, 0, 0);
                putVertex(buffer, x + width, y, z, color, 0, 1, 0, 0);
                putVertex(buffer, x + width, y, z + width, color, 0, 1, 0, 0);

                putVertex(buffer, x, y, z, color, 0, 1, 0, 0);
                putVertex(buffer, x + width, y, z + width, color, 0, 1, 0, 0);
                putVertex(buffer, x, y, z + width, color, 0, 1, 0, 0);

                // Side faces - only render if neighbor is lower or at edge
                float neighborHeight;

                // North face (z-)
                if (dz > 0) {
                    neighborHeight = heightmap[(dz - 1) * resolution + dx];
                } else {
                    neighborHeight = y - 16; // Edge: assume lower
                }
                if (neighborHeight < y) {
                    emitSideFace(buffer, x, neighborHeight, z, x + width, y, z,
                                 color, 0, 0, -1);
                }

                // South face (z+)
                if (dz < resolution - 1) {
                    neighborHeight = heightmap[(dz + 1) * resolution + dx];
                } else {
                    neighborHeight = y - 16;
                }
                if (neighborHeight < y) {
                    emitSideFace(buffer, x, neighborHeight, z + width, x + width, y, z + width,
                                 color, 0, 0, 1);
                }

                // West face (x-)
                if (dx > 0) {
                    neighborHeight = heightmap[dz * resolution + (dx - 1)];
                } else {
                    neighborHeight = y - 16;
                }
                if (neighborHeight < y) {
                    emitSideFace(buffer, x, neighborHeight, z, x, y, z + width,
                                 color, -1, 0, 0);
                }

                // East face (x+)
                if (dx < resolution - 1) {
                    neighborHeight = heightmap[dz * resolution + (dx + 1)];
                } else {
                    neighborHeight = y - 16;
                }
                if (neighborHeight < y) {
                    emitSideFace(buffer, x + width, neighborHeight, z, x + width, y, z + width,
                                 color, 1, 0, 0);
                }

                // Water surface
                if (waterLevel[idx] > 0) {
                    int waterColor = ColorUtil.packARGB(160, 40, 80, 200);
                    float wy = waterLevel[idx];
                    putVertex(buffer, x, wy, z, waterColor, 0, 1, 0, 0);
                    putVertex(buffer, x + width, wy, z, waterColor, 0, 1, 0, 0);
                    putVertex(buffer, x + width, wy, z + width, waterColor, 0, 1, 0, 0);
                    putVertex(buffer, x, wy, z, waterColor, 0, 1, 0, 0);
                    putVertex(buffer, x + width, wy, z + width, waterColor, 0, 1, 0, 0);
                    putVertex(buffer, x, wy, z + width, waterColor, 0, 1, 0, 0);
                }
            }
        }

        buffer.flip();
        dirty = false;
        return buffer;
    }

    private void putVertex(ByteBuffer buf, float x, float y, float z,
                           int argb, int nx, int ny, int nz, float fog) {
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

    private void emitSideFace(ByteBuffer buf,
                              float x0, float yBottom, float z0,
                              float x1, float yTop, float z1,
                              int color, int nx, int ny, int nz) {
        // Darken side faces for crude AO
        int sideColor = ColorUtil.multiply(color, 0.7f);
        // Below Y=60, use stone gray color
        if (yBottom < 60) {
            int stoneColor = ColorUtil.packRGB(128, 128, 128);
            sideColor = ColorUtil.blend(stoneColor, sideColor,
                MathUtil.clamp((yBottom - 40) / 20.0f, 0.0f, 1.0f));
        }

        // Two triangles for the side face
        putVertex(buf, x0, yBottom, z0, sideColor, nx, ny, nz, 0);
        putVertex(buf, x1, yBottom, z1, sideColor, nx, ny, nz, 0);
        putVertex(buf, x1, yTop, z1, sideColor, nx, ny, nz, 0);

        putVertex(buf, x0, yBottom, z0, sideColor, nx, ny, nz, 0);
        putVertex(buf, x1, yTop, z1, sideColor, nx, ny, nz, 0);
        putVertex(buf, x0, yTop, z0, sideColor, nx, ny, nz, 0);
    }

    // --- Helper methods ---

    private short averageHeights() {
        long sum = 0;
        for (short h : heightmap) sum += h;
        return (short) (sum / heightmap.length);
    }

    private int averageColors() {
        return ColorUtil.average(colormap);
    }

    private int dominantBiome() {
        int[] counts = new int[256];
        int best = 0, bestCount = 0;
        for (int b : biomeData) {
            int id = b & 0xFF;
            counts[id]++;
            if (counts[id] > bestCount) {
                bestCount = counts[id];
                best = id;
            }
        }
        return best;
    }

    private byte averageLight() {
        int sum = 0;
        for (byte l : lightmap) sum += l & 0xFF;
        return (byte) (sum / lightmap.length);
    }

    private short averageWater() {
        long sum = 0;
        int count = 0;
        for (short w : waterLevel) {
            if (w > 0) { sum += w; count++; }
        }
        return count > 0 ? (short) (sum / count) : 0;
    }

    // --- Getters ---

    public int getChunkX() { return chunkX; }
    public int getChunkZ() { return chunkZ; }
    public LODLevel getLevel() { return level; }
    public int getResolution() { return resolution; }
    public boolean isPopulated() { return populated; }
    public boolean isDirty() { return dirty; }
    public void markDirty() { dirty = true; }
    public long getLastAccessTime() { return lastAccessTime; }
    public void touch() { lastAccessTime = System.currentTimeMillis(); }

    public short getHeight(int localX, int localZ) {
        int idx = MathUtil.clamp(localZ, 0, resolution - 1) * resolution
                + MathUtil.clamp(localX, 0, resolution - 1);
        return heightmap[idx];
    }

    public int getColor(int localX, int localZ) {
        int idx = MathUtil.clamp(localZ, 0, resolution - 1) * resolution
                + MathUtil.clamp(localX, 0, resolution - 1);
        return colormap[idx];
    }

    public short[] getHeightmap() { return heightmap; }
    public int[] getColormap() { return colormap; }
    public int[] getBiomeData() { return biomeData; }
    public byte[] getLightmap() { return lightmap; }
    public short[] getWaterLevel() { return waterLevel; }

    /**
     * Serialize this chunk's data into a byte array for disk storage.
     */
    public byte[] serialize() {
        int points = resolution * resolution;
        // header: 4 ints (chunkX, chunkZ, level ordinal, resolution) + data arrays
        int size = 16 + points * (2 + 4 + 4 + 1 + 2); // short + int + int + byte + short = 13 bytes per point
        ByteBuffer buf = ByteBuffer.allocate(size);
        buf.order(ByteOrder.BIG_ENDIAN);

        buf.putInt(chunkX);
        buf.putInt(chunkZ);
        buf.putInt(level.ordinal());
        buf.putInt(resolution);

        for (int i = 0; i < points; i++) buf.putShort(heightmap[i]);
        for (int i = 0; i < points; i++) buf.putInt(colormap[i]);
        for (int i = 0; i < points; i++) buf.putInt(biomeData[i]);
        for (int i = 0; i < points; i++) buf.put(lightmap[i]);
        for (int i = 0; i < points; i++) buf.putShort(waterLevel[i]);

        return buf.array();
    }

    /**
     * Deserialize chunk data from a byte array.
     */
    public static LODChunk deserialize(byte[] data) {
        ByteBuffer buf = ByteBuffer.wrap(data);
        buf.order(ByteOrder.BIG_ENDIAN);

        int cx = buf.getInt();
        int cz = buf.getInt();
        int levelOrd = buf.getInt();
        int res = buf.getInt();

        LODLevel level = LODLevel.values()[MathUtil.clamp(levelOrd, 0, LODLevel.values().length - 1)];
        LODChunk chunk = new LODChunk(cx, cz, level);
        int points = res * res;

        for (int i = 0; i < points && i < chunk.heightmap.length; i++) chunk.heightmap[i] = buf.getShort();
        for (int i = 0; i < points && i < chunk.colormap.length; i++) chunk.colormap[i] = buf.getInt();
        for (int i = 0; i < points && i < chunk.biomeData.length; i++) chunk.biomeData[i] = buf.getInt();
        for (int i = 0; i < points && i < chunk.lightmap.length; i++) chunk.lightmap[i] = buf.get();
        for (int i = 0; i < points && i < chunk.waterLevel.length; i++) chunk.waterLevel[i] = buf.getShort();

        chunk.populated = true;
        chunk.dirty = true;
        return chunk;
    }
}
