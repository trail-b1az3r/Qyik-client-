// =============================================================================
// Qyik Water Physics - Shared GLSL Utilities
// Common functions for wave height sampling, normal calculation,
// foam patterns, noise generation, and Fresnel computation.
// Included by both water_surface and caustic shaders.
// =============================================================================

// ---- Hash / Noise Primitives ----

// Fast integer hash for noise generation
float hash21(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float hash11(float p) {
    p = fract(p * 0.1031);
    p *= p + 33.33;
    p *= p + p;
    return fract(p);
}

vec2 hash22(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.xx + p3.yz) * p3.zy);
}

// ---- Value Noise ----

float valueNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    // Quintic Hermite interpolation for smooth derivatives
    vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);

    float a = hash21(i + vec2(0.0, 0.0));
    float b = hash21(i + vec2(1.0, 0.0));
    float c = hash21(i + vec2(0.0, 1.0));
    float d = hash21(i + vec2(1.0, 1.0));

    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

// ---- Gradient Noise (Perlin-style) ----

vec2 gradientVec(vec2 p) {
    float h = hash21(p) * 6.28318530718;
    return vec2(cos(h), sin(h));
}

float gradientNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    vec2 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);

    vec2 ga = gradientVec(i + vec2(0.0, 0.0));
    vec2 gb = gradientVec(i + vec2(1.0, 0.0));
    vec2 gc = gradientVec(i + vec2(0.0, 1.0));
    vec2 gd = gradientVec(i + vec2(1.0, 1.0));

    float va = dot(ga, f - vec2(0.0, 0.0));
    float vb = dot(gb, f - vec2(1.0, 0.0));
    float vc = dot(gc, f - vec2(0.0, 1.0));
    float vd = dot(gd, f - vec2(1.0, 1.0));

    return mix(mix(va, vb, u.x), mix(vc, vd, u.x), u.y);
}

// ---- Fractal Brownian Motion ----

float fbm(vec2 p, int octaves) {
    float sum = 0.0;
    float amp = 0.5;
    float freq = 1.0;
    float maxAmp = 0.0;
    for (int i = 0; i < octaves; i++) {
        sum += gradientNoise(p * freq) * amp;
        maxAmp += amp;
        amp *= 0.5;
        freq *= 2.0;
        // Rotate each octave to reduce axis-aligned artifacts
        p = mat2(0.8, -0.6, 0.6, 0.8) * p;
    }
    return sum / maxAmp;
}

// ---- Wave Height Sampling ----

// Samples the simulation wave height from the R32F height texture.
// UV is in [0,1] range mapped to the wave grid.
float getWaveHeight(sampler2D heightMap, vec2 uv) {
    if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) {
        return 0.0;
    }
    return texture(heightMap, uv).r;
}

// ---- Wave Normal from Height Map ----

// Computes the surface normal from the wave height texture using central differences.
// gridSize is the world-space dimensions of the grid.
vec3 getWaveNormal(sampler2D heightMap, vec2 uv, vec2 gridSize) {
    vec2 texelSize = 1.0 / gridSize;

    float hL = getWaveHeight(heightMap, uv - vec2(texelSize.x, 0.0));
    float hR = getWaveHeight(heightMap, uv + vec2(texelSize.x, 0.0));
    float hD = getWaveHeight(heightMap, uv - vec2(0.0, texelSize.y));
    float hU = getWaveHeight(heightMap, uv + vec2(0.0, texelSize.y));

    // Gradient in world space
    float dhdx = (hR - hL) / (2.0 * texelSize.x * gridSize.x);
    float dhdz = (hU - hD) / (2.0 * texelSize.y * gridSize.y);

    // Normal = normalize(-dh/dx, 1, -dh/dz)
    return normalize(vec3(-dhdx, 1.0, -dhdz));
}

// ---- Micro-Detail Waves ----

// Adds small-scale procedural wave detail for close-up visual richness.
// These are not part of the simulation but improve visual fidelity.
float getWaveMicroDetail(vec2 worldXZ, float time) {
    float detail = 0.0;
    // Two octaves of scrolling sine waves at different angles
    detail += sin(worldXZ.x * 4.7 + time * 1.3) * 0.3;
    detail += sin(worldXZ.y * 3.9 - time * 0.9) * 0.3;
    detail += sin((worldXZ.x + worldXZ.y) * 6.1 + time * 1.7) * 0.2;
    detail += sin((worldXZ.x - worldXZ.y) * 5.3 - time * 1.1) * 0.2;
    // Add noise layer
    detail += gradientNoise(worldXZ * 2.0 + time * 0.3) * 0.4;
    return detail;
}

// Returns the XZ gradient of micro-detail for normal perturbation.
vec2 getWaveMicroNormal(vec2 worldXZ, float time) {
    float eps = 0.1;
    float hC = getWaveMicroDetail(worldXZ, time);
    float hX = getWaveMicroDetail(worldXZ + vec2(eps, 0.0), time);
    float hZ = getWaveMicroDetail(worldXZ + vec2(0.0, eps), time);
    return vec2(hX - hC, hZ - hC) / eps;
}

