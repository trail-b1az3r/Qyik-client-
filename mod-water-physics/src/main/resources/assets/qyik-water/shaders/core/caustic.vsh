#version 150

// Qyik Water Physics - Caustic Vertex Shader
// Positions quads on underwater solid surfaces for caustic light projection.
// Passes world position, depth below water surface, and UV coordinates
// to the fragment shader for caustic pattern generation.

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 modelViewProj;
uniform mat4 modelView;
uniform sampler2D waveHeightMap;
uniform float time;
uniform float surfaceY;
uniform vec2 gridOrigin;
uniform vec2 gridSize;

out vec3 vWorldPos;
out vec3 vViewPos;
out vec2 vTexCoord;
out vec4 vColor;
out float vWaterDepth;
out float vCausticIntensity;
out vec2 vWaveUV;

#moj_import <wave_common.glsl>

void main() {
    vec3 worldPos = Position;

    // Transform to clip space
    gl_Position = modelViewProj * vec4(worldPos, 1.0);

    // Compute depth below water surface
    vWaterDepth = max(surfaceY - worldPos.y, 0.0);

    // Map world position to wave grid UV
    vWaveUV = (worldPos.xz - gridOrigin) / gridSize;

    // Sample wave height at the position directly above this surface point
    float waveHeight = 0.0;
    if (vWaveUV.x >= 0.0 && vWaveUV.x <= 1.0 && vWaveUV.y >= 0.0 && vWaveUV.y <= 1.0) {
        waveHeight = texture(waveHeightMap, vWaveUV).r;
    }

    // Adjust effective depth by wave height (wave trough = deeper, crest = shallower)
    vWaterDepth -= waveHeight;
    vWaterDepth = max(vWaterDepth, 0.0);

    // Pre-compute the wave normal for refraction-based caustic modulation
    vec3 waveNormal = getWaveNormal(waveHeightMap, vWaveUV, gridSize);

    // Caustic intensity from wave curvature (light convergence/divergence)
    // Areas where the wave surface is concave focus light (brighter caustics)
    // Areas where it's convex disperse light (dimmer caustics)
    float dhdx = waveNormal.x;
    float dhdz = waveNormal.z;
    float curvature = abs(dhdx) + abs(dhdz);
    vCausticIntensity = 1.0 + curvature * 2.0;

    // Pass interpolants
    vWorldPos = worldPos;
    vViewPos = (modelView * vec4(worldPos, 1.0)).xyz;
    vTexCoord = UV0;
    vColor = Color;
}
