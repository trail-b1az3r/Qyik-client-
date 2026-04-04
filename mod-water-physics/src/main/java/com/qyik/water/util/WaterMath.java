package com.qyik.water.util;

import org.joml.Vector3f;

/**
 * Mathematical utilities for the water physics simulation and rendering.
 * Includes 2D FFT for efficient wave computation, vector math for normals,
 * Fresnel equations, and noise functions for ambient water motion.
 */
public final class WaterMath {

    private WaterMath() {} // utility class

    // ========================================================================
    // 2D FFT (Fast Fourier Transform) for efficient wave computation
    // ========================================================================

    /**
     * Computes the 2D FFT of a real-valued grid in-place.
     * Input: real[width * height], output: complex pairs [re, im, re, im, ...]
     * Uses the Cooley-Tukey radix-2 algorithm.
     *
     * @param real   input real values (overwritten with result)
     * @param imag   output imaginary values (must be pre-allocated and zeroed)
     * @param width  grid width (must be power of 2)
     * @param height grid height (must be power of 2)
     * @param inverse true for inverse FFT
     */
    public static void fft2D(double[] real, double[] imag, int width, int height, boolean inverse) {
        // Row-wise FFT
        double[] rowReal = new double[width];
        double[] rowImag = new double[width];
        for (int y = 0; y < height; y++) {
            System.arraycopy(real, y * width, rowReal, 0, width);
            System.arraycopy(imag, y * width, rowImag, 0, width);
            fft1D(rowReal, rowImag, inverse);
            System.arraycopy(rowReal, 0, real, y * width, width);
            System.arraycopy(rowImag, 0, imag, y * width, width);
        }

        // Column-wise FFT
        double[] colReal = new double[height];
        double[] colImag = new double[height];
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                colReal[y] = real[y * width + x];
                colImag[y] = imag[y * width + x];
            }
            fft1D(colReal, colImag, inverse);
            for (int y = 0; y < height; y++) {
                real[y * width + x] = colReal[y];
                imag[y * width + x] = colImag[y];
            }
        }

        // Normalize for inverse FFT
        if (inverse) {
            double scale = 1.0 / (width * height);
            for (int i = 0; i < width * height; i++) {
                real[i] *= scale;
                imag[i] *= scale;
            }
        }
    }

    /**
     * In-place 1D FFT using Cooley-Tukey radix-2 decimation-in-time.
     * Length must be a power of 2.
     */
    public static void fft1D(double[] real, double[] imag, boolean inverse) {
        int n = real.length;
        if (n <= 1) return;

        // Bit-reversal permutation
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            while ((j & bit) != 0) {
                j ^= bit;
                bit >>= 1;
            }
            j ^= bit;
            if (i < j) {
                double tmpR = real[i]; real[i] = real[j]; real[j] = tmpR;
                double tmpI = imag[i]; imag[i] = imag[j]; imag[j] = tmpI;
            }
        }

        // Butterfly operations
        for (int len = 2; len <= n; len <<= 1) {
            double angle = 2.0 * Math.PI / len * (inverse ? -1.0 : 1.0);
            double wRe = Math.cos(angle);
            double wIm = Math.sin(angle);

            for (int i = 0; i < n; i += len) {
                double curRe = 1.0, curIm = 0.0;
                for (int j = 0; j < len / 2; j++) {
                    int u = i + j;
                    int v = i + j + len / 2;

                    double tRe = curRe * real[v] - curIm * imag[v];
                    double tIm = curRe * imag[v] + curIm * real[v];

                    real[v] = real[u] - tRe;
                    imag[v] = imag[u] - tIm;
                    real[u] = real[u] + tRe;
                    imag[u] = imag[u] + tIm;

                    double newCurRe = curRe * wRe - curIm * wIm;
                    curIm = curRe * wIm + curIm * wRe;
                    curRe = newCurRe;
                }
            }
        }
    }

    // ========================================================================
    // Vector Math for Wave Normals
    // ========================================================================

    /**
     * Computes the surface normal from a height field gradient.
     * Normal = normalize(-dh/dx, 1, -dh/dz)
     *
     * @param dhdx partial derivative of height w.r.t. x
     * @param dhdz partial derivative of height w.r.t. z
     * @return normalized surface normal
     */
    public static Vector3f computeNormal(float dhdx, float dhdz) {
        Vector3f normal = new Vector3f(-dhdx, 1.0f, -dhdz);
        normal.normalize();
        return normal;
    }

    /**
     * Computes the tangent and bitangent vectors for a wave surface point.
     * Useful for tangent-space normal mapping.
     *
     * @param dhdx  height gradient in X
     * @param dhdz  height gradient in Z
     * @param tangent   output tangent vector
     * @param bitangent output bitangent vector
     */
    public static void computeTangentFrame(float dhdx, float dhdz,
                                           Vector3f tangent, Vector3f bitangent) {
        tangent.set(1.0f, dhdx, 0.0f).normalize();
        bitangent.set(0.0f, dhdz, 1.0f).normalize();
    }

    // ========================================================================
    // Fresnel Equations
    // ========================================================================

    /**
     * Schlick's approximation of the Fresnel reflection coefficient.
     * F = R0 + (1 - R0) * (1 - cos(theta))^5
     *
     * @param cosTheta cosine of the angle between view direction and normal
     * @param iorFrom  index of refraction of the medium the ray is coming from (air = 1.0)
     * @param iorTo    index of refraction of the medium the ray is entering (water = 1.333)
     * @return Fresnel reflection coefficient [0, 1]
     */
    public static float fresnelSchlick(float cosTheta, float iorFrom, float iorTo) {
        float r0 = (iorFrom - iorTo) / (iorFrom + iorTo);
        r0 = r0 * r0;
        float oneMinusCos = 1.0f - Math.max(0, cosTheta);
        float oneMinusCos5 = oneMinusCos * oneMinusCos * oneMinusCos * oneMinusCos * oneMinusCos;
        return r0 + (1.0f - r0) * oneMinusCos5;
    }

    /**
     * Exact Fresnel equations for unpolarized light.
     *
     * @param cosIncident cosine of incidence angle
     * @param iorFrom     IOR of incoming medium
     * @param iorTo       IOR of outgoing medium
     * @return reflection coefficient [0, 1]
     */
    public static float fresnelExact(float cosIncident, float iorFrom, float iorTo) {
        float sinIncident = (float) Math.sqrt(1.0 - cosIncident * cosIncident);
        float sinRefracted = iorFrom / iorTo * sinIncident;

        if (sinRefracted >= 1.0f) {
            return 1.0f; // total internal reflection
        }

        float cosRefracted = (float) Math.sqrt(1.0 - sinRefracted * sinRefracted);

        float rs = (iorFrom * cosIncident - iorTo * cosRefracted) /
                   (iorFrom * cosIncident + iorTo * cosRefracted);
        float rp = (iorTo * cosIncident - iorFrom * cosRefracted) /
                   (iorTo * cosIncident + iorFrom * cosRefracted);

        return (rs * rs + rp * rp) * 0.5f;
    }

    // ========================================================================
    // Noise Functions for Ambient Water Motion
    // ========================================================================

    /**
     * Improved Perlin noise in 2D.
     * Used for subtle ambient water surface detail and foam variation.
     */
    public static double perlinNoise2D(double x, double y) {
        int xi = (int) Math.floor(x) & 255;
        int yi = (int) Math.floor(y) & 255;
        double xf = x - Math.floor(x);
        double yf = y - Math.floor(y);

        double u = fade(xf);
        double v = fade(yf);

        int aa = PERM[PERM[xi] + yi];
        int ab = PERM[PERM[xi] + yi + 1];
        int ba = PERM[PERM[xi + 1] + yi];
        int bb = PERM[PERM[xi + 1] + yi + 1];

        double x1 = lerp(grad2D(aa, xf, yf), grad2D(ba, xf - 1, yf), u);
        double x2 = lerp(grad2D(ab, xf, yf - 1), grad2D(bb, xf - 1, yf - 1), u);

        return lerp(x1, x2, v);
    }

    /**
     * Fractal Brownian Motion (fBm) using Perlin noise.
     * Creates natural-looking turbulent water detail.
     *
     * @param x       position X
     * @param y       position Y
     * @param octaves number of octaves (detail layers)
     * @param lacunarity frequency multiplier per octave (typically 2.0)
     * @param gain    amplitude multiplier per octave (typically 0.5)
     * @return noise value approximately in [-1, 1]
     */
    public static double fbm2D(double x, double y, int octaves, double lacunarity, double gain) {
        double sum = 0.0;
        double amplitude = 1.0;
        double frequency = 1.0;
        double maxAmplitude = 0.0;

        for (int i = 0; i < octaves; i++) {
            sum += perlinNoise2D(x * frequency, y * frequency) * amplitude;
            maxAmplitude += amplitude;
            amplitude *= gain;
            frequency *= lacunarity;
        }

        return sum / maxAmplitude;
    }

    /**
     * Simple hash-based value noise for quick random-looking patterns.
     */
    public static double valueNoise2D(double x, double y) {
        int ix = (int) Math.floor(x);
        int iy = (int) Math.floor(y);
        double fx = x - ix;
        double fy = y - iy;
        fx = fx * fx * (3.0 - 2.0 * fx); // smoothstep
        fy = fy * fy * (3.0 - 2.0 * fy);

        double n00 = hashFloat(ix, iy);
        double n10 = hashFloat(ix + 1, iy);
        double n01 = hashFloat(ix, iy + 1);
        double n11 = hashFloat(ix + 1, iy + 1);

        return lerp(lerp(n00, n10, fx), lerp(n01, n11, fx), fy);
    }

    // ========================================================================
    // Helper Functions
    // ========================================================================

    private static double fade(double t) {
        return t * t * t * (t * (t * 6 - 15) + 10);
    }

    private static double lerp(double a, double b, double t) {
        return a + t * (b - a);
    }

    private static double grad2D(int hash, double x, double y) {
        int h = hash & 3;
        double u = h < 2 ? x : y;
        double v = h < 2 ? y : x;
        return ((h & 1) == 0 ? u : -u) + ((h & 2) == 0 ? v : -v);
    }

    private static double hashFloat(int x, int y) {
        int n = x * 374761393 + y * 668265263;
        n = (n ^ (n >> 13)) * 1274126177;
        return (n & 0x7fffffff) / (double) 0x7fffffff;
    }

    /**
     * Checks if a number is a power of 2.
     */
    public static boolean isPowerOfTwo(int n) {
        return n > 0 && (n & (n - 1)) == 0;
    }

    /**
     * Returns the next power of 2 >= n.
     */
    public static int nextPowerOfTwo(int n) {
        n--;
        n |= n >> 1;
        n |= n >> 2;
        n |= n >> 4;
        n |= n >> 8;
        n |= n >> 16;
        return n + 1;
    }

    // Permutation table for Perlin noise (doubled for wrapping)
    private static final int[] PERM = new int[512];
    static {
        int[] p = {
            151,160,137,91,90,15,131,13,201,95,96,53,194,233,7,225,140,36,103,30,
            69,142,8,99,37,240,21,10,23,190,6,148,247,120,234,75,0,26,197,62,94,
            252,219,203,117,35,11,32,57,177,33,88,237,149,56,87,174,20,125,136,171,
            168,68,175,74,165,71,134,139,48,27,166,77,146,158,231,83,111,229,122,
            60,211,133,230,220,105,92,41,55,46,245,40,244,102,143,54,65,25,63,161,
            1,216,80,73,209,76,132,187,208,89,18,169,200,196,135,130,116,188,159,
            86,164,100,109,198,173,186,3,64,52,217,226,250,124,123,5,202,38,147,
            118,126,255,82,85,212,207,206,59,227,47,16,58,17,182,189,28,42,223,183,
            170,213,119,248,152,2,44,154,163,70,221,153,101,155,167,43,172,9,129,
            22,39,253,19,98,108,110,79,113,224,232,178,185,112,104,218,246,97,228,
            251,34,242,193,238,210,144,12,191,179,162,241,81,51,145,235,249,14,239,
            107,49,192,214,31,181,199,106,157,184,84,204,176,115,121,50,45,127,4,
            150,254,138,236,205,93,222,114,67,29,24,72,243,141,128,195,78,66,215,
            61,156,180
        };
        for (int i = 0; i < 256; i++) {
            PERM[i] = p[i];
            PERM[i + 256] = p[i];
        }
    }
}
