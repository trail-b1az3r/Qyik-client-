#version 150 core

// Qyik 20:20 Vision - LOD Terrain Vertex Shader
// Transforms LOD terrain vertices, calculates fog and atmospheric distance,
// passes biome color and normal data to the fragment shader.

// Vertex attributes
in vec3 aPosition;   // World-space position
in vec4 aColor;      // Biome-tinted vertex color (RGBA, normalized unsigned byte)
in vec3 aNormal;     // Surface normal (signed normalized byte)
in float aFogWeight; // Pre-computed fog weight hint from mesh builder

// Uniforms
uniform mat4 uModelViewProj;    // Combined model-view-projection matrix
uniform mat4 uModelView;        // Model-view matrix (for eye-space calculations)
uniform vec3 uCameraPos;        // Camera world position
uniform float uFogStart;        // Fog start distance (blocks)
uniform float uFogEnd;          // Fog end distance (blocks)
uniform float uFogDensity;      // Fog density multiplier
uniform float uVanillaRenderDist; // Vanilla render distance (blocks)
uniform float uMaxLodDist;      // Maximum LOD render distance (blocks)
uniform float uTimeOfDay;       // Normalized time of day [0, 1]

// Outputs to fragment shader
out vec4 vColor;          // Biome vertex color
out vec3 vNormal;         // World-space normal
out vec3 vWorldPos;       // World-space position
out float vFogFactor;     // Computed fog factor [0=clear, 1=fogged]
out float vDistance;       // Distance from camera (blocks)
out float vAtmosphericDist; // Normalized atmospheric distance [0, 1]
out float vHeight;        // Y position for height-based effects
out float vTransitionAlpha; // Alpha for LOD transition blending [0, 1]

void main() {
    // Transform to clip space
    gl_Position = uModelViewProj * vec4(aPosition, 1.0);

    // Pass through vertex data
    vColor = aColor;
    vNormal = aNormal;
    vWorldPos = aPosition;
    vHeight = aPosition.y;

    // Calculate horizontal distance from camera
    vec2 horizontalDelta = aPosition.xz - uCameraPos.xz;
    float horizontalDist = length(horizontalDelta);
    vDistance = horizontalDist;

    // Normalized atmospheric distance (0 at camera, 1 at max LOD distance)
    vAtmosphericDist = clamp(horizontalDist / uMaxLodDist, 0.0, 1.0);

    // Exponential squared fog
    float fogNormDist = (horizontalDist - uFogStart) / (uFogEnd - uFogStart);
    fogNormDist = clamp(fogNormDist, 0.0, 1.0);
    float fogExponent = fogNormDist * uFogDensity * 2.0;
    float expSquaredFog = 1.0 - exp(-(fogExponent * fogExponent));

    // Combine with the pre-computed fog weight hint
    vFogFactor = clamp(max(expSquaredFog, aFogWeight), 0.0, 1.0);

    // Height-based fog influence: low terrain is foggier
    float heightFogMod = 1.0;
    if (aPosition.y < 63.0) {
        // Below sea level: increase fog
        heightFogMod = 1.0 + (63.0 - aPosition.y) / 128.0;
    } else if (aPosition.y > 128.0) {
        // High terrain: decrease fog slightly
        heightFogMod = 1.0 - clamp((aPosition.y - 128.0) / 256.0, 0.0, 0.3);
    }
    vFogFactor = clamp(vFogFactor * heightFogMod, 0.0, 1.0);

    // LOD transition alpha: smooth fade at vanilla/LOD boundary
    float vanillaEdgeDist = horizontalDist - uVanillaRenderDist;
    float transitionWidth = 32.0; // 2 chunks of blending
    vTransitionAlpha = clamp(vanillaEdgeDist / transitionWidth, 0.0, 1.0);
    // Smoothstep for nicer transition curve
    vTransitionAlpha = vTransitionAlpha * vTransitionAlpha * (3.0 - 2.0 * vTransitionAlpha);

    // Time-of-day vertex color modulation (subtle warm/cool shift)
    // Sunrise (t~0.0): warm, Noon (t~0.25): neutral, Sunset (t~0.5): warm, Night: cool
    float sunHeight = sin(uTimeOfDay * 6.283185); // Approximate sun cycle
    float warmth = max(0.0, 1.0 - abs(sunHeight)) * 0.1; // Subtle effect
    if (sunHeight < 0.0) {
        // Night: slight blue tint
        vColor.rgb = vColor.rgb * vec3(0.85, 0.88, 1.0);
    } else if (warmth > 0.02) {
        // Sunrise/sunset: slight warm tint at distance
        float warmDist = vAtmosphericDist * warmth;
        vColor.rgb = mix(vColor.rgb, vColor.rgb * vec3(1.05, 0.95, 0.85), warmDist);
    }
}
