#version 150

// Qyik Water Physics - Water Surface Fragment Shader
// PBR-inspired water rendering with Fresnel reflection/refraction,
// depth-based color absorption (Beer's law), foam, specular highlights,
// normal-mapped detail, and atmospheric fog integration.

uniform float time;
uniform vec3 sunDirection;
uniform vec3 cameraPos;
uniform vec4 waveParams;
uniform sampler2D reflectionTex;
uniform sampler2D refractionTex;
uniform sampler2D waveHeightMap;
uniform vec2 gridOrigin;
uniform vec2 gridSize;

in vec3 vWorldPos;
in vec3 vViewPos;
in vec3 vNormal;
in vec2 vTexCoord;
in vec4 vColor;
in float vFoamFactor;
in float vDepth;

out vec4 fragColor;

#moj_import <wave_common.glsl>

// Water material constants
const vec3 WATER_COLOR_SHALLOW = vec3(0.1, 0.4, 0.6);
const vec3 WATER_COLOR_DEEP = vec3(0.02, 0.08, 0.2);
const vec3 WATER_ABSORPTION = vec3(0.45, 0.09, 0.04); // Beer's law coefficients (RGB)
const float IOR_WATER = 1.333;
const float SPECULAR_POWER = 256.0;
const float SPECULAR_INTENSITY = 1.5;
const vec3 FOG_COLOR = vec3(0.7, 0.8, 0.95);
const float FOG_START = 80.0;
const float FOG_END = 256.0;

void main() {
    // Normalize interpolated normal
    vec3 N = normalize(vNormal);

    // View direction (from surface to camera)
    vec3 V = normalize(cameraPos - vWorldPos);

    // Sun/light direction
    vec3 L = normalize(sunDirection);

    // ---- Fresnel Reflection/Refraction ----
    float cosTheta = max(dot(V, N), 0.0);
    float fresnel = fresnelSchlick(cosTheta, IOR_WATER);

    // ---- Reflection ----
    vec3 reflDir = reflect(-V, N);

    // Sample reflection texture (screen-space UV approximation)
    vec2 reflUV = gl_FragCoord.xy / vec2(textureSize(reflectionTex, 0));
    reflUV.y = 1.0 - reflUV.y; // flip Y for reflection
    reflUV += N.xz * 0.03; // distort by wave normal
    vec3 reflectionColor = texture(reflectionTex, clamp(reflUV, 0.0, 1.0)).rgb;

    // Fallback sky color when reflection texture isn't available
    float skyFactor = max(reflDir.y, 0.0);
    vec3 skyColor = mix(vec3(0.5, 0.65, 0.8), vec3(0.3, 0.5, 0.9), skyFactor);
    if (reflectionColor == vec3(0.0)) {
        reflectionColor = skyColor;
    }

    // ---- Refraction / Underwater Color ----
    // Depth-based color absorption using Beer's law
    // Transmittance = exp(-absorption * depth)
    float waterDepth = max(vWorldPos.y - (vWorldPos.y - 4.0), 1.0); // approximate depth
    vec3 transmittance = exp(-WATER_ABSORPTION * waterDepth);
    vec3 waterColor = mix(WATER_COLOR_DEEP, WATER_COLOR_SHALLOW, transmittance);

    // Sample refraction texture with distortion
    vec2 refrUV = gl_FragCoord.xy / vec2(textureSize(refractionTex, 0));
    refrUV += N.xz * 0.02 * (1.0 - cosTheta); // stronger distortion at grazing angles
    vec3 refractionColor = texture(refractionTex, clamp(refrUV, 0.0, 1.0)).rgb;
    if (refractionColor == vec3(0.0)) {
        refractionColor = waterColor;
    }
    refractionColor *= transmittance; // apply absorption

    // ---- Blend reflection and refraction via Fresnel ----
    vec3 surfaceColor = mix(refractionColor, reflectionColor, fresnel);

    // ---- Specular Highlight (Blinn-Phong) ----
    vec3 H = normalize(L + V);
    float NdotH = max(dot(N, H), 0.0);
    float specular = pow(NdotH, SPECULAR_POWER) * SPECULAR_INTENSITY;

    // Sun disc on water: bright specular
    float sunVisibility = max(dot(L, vec3(0, 1, 0)), 0.0); // only when sun is above horizon
    vec3 sunColor = vec3(1.0, 0.95, 0.8) * sunVisibility;
    surfaceColor += sunColor * specular;

    // ---- Foam / Whitecaps ----
    float foam = vFoamFactor;
    // Add animated foam texture
    float foamNoise = getFoamPattern(vWorldPos.xz, time);
    foam *= foamNoise;
    foam = smoothstep(0.1, 0.5, foam);

    vec3 foamColor = vec3(0.9, 0.95, 1.0); // bright white-blue foam
    surfaceColor = mix(surfaceColor, foamColor, foam * 0.7);

    // ---- Subsurface Scattering Approximation ----
    // Light scattered through wave crests when backlit
    float sss = max(dot(-V, L), 0.0);
    sss = pow(sss, 4.0) * 0.15;
    vec3 sssColor = vec3(0.1, 0.6, 0.5) * sss * sunVisibility;
    surfaceColor += sssColor;

    // ---- Atmospheric Fog ----
    float fogFactor = smoothstep(FOG_START, FOG_END, vDepth);
    surfaceColor = mix(surfaceColor, FOG_COLOR, fogFactor);

    // ---- Final Output ----
    float alpha = mix(0.7, 0.95, fresnel); // more opaque at grazing angles
    alpha = mix(alpha, 1.0, foam * 0.5);   // foam is more opaque

    fragColor = vec4(surfaceColor, alpha);
}
