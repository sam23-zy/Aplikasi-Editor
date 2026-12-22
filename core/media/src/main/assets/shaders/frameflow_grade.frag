#version 100
// FRAMEFLOW colour grade. Mirrors ColorMath (core/media/.../color/ColorMath.kt) step by step;
// device tests hold the two within 3/255 of each other. Change both together.

#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform sampler2D uSource;
// One output pixel, in source texture units, along u and v.
uniform vec2 uSourceStep;

uniform float uExposureGain;
uniform vec3 uWhiteBalance;
uniform float uContrast;
uniform float uHighlights;
uniform float uShadows;
uniform float uBlack;
uniform float uWhite;
uniform float uBrightnessExp;
uniform float uSaturation;
uniform float uSharpen;
uniform float uVignette;

uniform int uHslOn;
// Hue, saturation and luminance shift of each band, in HslBand order.
uniform float uHsl[24];

uniform int uCurvesOn;
uniform sampler2D uCurves;

uniform int uLutOn;
uniform sampler2D uLut;
uniform float uLutSize;
uniform float uLutIntensity;

varying vec2 vSource;
varying vec2 vFrame;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

float luma(vec3 c) {
    return dot(c, LUMA);
}

// 1. Moves the pixel away from the mean luma of its 3×3 block.
vec3 sharpen(vec3 c) {
    if (uSharpen == 0.0) return c;
    float sum = 0.0;
    for (int dy = -1; dy <= 1; dy++) {
        for (int dx = -1; dx <= 1; dx++) {
            sum += luma(texture2D(uSource, vSource + vec2(float(dx), float(dy)) * uSourceStep).rgb);
        }
    }
    return c + (luma(c) - sum / 9.0) * 2.0 * uSharpen;
}

// 2.
vec3 exposure(vec3 c) {
    return c * uExposureGain;
}

// 3.
vec3 whiteBalance(vec3 c) {
    return c * uWhiteBalance;
}

// 4.
vec3 contrast(vec3 c) {
    if (uContrast > 0.0) return mix(c, smoothstep(0.0, 1.0, c), uContrast);
    if (uContrast < 0.0) return mix(c, 0.5 + (c - 0.5) * 0.5, -uContrast);
    return c;
}

// 5.
vec3 highlightsShadows(vec3 c) {
    float l = clamp(luma(c), 0.0, 1.0);
    return c + 0.35 * (uShadows * (1.0 - smoothstep(0.0, 0.6, l)) + uHighlights * smoothstep(0.4, 1.0, l));
}

// 6.
vec3 whitesBlacks(vec3 c) {
    return (c - uBlack) / (uWhite - uBlack);
}

// 7.
vec3 brightness(vec3 c) {
    if (uBrightnessExp == 1.0) return c;
    return pow(max(c, 0.0), vec3(uBrightnessExp));
}

vec3 rgbToHsl(vec3 c) {
    float maxC = max(c.r, max(c.g, c.b));
    float minC = min(c.r, min(c.g, c.b));
    float l = (maxC + minC) * 0.5;
    float d = maxC - minC;
    float h = 0.0;
    float s = 0.0;
    if (d > 1e-6) {
        s = min(d / max(1.0 - abs(2.0 * l - 1.0), 1e-6), 1.0);
        if (maxC == c.r) {
            h = 60.0 * mod((c.g - c.b) / d, 6.0);
        } else if (maxC == c.g) {
            h = 60.0 * ((c.b - c.r) / d + 2.0);
        } else {
            h = 60.0 * ((c.r - c.g) / d + 4.0);
        }
        h = mod(h, 360.0);
    }
    return vec3(h, s, l);
}

// Band i's hue, saturation and luminance shift. Always indexed by a constant: some GPU compilers
// (SwiftShader among them) crash on uniform arrays indexed by a loop counter.
#define BAND(i) vec3(uHsl[(i) * 3], uHsl[(i) * 3 + 1], uHsl[(i) * 3 + 2])

