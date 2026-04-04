package com.qyik.vision.util;

/**
 * Color utility functions for LOD rendering.
 * Handles ARGB packing/unpacking, blending, HSV conversion, and atmospheric color math.
 */
public final class ColorUtil {

    private ColorUtil() {}

    // --- ARGB Packing/Unpacking ---

    public static int packARGB(int a, int r, int g, int b) {
        return ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    public static int packRGB(int r, int g, int b) {
        return packARGB(255, r, g, b);
    }

    public static int getAlpha(int argb) {
        return (argb >> 24) & 0xFF;
    }

    public static int getRed(int argb) {
        return (argb >> 16) & 0xFF;
    }

    public static int getGreen(int argb) {
        return (argb >> 8) & 0xFF;
    }

    public static int getBlue(int argb) {
        return argb & 0xFF;
    }

    /**
     * Convert ARGB int to float array [r, g, b, a] in range [0, 1].
     */
    public static float[] toFloatArray(int argb) {
        return new float[] {
            getRed(argb) / 255.0f,
            getGreen(argb) / 255.0f,
            getBlue(argb) / 255.0f,
            getAlpha(argb) / 255.0f
        };
    }

    // --- Color Blending ---

    /**
     * Blend two ARGB colors by a factor (0.0 = colorA, 1.0 = colorB).
     */
    public static int blend(int colorA, int colorB, float factor) {
        float inv = 1.0f - factor;
        int a = Math.round(getAlpha(colorA) * inv + getAlpha(colorB) * factor);
        int r = Math.round(getRed(colorA) * inv + getRed(colorB) * factor);
        int g = Math.round(getGreen(colorA) * inv + getGreen(colorB) * factor);
        int b = Math.round(getBlue(colorA) * inv + getBlue(colorB) * factor);
        return packARGB(
            MathUtil.clamp(a, 0, 255),
            MathUtil.clamp(r, 0, 255),
            MathUtil.clamp(g, 0, 255),
            MathUtil.clamp(b, 0, 255)
        );
    }

    /**
     * Average multiple ARGB colors (used for biome blending).
     */
    public static int average(int... colors) {
        if (colors.length == 0) return 0;
        if (colors.length == 1) return colors[0];

        int totalA = 0, totalR = 0, totalG = 0, totalB = 0;
        for (int c : colors) {
            totalA += getAlpha(c);
            totalR += getRed(c);
            totalG += getGreen(c);
            totalB += getBlue(c);
        }
        int n = colors.length;
        return packARGB(totalA / n, totalR / n, totalG / n, totalB / n);
    }

    /**
     * Multiply color by a scalar brightness factor.
     */
    public static int multiply(int argb, float brightness) {
        int a = getAlpha(argb);
        int r = MathUtil.clamp(Math.round(getRed(argb) * brightness), 0, 255);
        int g = MathUtil.clamp(Math.round(getGreen(argb) * brightness), 0, 255);
        int b = MathUtil.clamp(Math.round(getBlue(argb) * brightness), 0, 255);
        return packARGB(a, r, g, b);
    }

    // --- HSV Conversion ---

    /**
     * Convert RGB to HSV.
     * @return float[3] = {hue [0-360], saturation [0-1], value [0-1]}
     */
    public static float[] rgbToHsv(int r, int g, int b) {
        float rf = r / 255.0f;
        float gf = g / 255.0f;
        float bf = b / 255.0f;

        float max = Math.max(rf, Math.max(gf, bf));
        float min = Math.min(rf, Math.min(gf, bf));
        float delta = max - min;

        float hue = 0;
        if (delta > 0.0001f) {
            if (max == rf) {
                hue = 60.0f * (((gf - bf) / delta) % 6.0f);
            } else if (max == gf) {
                hue = 60.0f * (((bf - rf) / delta) + 2.0f);
            } else {
                hue = 60.0f * (((rf - gf) / delta) + 4.0f);
            }
        }
        if (hue < 0) hue += 360.0f;

        float saturation = (max > 0.0001f) ? (delta / max) : 0.0f;
        return new float[] { hue, saturation, max };
    }

    /**
     * Convert HSV to packed RGB.
     * @param h Hue [0-360]
     * @param s Saturation [0-1]
     * @param v Value [0-1]
     */
    public static int hsvToRgb(float h, float s, float v) {
        float c = v * s;
        float x = c * (1.0f - Math.abs((h / 60.0f) % 2.0f - 1.0f));
        float m = v - c;

        float r, g, b;
        if (h < 60)       { r = c; g = x; b = 0; }
        else if (h < 120) { r = x; g = c; b = 0; }
        else if (h < 180) { r = 0; g = c; b = x; }
        else if (h < 240) { r = 0; g = x; b = c; }
        else if (h < 300) { r = x; g = 0; b = c; }
        else              { r = c; g = 0; b = x; }

        return packRGB(
            Math.round((r + m) * 255),
            Math.round((g + m) * 255),
            Math.round((b + m) * 255)
        );
    }

    // --- Atmospheric Color Calculations ---

    /**
     * Apply Rayleigh-like atmospheric scattering tint to a surface color.
     * At greater distances, colors shift toward blue/gray haze.
     *
     * @param surfaceColor  Original surface ARGB color
     * @param skyColor      Current sky ARGB color
     * @param distance      Distance from camera in blocks
     * @param maxDistance    Maximum LOD render distance
     * @param fogDensity    Fog density multiplier
     * @return Atmospherically tinted color
     */
    public static int applyAtmosphericScattering(int surfaceColor, int skyColor,
                                                  float distance, float maxDistance,
                                                  float fogDensity) {
        // Exponential squared fog factor
        float fogFactor = MathUtil.expSquaredFog(distance / maxDistance, fogDensity * 2.5f);
        fogFactor = MathUtil.clamp(fogFactor, 0.0f, 1.0f);

        // Rayleigh scattering: blues scatter more, so distant objects appear blue-shifted
        float rayleighShift = fogFactor * 0.15f;
        int shifted = blend(surfaceColor, packRGB(140, 170, 220), rayleighShift);

        // Then blend with sky color for distance fog
        return blend(shifted, skyColor, fogFactor);
    }

    /**
     * Calculate sunrise/sunset tint color based on sun angle.
     *
     * @param timeOfDay Minecraft time of day (0-24000)
     * @return ARGB tint color (warm oranges at sunset, cool blues at night)
     */
    public static int getSunlightTint(long timeOfDay) {
        // Normalize time to 0-1 cycle
        float t = (timeOfDay % 24000) / 24000.0f;

        // Key times: sunrise ~0.0, noon ~0.25, sunset ~0.5, midnight ~0.75
        if (t < 0.02f || t > 0.98f) {
            // Sunrise - warm orange
            float sunriseT = (t < 0.5f) ? t / 0.02f : (1.0f - t) / 0.02f;
            return blend(packRGB(255, 255, 255), packRGB(255, 160, 60), sunriseT);
        } else if (t > 0.23f && t < 0.27f) {
            // Noon - white/neutral
            return packRGB(255, 255, 245);
        } else if (t > 0.48f && t < 0.52f) {
            // Sunset - warm red-orange
            float sunsetT = 1.0f - Math.abs(t - 0.50f) / 0.02f;
            sunsetT = MathUtil.clamp(sunsetT, 0.0f, 1.0f);
            return blend(packRGB(255, 255, 220), packRGB(255, 100, 50), sunsetT);
        } else if (t > 0.55f && t < 0.95f) {
            // Night - dark blue tint
            float nightT = MathUtil.smoothstep(0.55f, 0.65f, t) * (1.0f - MathUtil.smoothstep(0.85f, 0.95f, t));
            return blend(packRGB(200, 200, 220), packRGB(40, 50, 80), nightT);
        }

        // Default daylight
        return packRGB(255, 255, 250);
    }

    /**
     * Apply height-based darkening for mountain silhouette effects.
     * Higher terrain at greater distance appears darker (atmospheric absorption).
     *
     * @param color      Base color
     * @param height     Y-level of terrain
     * @param distance   Distance from camera
     * @param seaLevel   Sea level Y
     * @return Darkened color
     */
    public static int applyHeightDarkening(int color, float height, float distance, float seaLevel) {
        float heightAboveSea = Math.max(0, height - seaLevel);
        float heightFactor = MathUtil.clamp(heightAboveSea / 128.0f, 0.0f, 1.0f);
        float distFactor = MathUtil.clamp(distance / 4096.0f, 0.0f, 1.0f);
        float darkening = 1.0f - (heightFactor * distFactor * 0.3f);
        return multiply(color, darkening);
    }

    /**
     * Interpolate biome colors based on temperature and humidity.
     * Uses Minecraft's grass color gradient approximation.
     *
     * @param temperature 0.0 = cold, 1.0 = hot
     * @param humidity    0.0 = dry, 1.0 = wet
     * @return Grass color ARGB
     */
    public static int getGrassColorFromClimate(float temperature, float humidity) {
        // Clamp humidity based on temperature (Minecraft's triangular gradient)
        humidity = humidity * temperature;
        temperature = MathUtil.clamp(temperature, 0.0f, 1.0f);
        humidity = MathUtil.clamp(humidity, 0.0f, 1.0f);

        // Approximate Minecraft's grass color map
        // Cold+dry = brown/yellow, hot+wet = deep green, moderate = medium green
        int r = Math.round(MathUtil.lerp(200, 50, humidity) * MathUtil.lerp(0.9f, 1.0f, temperature));
        int g = Math.round(MathUtil.lerp(170, 200, humidity) * MathUtil.lerp(0.7f, 1.0f, temperature));
        int b = Math.round(MathUtil.lerp(50, 30, humidity) * MathUtil.lerp(0.8f, 1.0f, temperature));

        return packRGB(
            MathUtil.clamp(r, 0, 255),
            MathUtil.clamp(g, 0, 255),
            MathUtil.clamp(b, 0, 255)
        );
    }
}
