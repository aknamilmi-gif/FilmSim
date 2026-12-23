package com.filmsim.app.render

private const val HEADER = """#version 300 es
precision highp float;
precision highp int;
"""

private const val SRGB = """
vec3 toLinear(vec3 c) {
    return mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(vec3(0.04045), c));
}
vec3 toSrgb(vec3 c) {
    c = clamp(c, 0.0, 1.0);
    return mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(vec3(0.0031308), c));
}
"""

/** Full-screen quad without vertex buffers. vUv (0,0) is the bottom-left corner. */
internal const val QUAD_VERTEX = HEADER + """
out vec2 vUv;
void main() {
    vec2 p = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1));
    vUv = p;
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
"""

/** Centre-crops the upright camera image, then applies the SurfaceTexture transform. */
internal const val CAMERA_VERTEX = HEADER + """
uniform mat4 uMatrix;
uniform vec2 uCrop;
out vec2 vUv;
void main() {
    vec2 p = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1));
    vUv = (uMatrix * vec4((p - 0.5) * uCrop + 0.5, 0.0, 1.0)).xy;
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
"""

internal const val FILM_FRAGMENT = """#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;
uniform samplerExternalOES uCamera;
uniform highp sampler2D uLut;  // blue slices stacked vertically
uniform int uUseFilm;
in vec2 vUv;
out vec4 color;

vec3 lookUp(vec3 c) {
    float n = float(textureSize(uLut, 0).x);
    vec3 p = c * (n - 1.0);
    float slice = min(floor(p.b), n - 2.0);
    // Red and green are interpolated by the sampler, blue between the two nearest slices.
    vec2 uv = vec2((p.r + 0.5) / n, (slice * n + p.g + 0.5) / (n * n));
    return mix(texture(uLut, uv).rgb, texture(uLut, uv + vec2(0.0, 1.0 / n)).rgb, p.b - slice);
}

void main() {
    vec3 c = clamp(texture(uCamera, vUv).rgb, 0.0, 1.0);
    if (uUseFilm == 1) c = lookUp(c);
    color = vec4(c, 1.0);
}
"""

/** Linear brightness above 0.7, averaged over the 8x8 block each small pixel covers. */
internal const val HIGHLIGHT_FRAGMENT = HEADER + SRGB + """
uniform sampler2D uFilm;
uniform vec2 uTexel;
in vec2 vUv;
out vec4 color;
void main() {
    float sum = 0.0;
    for (int y = 0; y < 4; y++) {
        for (int x = 0; x < 4; x++) {
            vec2 offset = (vec2(float(x), float(y)) * 2.0 - 3.0) * uTexel;
            vec3 lin = toLinear(texture(uFilm, vUv + offset).rgb);
            sum += clamp(dot(lin, vec3(0.2126, 0.7152, 0.0722)) - 0.7, 0.0, 0.3);
        }
    }
    color = vec4(vec3(sum / 16.0 / 0.3), 1.0);  // stored as 0..1
}
"""

internal const val BLUR_FRAGMENT = HEADER + """
uniform sampler2D uSource;
uniform vec2 uStep;
uniform float uSigma;
in vec2 vUv;
out vec4 color;
void main() {
    float total = 0.0;
    float sum = 0.0;
    for (int i = -9; i <= 9; i++) {
        float w = exp(-float(i * i) / (2.0 * uSigma * uSigma));
        sum += w * texture(uSource, vUv + uStep * float(i)).r;
        total += w;
    }
    color = vec4(vec3(sum / total), 1.0);
}
"""

/** Adds the red halation glow (screen blend) and film grain (soft light), both in linear light. */
internal const val GRADE_FRAGMENT = HEADER + SRGB + """
uniform sampler2D uFilm;
uniform sampler2D uGlow;
uniform float uHalation;
uniform float uGrain;
uniform vec2 uCells;
uniform uint uSeed;
in vec2 vUv;
out vec4 color;

float random(ivec2 cell) {
    uint h = uint(cell.x) * 1664525u + uint(cell.y) * 1013904223u + uSeed;
    h = ((h >> ((h >> 28u) + 4u)) ^ h) * 277803737u;
    h = (h >> 22u) ^ h;
    return float(h & 0xFFFFu) / 65535.0;
}

float noise(vec2 p) {
    ivec2 i = ivec2(floor(p));
    vec2 f = fract(p);
    return mix(
        mix(random(i), random(i + ivec2(1, 0)), f.x),
        mix(random(i + ivec2(0, 1)), random(i + ivec2(1, 1)), f.x),
        f.y);
}

void main() {
    vec3 c = texture(uFilm, vUv).rgb;
    if (uHalation > 0.0 || uGrain > 0.0) {
        vec3 lin = toLinear(c);
        if (uHalation > 0.0) {
            vec3 glow = clamp(texture(uGlow, vUv).r * 0.3 * uHalation * vec3(3.0, 0.6, 0.2), 0.0, 1.0);
            lin = 1.0 - (1.0 - lin) * (1.0 - glow);
        }
        if (uGrain > 0.0) {
            // d is -uGrain..uGrain; zero leaves the pixel unchanged.
            float d = (noise(vUv * uCells) * 2.0 - 1.0) * uGrain;
            vec3 lighter = mix(((16.0 * lin - 12.0) * lin + 4.0) * lin, sqrt(lin), step(vec3(0.25), lin));
            lin += d < 0.0 ? d * lin * (1.0 - lin) : d * (lighter - lin);
        }
        c = toSrgb(lin);
    }
    color = vec4(c, 1.0);
}
"""

internal const val COPY_FRAGMENT = HEADER + """
uniform sampler2D uSource;
in vec2 vUv;
out vec4 color;
void main() {
    color = vec4(texture(uSource, vUv).rgb, 1.0);
}
"""
