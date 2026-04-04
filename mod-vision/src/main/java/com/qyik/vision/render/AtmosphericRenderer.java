package com.qyik.vision.render;

import com.qyik.vision.config.VisionConfig;
import com.qyik.vision.util.ColorUtil;
import com.qyik.vision.util.MathUtil;

/**
 * Rayleigh scattering simulation for distant terrain rendering.
 * Provides atmospheric haze, sunrise/sunset tinting, exponential fog,
 * and mountain silhouette darkening.
 *
 * Integrates with the vanilla sky rendering system to ensure LOD terrain
 * blends seamlessly with the sky at the horizon.
 */
public class AtmosphericRenderer {

    /** Rayleigh scattering coefficients (blue scatters most). */
    private static final float RAYLEIGH_R = 5.8e-6f;
    private static final float RAYLEIGH_G = 13.5e-6f;
    private static final float RAYLEIGH_B = 33.1e-6f;

    /** Atmospheric density scale height in blocks. */
    private static final float SCALE_HEIGHT = 256.0f;

    /** Sea level Y for atmospheric calculations. */
    private static final float SEA_LEVEL = 63.0f;

    private final VisionConfig config;

    // Cached sky state (updated each frame)
    private int skyColor = ColorUtil.packRGB(135, 206, 235);
    private float sunAngle = 0.0f; // Radians, 0 = sunrise, PI/2 = noon
    private float sunDirX = 0.0f;
    private float sunDirY = 1.0f;
    private float sunDirZ = 0.0f;
    private long timeOfDay = 6000; // Noon default
    private int sunlightTint = ColorUtil.packRGB(255, 255, 250);

    public AtmosphericRenderer(VisionConfig config) {
        this.config = config;
    }

    /**
     * Update atmospheric state from current world conditions.
     * Should be called once per frame before rendering LOD chunks.
     *
     * @param vanillaSkyColor The sky color from Minecraft's renderer (ARGB)
     * @param worldTime       Current world time (0-24000)
     * @param skyAngle        Sky angle from WorldRenderer (0-1)
     */
    public void updateState(int vanillaSkyColor, long worldTime, float skyAngle) {
        this.skyColor = vanillaSkyColor;
        this.timeOfDay = worldTime;
        this.sunAngle = skyAngle * (float) (2.0 * Math.PI);

        // Calculate sun direction
        this.sunDirX = (float) -Math.cos(sunAngle);
        this.sunDirY = (float) Math.sin(sunAngle);
        this.sunDirZ = 0.3f; // Slight Z offset for more natural lighting

        float len = (float) Math.sqrt(sunDirX * sunDirX + sunDirY * sunDirY + sunDirZ * sunDirZ);
        sunDirX /= len;
        sunDirY /= len;
        sunDirZ /= len;

        // Calculate sunlight tint based on time of day
        this.sunlightTint = ColorUtil.getSunlightTint(worldTime);
    }

    /**
     * Calculate the atmospheric color for a terrain fragment.
     *
     * @param surfaceColor   Original surface color (ARGB)
     * @param worldX         Fragment world X position
     * @param worldY         Fragment world Y position (height)
     * @param worldZ         Fragment world Z position
     * @param cameraX        Camera X position
     * @param cameraY        Camera Y position
     * @param cameraZ        Camera Z position
     * @param maxDistance     Maximum LOD render distance in blocks
     * @return Atmospherically tinted color (ARGB)
     */
    public int calculateAtmosphericColor(int surfaceColor,
                                          float worldX, float worldY, float worldZ,
                                          float cameraX, float cameraY, float cameraZ,
                                          float maxDistance) {
        if (!config.isAtmosphericScattering()) {
            // Fall back to simple distance fog
            float dist = distance(worldX, worldZ, cameraX, cameraZ);
            float fogFactor = MathUtil.expSquaredFog(dist / maxDistance, config.getFogDensity());
            return ColorUtil.blend(surfaceColor, skyColor, fogFactor);
        }

        float distance = distance(worldX, worldZ, cameraX, cameraZ);
        float normalizedDist = distance / maxDistance;

        // 1. Rayleigh scattering - blue shift at distance
        int scattered = applyRayleighScattering(surfaceColor, normalizedDist);

        // 2. Exponential squared fog
        float fogDensity = config.getFogDensity();
        float fogFactor = MathUtil.expSquaredFog(normalizedDist, fogDensity * 2.0f);

        // 3. Height-based fog influence
        float heightInfluence = calculateHeightFogInfluence(worldY, cameraY);
        fogFactor = MathUtil.clamp(fogFactor * heightInfluence, 0.0f, 1.0f);

        // 4. Sunrise/sunset warm tinting
        int tinted = applySunlightTinting(scattered, normalizedDist);

        // 5. Mountain silhouette darkening
        int darkened = ColorUtil.applyHeightDarkening(tinted, worldY, distance, SEA_LEVEL);

        // 6. Final fog blend toward sky color
        return ColorUtil.blend(darkened, skyColor, fogFactor);
    }

