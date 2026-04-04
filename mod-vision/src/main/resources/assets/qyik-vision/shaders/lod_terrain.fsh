#version 150 core

// Qyik 20:20 Vision - LOD Terrain Fragment Shader
// Applies biome coloring, Rayleigh scattering, exponential fog,
// directional lighting from the sun, and LOD transition alpha blending.

// Inputs from vertex shader
in vec4 vColor;
in vec3 vNormal;
in vec3 vWorldPos;
in float vFogFactor;
in float vDistance;
in float vAtmosphericDist;
in float vHeight;
in float vTransitionAlpha;

// Uniforms
uniform vec3 uCameraPos;
uniform vec3 uSkyColor;
uniform vec3 uSunDirection;
uniform vec3 uSunColor;
uniform float uFogDensity;
uniform float uTimeOfDay;
uniform int uAtmosphericEnabled;
uniform float uVanillaRenderDist;
uniform float uMaxLodDist;

// Output
out vec4 fragColor;

// --- Constants ---
const float SEA_LEVEL = 63.0;
const float PI = 3.14159265;

// Rayleigh scattering coefficients (normalized)
const vec3 RAYLEIGH_COEFF = vec3(5.8e-3, 13.5e-3, 33.1e-3);

/**
 * Compute Rayleigh scattering factor.
 * Blue light scatters more than red at distance, creating atmospheric blue haze.
 */
vec3 rayleighScattering(vec3 surfaceColor, float distance) {
    float scatter = clamp(distance * 0.6, 0.0, 0.5);

    // Attenuate each channel inversely proportional to Rayleigh coefficients
    // (red attenuated most at distance, blue least - inverse of scattering)
    float rFactor = 1.0 - scatter * 0.4;
    float gFactor = 1.0 - scatter * 0.25;
    float bFactor = 1.0 - scatter * 0.1;

    vec3 attenuated = surfaceColor * vec3(rFactor, gFactor, bFactor);

    // Add inscattered sky light (blue-biased ambient)
    float skyAdd = scatter * 0.3;
    vec3 inscattered = vec3(0.55, 0.67, 0.86) * skyAdd;

    return clamp(attenuated + inscattered, 0.0, 1.0);
}

/**
 * Compute sun contribution for directional lighting.
 * Creates warm highlights on sun-facing surfaces and cool shadows elsewhere.
 */
vec3 sunLighting(vec3 normal, vec3 baseColor) {
    float sunDot = max(dot(normal, uSunDirection), 0.0);

    // Ambient term (prevent fully dark surfaces)
    float ambient = 0.4;

    // Diffuse lighting from sun
    float diffuse = sunDot * 0.5;

    // Warm sun color contribution
    vec3 lit = baseColor * (ambient + diffuse);
    lit += uSunColor * sunDot * 0.08; // Subtle sun color tint on lit faces

    return clamp(lit, 0.0, 1.0);
}

/**
 * Compute sunset/sunrise warm tinting for distant terrain.
 * When the sun is near the horizon, distant terrain gets a warm orange glow.
 */
vec3 sunsetTinting(vec3 color, float atmosphericDist) {
    float sunHeight = uSunDirection.y;

    // Only apply near horizon (sunrise/sunset)
    if (sunHeight > 0.3 || sunHeight < -0.1) {
        return color;
    }

    float horizonFactor = 1.0 - clamp(sunHeight / 0.3, 0.0, 1.0);
    float distFactor = clamp(atmosphericDist * 2.0, 0.0, 1.0);
    float tintStrength = horizonFactor * distFactor * 0.35;

    vec3 warmTint = uSunColor * vec3(1.0, 0.7, 0.4); // Warm orange
    return mix(color, warmTint, tintStrength);
}

/**
 * Mountain silhouette darkening.
 * High terrain at great distance appears darker due to atmospheric absorption.
 */
vec3 heightDarkening(vec3 color, float height, float distance) {
    float heightAboveSea = max(0.0, height - SEA_LEVEL);
    float heightFactor = clamp(heightAboveSea / 128.0, 0.0, 1.0);
    float distFactor = clamp(distance / (uMaxLodDist * 0.8), 0.0, 1.0);
    float darkening = 1.0 - (heightFactor * distFactor * 0.25);
    return color * darkening;
}

void main() {
    vec3 baseColor = vColor.rgb;
    float alpha = vColor.a;

    // Normalize the interpolated normal
    vec3 normal = normalize(vNormal);

    // Apply directional sun lighting
    vec3 litColor = sunLighting(normal, baseColor);

    if (uAtmosphericEnabled == 1) {
        // Full atmospheric pipeline

        // 1. Rayleigh scattering (blue shift at distance)
        litColor = rayleighScattering(litColor, vAtmosphericDist);

        // 2. Sunset/sunrise warm tinting
        litColor = sunsetTinting(litColor, vAtmosphericDist);

        // 3. Mountain silhouette darkening
        litColor = heightDarkening(litColor, vHeight, vDistance);

        // 4. Final fog blend toward sky color
        litColor = mix(litColor, uSkyColor, vFogFactor);
    } else {
        // Simple distance fog only
        litColor = mix(litColor, uSkyColor, vFogFactor);
    }

    // LOD transition alpha: fade in at vanilla/LOD boundary
    // At the very edge, alpha starts at 0 and ramps to 1
    alpha *= vTransitionAlpha;

    // Slight gamma correction for more natural appearance
    litColor = pow(litColor, vec3(1.0 / 1.1));

    fragColor = vec4(litColor, alpha);
}