// ---- Foam Pattern ----

// Generates an animated foam texture pattern using layered noise.
// Returns intensity in [0, 1].
float getFoamPattern(vec2 worldXZ, float time) {
    // Base foam noise at medium frequency
    float foam = 0.0;

    // Layer 1: Large foam patches
    vec2 uv1 = worldXZ * 0.8 + vec2(time * 0.03, time * 0.02);
    foam += valueNoise(uv1) * 0.5;

    // Layer 2: Medium foam detail
    vec2 uv2 = worldXZ * 2.5 + vec2(-time * 0.05, time * 0.04);
    foam += valueNoise(uv2) * 0.3;

    // Layer 3: Fine foam bubbles
    vec2 uv3 = worldXZ * 7.0 + vec2(time * 0.08, -time * 0.06);
    foam += valueNoise(uv3) * 0.2;

    // Threshold to create discrete foam patches
    foam = smoothstep(0.35, 0.65, foam);

    // Add sparkle/shimmer
    float sparkle = hash21(floor(worldXZ * 8.0) + floor(time * 4.0));
    foam += sparkle * 0.1 * step(0.85, sparkle);

    return clamp(foam, 0.0, 1.0);
}

// ---- Fresnel Equation ----

// Schlick's approximation of Fresnel reflectance.
// cosTheta: dot(viewDir, normal), clamped to [0,1]
// ior: index of refraction of water (1.333)
float fresnelSchlick(float cosTheta, float ior) {
    float r0 = (1.0 - ior) / (1.0 + ior);
    r0 = r0 * r0;
    float oneMinusCos = 1.0 - clamp(cosTheta, 0.0, 1.0);
    float pow5 = oneMinusCos * oneMinusCos;
    pow5 = pow5 * pow5 * oneMinusCos;
    return r0 + (1.0 - r0) * pow5;
}

// Full Fresnel for unpolarized light (used when precision matters).
float fresnelExact(float cosI, float etaI, float etaT) {
    float sinT2 = (etaI / etaT) * (etaI / etaT) * (1.0 - cosI * cosI);
    if (sinT2 > 1.0) return 1.0; // total internal reflection
    float cosT = sqrt(1.0 - sinT2);
    float rs = (etaI * cosI - etaT * cosT) / (etaI * cosI + etaT * cosT);
    float rp = (etaT * cosI - etaI * cosT) / (etaT * cosI + etaI * cosT);
    return 0.5 * (rs * rs + rp * rp);
}

// ---- Caustic Pattern ----

// Procedural caustic pattern using overlapping rotated noise.
// Simulates light focusing through a wavy water surface.
float getCausticPattern(vec2 uv, float time) {
    float c = 0.0;

    // Two layers of caustics at different scales and rotation
    mat2 rot1 = mat2(0.866, -0.5, 0.5, 0.866);   // 30 degrees
    mat2 rot2 = mat2(0.5, -0.866, 0.866, 0.5);     // 60 degrees

    vec2 uv1 = uv * 3.0 + vec2(time * 0.15, time * 0.1);
    vec2 uv2 = rot1 * uv * 4.5 + vec2(-time * 0.12, time * 0.18);
    vec2 uv3 = rot2 * uv * 6.0 + vec2(time * 0.08, -time * 0.14);

    // Voronoi-like distance field for caustic cells
    float d1 = abs(sin(uv1.x * 3.14159) * sin(uv1.y * 3.14159));
    float d2 = abs(sin(uv2.x * 3.14159) * sin(uv2.y * 3.14159));
    float d3 = abs(sin(uv3.x * 3.14159) * sin(uv3.y * 3.14159));

    // Combine: caustics appear where multiple layers align
    c = pow(d1, 0.7) * 0.4 + pow(d2, 0.7) * 0.35 + pow(d3, 0.7) * 0.25;

    // Sharpen the caustic lines
    c = pow(c, 2.0);

    // Modulate with noise for organic feel
    c *= 0.7 + 0.3 * valueNoise(uv * 2.0 + time * 0.1);

    return clamp(c * 3.0, 0.0, 1.5);
}

// ---- Beer's Law Absorption ----

// Computes light transmittance through water at a given depth.
// absorption: per-channel absorption coefficients (higher = more absorbed)
vec3 beersLaw(vec3 absorption, float depth) {
    return exp(-absorption * max(depth, 0.0));
}

// ---- Depth-Based Water Color ----

// Blends between shallow and deep water color based on depth.
vec3 waterColorAtDepth(float depth, vec3 shallowColor, vec3 deepColor, vec3 absorption) {
    vec3 transmittance = beersLaw(absorption, depth);
    return mix(deepColor, shallowColor, transmittance);
}
