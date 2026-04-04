package com.qyik.vision.util;

import org.joml.FrustumIntersection;
import org.joml.Matrix4f;

/**
 * Math utilities optimized for LOD rendering calculations.
 * Provides interpolation, clamping, frustum testing, and distance operations.
 */
public final class MathUtil {

    private MathUtil() {}

    /**
     * Linear interpolation between two values.
     */
    public static float lerp(float a, float b, float t) {
        return a + t * (b - a);
    }

    /**
     * Double-precision linear interpolation.
     */
    public static double lerp(double a, double b, double t) {
        return a + t * (b - a);
    }

    /**
     * Hermite smoothstep interpolation (smooth ease in/out).
     * Returns 0 for t<=0, 1 for t>=1, smooth curve between.
     */
    public static float smoothstep(float edge0, float edge1, float x) {
        float t = clamp((x - edge0) / (edge1 - edge0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    /**
     * Ken Perlin's improved smoothstep (smootherstep).
     * Has zero first AND second derivatives at boundaries.
     */
    public static float smootherstep(float edge0, float edge1, float x) {
        float t = clamp((x - edge0) / (edge1 - edge0), 0.0f, 1.0f);
        return t * t * t * (t * (t * 6.0f - 15.0f) + 10.0f);
    }

    /**
     * Clamp a float between min and max.
     */
    public static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    /**
     * Clamp an int between min and max.
     */
    public static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /**
     * Clamp a double between min and max.
     */
    public static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    /**
     * Bilinear interpolation between four corner values.
     *
     * @param v00 Value at (0,0)
     * @param v10 Value at (1,0)
     * @param v01 Value at (0,1)
     * @param v11 Value at (1,1)
     * @param tx  Interpolation factor along X (0..1)
     * @param ty  Interpolation factor along Y (0..1)
     */
    public static float bilinearInterp(float v00, float v10, float v01, float v11, float tx, float ty) {
        float a = lerp(v00, v10, tx);
        float b = lerp(v01, v11, tx);
        return lerp(a, b, ty);
    }

    /**
     * Squared distance between two 3D points.
     * Avoids sqrt for distance comparisons.
     */
    public static double distanceSquared(double x1, double y1, double z1, double x2, double y2, double z2) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double dz = z2 - z1;
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * Squared horizontal distance (ignoring Y) between two points.
     * Used for LOD level selection where vertical distance is irrelevant.
     */
    public static double horizontalDistanceSquared(double x1, double z1, double x2, double z2) {
        double dx = x2 - x1;
        double dz = z2 - z1;
        return dx * dx + dz * dz;
    }

    /**
     * Tests whether an axis-aligned bounding box intersects with the view frustum.
     *
     * @param frustum The frustum intersection tester
     * @param minX    AABB min X
     * @param minY    AABB min Y
     * @param minZ    AABB min Z
     * @param maxX    AABB max X
     * @param maxY    AABB max Y
     * @param maxZ    AABB max Z
     * @return true if the AABB is at least partially inside the frustum
     */
    public static boolean frustumTestAABB(FrustumIntersection frustum,
                                          float minX, float minY, float minZ,
                                          float maxX, float maxY, float maxZ) {
        return frustum.testAab(minX, minY, minZ, maxX, maxY, maxZ);
    }

    /**
     * Creates a FrustumIntersection from a combined model-view-projection matrix.
     */
    public static FrustumIntersection createFrustum(Matrix4f mvpMatrix) {
        return new FrustumIntersection(mvpMatrix);
    }

    /**
     * Convert chunk coordinates to block coordinates (center of chunk).
     */
    public static int chunkToBlockCenter(int chunkCoord) {
        return (chunkCoord << 4) + 8;
    }

    /**
     * Convert block coordinates to chunk coordinates.
     */
    public static int blockToChunk(int blockCoord) {
        return blockCoord >> 4;
    }

    /**
     * Convert chunk coordinates to region coordinates.
     */
    public static int chunkToRegion(int chunkCoord) {
        return chunkCoord >> 5;
    }

    /**
     * Fast integer floor division (handles negatives correctly unlike Java's /).
     */
    public static int floorDiv(int a, int b) {
        return Math.floorDiv(a, b);
    }

    /**
     * Exponential squared fog factor (matches OpenGL fog model).
     * Returns 0.0 at distance=0, approaches 1.0 at large distances.
     *
     * @param distance Distance from camera
     * @param density  Fog density parameter
     * @return Fog factor in [0, 1]
     */
    public static float expSquaredFog(float distance, float density) {
        float exponent = distance * density;
        return 1.0f - (float) Math.exp(-(exponent * exponent));
    }

    /**
     * Normalize an angle to the range [0, 2*PI).
     */
    public static float normalizeAngle(float angle) {
        float TWO_PI = (float) (2.0 * Math.PI);
        angle = angle % TWO_PI;
        if (angle < 0) angle += TWO_PI;
        return angle;
    }

    /**
     * Pack two shorts into one int for hash map keys.
     */
    public static int packInts(int x, int z) {
        return (x & 0xFFFF) | ((z & 0xFFFF) << 16);
    }

    /**
     * Pack two ints into a long for hash map keys (full range).
     */
    public static long packLong(int x, int z) {
        return ((long) x & 0xFFFFFFFFL) | (((long) z & 0xFFFFFFFFL) << 32);
    }

    /**
     * Unpack X from a packed long.
     */
    public static int unpackLongX(long packed) {
        return (int) packed;
    }

    /**
     * Unpack Z from a packed long.
     */
    public static int unpackLongZ(long packed) {
        return (int) (packed >> 32);
    }
}
