#version 150

// Qyik Water Physics - Water Surface Vertex Shader
// Displaces water mesh vertices based on wave simulation height texture.
// Computes per-vertex normals, foam factors, and view-space positions.

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 modelViewProj;
uniform mat4 modelView;
uniform mat3 normalMatrix;
uniform sampler2D waveHeightMap;
uniform float time;
uniform vec4 waveParams;   // (waveSpeed, damping, maxAmplitude, meshSubdiv)
uniform vec2 gridOrigin;   // world XZ origin of the wave grid
uniform vec2 gridSize;     // width, depth of the wave grid
uniform float surfaceY;

out vec3 vWorldPos;
out vec3 vViewPos;
out vec3 vNormal;
out vec2 vTexCoord;
out vec4 vColor;
out float vFoamFactor;
out float vDepth;

#moj_import <wave_common.glsl>

void main() {
    vec3 worldPos = Position;

    // Compute UV coordinates into the wave height texture
    vec2 waveUV = (worldPos.xz - gridOrigin) / gridSize;

    // Sample wave height from simulation texture
    float waveHeight = 0.0;
    if (waveUV.x >= 0.0 && waveUV.x <= 1.0 && waveUV.y >= 0.0 && waveUV.y <= 1.0) {
        waveHeight = texture(waveHeightMap, waveUV).r;
    }

    // Add micro-detail noise for visual richness at close range
    float microDetail = getWaveMicroDetail(worldPos.xz, time) * 0.02;
    waveHeight += microDetail;

    // Clamp to max amplitude
    waveHeight = clamp(waveHeight, -waveParams.z, waveParams.z);

    // Displace vertex Y by wave height
    worldPos.y += waveHeight;

    // Compute normal from wave height gradient (central differences)
    vec3 waveNormal = getWaveNormal(waveHeightMap, waveUV, gridSize);

    // Add micro-detail to normal
    vec2 microGrad = getWaveMicroNormal(worldPos.xz, time);
    waveNormal.xz += microGrad * 0.1;
    waveNormal = normalize(waveNormal);

    // Foam factor: strong where gradient is steep or height is high
    float gradientMag = length(waveNormal.xz);
    float foamGradient = smoothstep(0.2, 0.6, gradientMag);
    float foamCrest = smoothstep(waveParams.z * 0.4, waveParams.z * 0.8, waveHeight);
    vFoamFactor = max(foamGradient, foamCrest);

    // Transform to clip space
    gl_Position = modelViewProj * vec4(worldPos, 1.0);

    // Pass interpolants to fragment shader
    vWorldPos = worldPos;
    vViewPos = (modelView * vec4(worldPos, 1.0)).xyz;
    vNormal = normalize(normalMatrix * waveNormal);
    vTexCoord = UV0;
    vColor = Color;
    vDepth = -vViewPos.z; // linear depth
}