// The shift at hue h: the two band centres around it (0, 30, 60, 120, 180, 240, 270 and 300
// degrees, the last wrapping to the first), blended by where h lies between them.
vec3 bandShift(float h) {
    if (h < 30.0) return mix(BAND(0), BAND(1), h / 30.0);
    if (h < 60.0) return mix(BAND(1), BAND(2), (h - 30.0) / 30.0);
    if (h < 120.0) return mix(BAND(2), BAND(3), (h - 60.0) / 60.0);
    if (h < 180.0) return mix(BAND(3), BAND(4), (h - 120.0) / 60.0);
    if (h < 240.0) return mix(BAND(4), BAND(5), (h - 180.0) / 60.0);
    if (h < 270.0) return mix(BAND(5), BAND(6), (h - 240.0) / 30.0);
    if (h < 300.0) return mix(BAND(6), BAND(7), (h - 270.0) / 30.0);
    if (h < 360.0) return mix(BAND(7), BAND(0), (h - 300.0) / 60.0);
    return vec3(0.0);
}

// 8.
vec3 shiftHsl(vec3 c) {
    vec3 hsl = rgbToHsl(clamp(c, 0.0, 1.0));
    vec3 shift = bandShift(hsl.x);
    float hue = hsl.x + 30.0 * shift.x;
    float sat = clamp(hsl.y * (1.0 + shift.y), 0.0, 1.0);
    float lum = clamp(hsl.z + 0.25 * shift.z * hsl.y, 0.0, 1.0);
    float chroma = (1.0 - abs(2.0 * lum - 1.0)) * sat;
    vec3 k = clamp(abs(mod(hue / 60.0 + vec3(0.0, 4.0, 2.0), 6.0) - 3.0) - 1.0, 0.0, 1.0);
    return lum + chroma * (k - 0.5);
}

// 9.
vec3 saturation(vec3 c) {
    float l = luma(c);
    return l + (c - l) * (1.0 + uSaturation);
}

// 10. Each channel read from its 256-entry table, between entries.
vec3 curves(vec3 c) {
    vec3 u = (clamp(c, 0.0, 1.0) * 255.0 + 0.5) / 256.0;
    return vec3(
        texture2D(uCurves, vec2(u.r, 0.5)).r,
        texture2D(uCurves, vec2(u.g, 0.5)).g,
        texture2D(uCurves, vec2(u.b, 0.5)).b);
}

// The look's table: two blue slices of the atlas, each read between entries, then mixed.
vec3 lut(vec3 c) {
    c = clamp(c, 0.0, 1.0);
    float n = uLutSize;
    float b = c.b * (n - 1.0);
    float b0 = floor(b);
    float b1 = min(b0 + 1.0, n - 1.0);
    float x = c.r * (n - 1.0) + 0.5;
    float y = (c.g * (n - 1.0) + 0.5) / n;
    vec3 s0 = texture2D(uLut, vec2((b0 * n + x) / (n * n), y)).rgb;
    vec3 s1 = texture2D(uLut, vec2((b1 * n + x) / (n * n), y)).rgb;
    return mix(s0, s1, b - b0);
}

// 11.
vec3 filterLook(vec3 c) {
    return mix(c, lut(c), uLutIntensity);
}

// 12.
vec3 vignette(vec3 c) {
    vec2 d = (vFrame - 0.5) * 2.0;
    float r = length(d) / 1.41421356;
    return c * (1.0 + 0.8 * uVignette * smoothstep(0.35, 1.0, r));
}

void main() {
    vec3 c = texture2D(uSource, vSource).rgb;
    c = sharpen(c);
    c = exposure(c);
    c = whiteBalance(c);
    c = contrast(c);
    c = highlightsShadows(c);
    c = whitesBlacks(c);
    c = brightness(c);
    if (uHslOn == 1) c = shiftHsl(c);
    c = saturation(c);
    if (uCurvesOn == 1) c = curves(c);
    if (uLutOn == 1) c = filterLook(c);
    c = vignette(c);
    // 13.
    gl_FragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