    /**
     * Apply Rayleigh scattering approximation.
     * Blues scatter more, so distant objects appear blue-shifted.
     */
    private int applyRayleighScattering(int color, float normalizedDist) {
        // Scattering strength increases with distance
        float scatter = MathUtil.clamp(normalizedDist * 0.6f, 0.0f, 0.5f);

        // Rayleigh: blue scatters most, red least
        int r = ColorUtil.getRed(color);
        int g = ColorUtil.getGreen(color);
        int b = ColorUtil.getBlue(color);

        // Reduce red/green more than blue (inverse of Rayleigh coefficients)
        float rFactor = 1.0f - scatter * 0.4f;  // Red attenuated most
        float gFactor = 1.0f - scatter * 0.25f;  // Green intermediate
        float bFactor = 1.0f - scatter * 0.1f;   // Blue attenuated least

        // Add scattered sky light (blue-biased)
        float skyAdd = scatter * 0.3f;
        r = MathUtil.clamp(Math.round(r * rFactor + 140 * skyAdd), 0, 255);
        g = MathUtil.clamp(Math.round(g * gFactor + 170 * skyAdd), 0, 255);
        b = MathUtil.clamp(Math.round(b * bFactor + 220 * skyAdd), 0, 255);

        return ColorUtil.packARGB(ColorUtil.getAlpha(color), r, g, b);
    }

    /**
     * Apply sunrise/sunset warm color tinting.
     * At low sun angles, distant terrain gets warm orange/red tint.
     */
    private int applySunlightTinting(int color, float normalizedDist) {
        // Check if sun is near horizon (sunrise/sunset)
        float sunHeight = sunDirY;
        if (sunHeight > 0.3f || sunHeight < -0.1f) {
            // Sun is high or below horizon, minimal tinting
            return color;
        }

        // Tint strength based on how low the sun is and how far the terrain is
        float horizonFactor = 1.0f - MathUtil.clamp(sunHeight / 0.3f, 0.0f, 1.0f);
        float distFactor = MathUtil.clamp(normalizedDist * 2.0f, 0.0f, 1.0f);
        float tintStrength = horizonFactor * distFactor * 0.35f;

        return ColorUtil.blend(color, sunlightTint, tintStrength);
    }

    /**
     * Calculate height-based fog influence.
     * Low terrain (valleys) is foggier than mountains.
     * High camera positions see less fog on distant terrain.
     */
    private float calculateHeightFogInfluence(float terrainY, float cameraY) {
        // Below sea level: extra foggy
        if (terrainY < SEA_LEVEL) {
            return 1.2f;
        }

        // Height relative to camera
        float relativeHeight = terrainY - cameraY;

        // Higher terrain relative to camera = less fog
        if (relativeHeight > 50) {
            return MathUtil.clamp(1.0f - (relativeHeight - 50) / 200.0f, 0.5f, 1.0f);
        }

        // Lower terrain = more fog
        if (relativeHeight < -20) {
            return MathUtil.clamp(1.0f + Math.abs(relativeHeight + 20) / 100.0f, 1.0f, 1.5f);
        }

        return 1.0f;
    }

    /**
     * Get the fog color for a given view direction.
     * The fog color varies based on whether you're looking toward or away from the sun.
     *
     * @param viewDirX Normalized view direction X
     * @param viewDirZ Normalized view direction Z
     * @return Fog color ARGB
     */
    public int getFogColorForDirection(float viewDirX, float viewDirZ) {
        // Dot product with sun direction (horizontal only)
        float sunDot = viewDirX * sunDirX + viewDirZ * sunDirZ;

        // Looking toward sun = warmer fog color
        if (sunDot > 0.5f && sunDirY < 0.3f) {
            float warmth = (sunDot - 0.5f) * 2.0f * (1.0f - sunDirY / 0.3f);
            warmth = MathUtil.clamp(warmth, 0.0f, 1.0f);
            return ColorUtil.blend(skyColor, sunlightTint, warmth * 0.4f);
        }

        return skyColor;
    }

    /**
     * Get the exponential squared fog density curve value.
     *
     * @param distance       Distance from camera
     * @param maxDistance     Max render distance
     * @return Fog density factor (0 = clear, 1 = fully fogged)
     */
    public float getFogDensityCurve(float distance, float maxDistance) {
        return MathUtil.expSquaredFog(distance / maxDistance, config.getFogDensity() * 2.0f);
    }

    // --- Getters for shader uniforms ---

    public float getSunDirX() { return sunDirX; }
    public float getSunDirY() { return sunDirY; }
    public float getSunDirZ() { return sunDirZ; }
    public int getSkyColor() { return skyColor; }
    public int getSunlightTint() { return sunlightTint; }
    public float getSunAngle() { return sunAngle; }

    public float[] getSkyColorFloat() {
        return ColorUtil.toFloatArray(skyColor);
    }

    public float[] getSunColorFloat() {
        return ColorUtil.toFloatArray(sunlightTint);
    }

    private static float distance(float x1, float z1, float x2, float z2) {
        float dx = x2 - x1;
        float dz = z2 - z1;
        return (float) Math.sqrt(dx * dx + dz * dz);
    }
}
