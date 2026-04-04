#version 150

// Qyik Water Physics - Caustic Fragment Shader
// Projects animated caustic light patterns onto underwater terrain.
// Uses wave normal refraction to determine light convergence patterns,
// combined with procedural noise for organic caustic shapes.
// Intensity decreases with depth via Beer's law absorption.

uniform float time;
uniform float causticIntensity;
uniform vec3 sunDirection;
uniform sampler2D waveHeightMap;
uniform vec2 gridOrigin;
uniform vec2 gridSize;

in vec3 vWorldPos;
in vec3 vViewPos;
in vec2 vTexCoord;
in vec4 vColor;
in float vWaterDepth;
in float vCausticIntensity;
in vec2 vWaveUV;

out vec4 fragColor;

#moj_import <wave_common.glsl>

// Maximum depth at which caustics are visible
const float MAX_CAUSTIC_DEPTH = 16.0;

// Water absorption coefficients (Beer's law, per channel)
// Red absorbed fastest, blue least = underwater blue tint
const vec3 WATER_ABSORPTION = vec3(0.45, 0.09, 0.04);

// Caustic light color (sun-tinted)
const vec3 CAUSTIC_COLOR_WARM = vec3(1.0, 0.95, 0.85);
const vec3 CAUSTIC_COLOR_COOL = vec3(0.7, 0.85, 1.0);

void main() {
    // Early out if too deep for caustics
    if (vWaterDepth > MAX_CAUSTIC_DEPTH || vWaterDepth < 0.01) {
        discard;
    }

    // ---- Depth-based attenuation ----
    // Light intensity decreases exponentially with depth
    float depthFade = exp(-vWaterDepth * 0.15);
    // Additional linear falloff at the edge of range
    depthFade *= 1.0 - smoothstep(MAX_CAUSTIC_DEPTH * 0.7, MAX_CAUSTIC_DEPTH, vWaterDepth);

    if (depthFade < 0.01) {
        discard;
    }

    // ---- Wave-driven refraction offset ----
    // Light rays are bent by the water surface normal via Snell's law
    // At shallow angles this produces the classic dancing caustic pattern
    vec3 waveNormal = getWaveNormal(waveHeightMap, vWaveUV, gridSize);

    // Refraction offset: deeper surfaces see more spread-out caustics
    // because the refracted rays travel further before hitting the floor
    float refractionSpread = vWaterDepth / 1.333;
    vec2 refractOffset = waveNormal.xz * refractionSpread * 0.3;

    // World-space UV for caustic pattern sampling, offset by refraction
    vec2 causticUV = vWorldPos.xz + refractOffset;

    // ---- Layered caustic pattern ----
    // Two caustic layers at different scales for visual complexity
    float caustic1 = getCausticPattern(causticUV * 0.5, time);
    float caustic2 = getCausticPattern(causticUV * 0.8 + vec2(17.3, 31.7), time * 0.7);

    // Combine layers: use min for the sharp intersecting lines look
    // that real caustics exhibit
    float causticBase = min(caustic1, caustic2);

    // Sharpen: real caustics have bright concentrated lines with dark gaps
    float caustic = pow(causticBase, 0.5);

    // Modulate by wave-curvature intensity from vertex shader
    // Concave wave surfaces focus light more strongly
    caustic *= vCausticIntensity;

    // Apply user-configurable intensity
    caustic *= causticIntensity;

    // ---- Depth-dependent color ----
    // Shallow caustics are warm (sun color), deep ones shift to blue
    // due to Beer's law absorption
    vec3 transmittance = beersLaw(WATER_ABSORPTION, vWaterDepth);
    vec3 causticColor = mix(CAUSTIC_COLOR_COOL, CAUSTIC_COLOR_WARM, transmittance);

    // ---- Sun angle modulation ----
    // Caustics are strongest when sun is overhead (light enters water more directly)
    float sunElevation = max(sunDirection.y, 0.0);
    float sunFactor = smoothstep(0.0, 0.5, sunElevation);
    caustic *= sunFactor;

    // ---- Combine ----
    float finalIntensity = caustic * depthFade;

    // Clamp to reasonable range
    finalIntensity = clamp(finalIntensity, 0.0, 1.2);

    // Output as additive overlay
    // The caustic color is multiplied by intensity and blended additively
    // with the existing underwater surface color by the blending mode
    float alpha = finalIntensity * 0.8;

    if (alpha < 0.01) {
        discard;
    }

    fragColor = vec4(causticColor * finalIntensity, alpha);
}
