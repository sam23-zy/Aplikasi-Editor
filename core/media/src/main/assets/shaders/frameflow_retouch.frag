#version 100
// FRAMEFLOW retouch: smooth skin, even tone, brighter eyes and whiter teeth, each by its strength
// times its mask. Each point of the frame (vSource, fractions with y down) reads the photo, the
// smoothed photo and its wide average (pass textures, upright: top row at v = 1) and the masks
// (a bitmap, top row at v = 0: red the skin, green the eyes, blue the inner mouth). With every
// strength or mask at 0, the colour is the photo's.

#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform sampler2D uSource;
uniform sampler2D uMasks;
uniform sampler2D uSmoothed;
uniform sampler2D uAverage;
uniform float uSmooth;
uniform float uEven;
uniform float uEyes;
uniform float uTeeth;

varying vec2 vSource;

const vec3 LUMA = vec3(0.299, 0.587, 0.114);

// Hue in degrees (HSV), or -1 for a grey.
float hueOf(vec3 c) {
    float high = max(c.r, max(c.g, c.b));
    float low = min(c.r, min(c.g, c.b));
    float delta = high - low;
    if (delta < 0.00001) return -1.0;
    float h;
    if (high == c.r) {
        h = mod((c.g - c.b) / delta, 6.0);
    } else if (high == c.g) {
        h = (c.b - c.r) / delta + 2.0;
    } else {
        h = (c.r - c.g) / delta + 4.0;
    }
    return h * 60.0;
}

void main() {
    vec2 upright = vec2(vSource.x, 1.0 - vSource.y);
    vec4 photo = texture2D(uSource, upright);
    vec3 masks = texture2D(uMasks, vSource).rgb;
    vec3 average = texture2D(uAverage, upright).rgb;
    vec3 c = photo.rgb;

    // Smooth skin: towards the edge-preserving blur.
    c = mix(c, texture2D(uSmoothed, upright).rgb, masks.r * uSmooth);

    // Even tone: the colour's difference from its own lightness moves towards the average's,
    // which keeps the lightness and moves only Cb and Cr.
    c += (masks.r * uEven) * ((average - dot(average, LUMA)) - (c - dot(c, LUMA)));

    // Brighten eyes: more light, and more contrast against the average around them.
    float eyes = masks.g * uEyes;
    c = c * (1.0 + 0.25 * eyes) + (c - average) * (0.5 * eyes);

    // Whiten teeth: yellows (hues 20°-70°) less saturated, and a little more light.
    float teeth = masks.b * uTeeth;
    float hue = hueOf(c);
    float yellow = smoothstep(15.0, 20.0, hue) * (1.0 - smoothstep(70.0, 75.0, hue));
    c += (vec3(dot(c, LUMA)) - c) * (0.6 * teeth * yellow) + 0.08 * teeth;

    gl_FragColor = vec4(clamp(c, 0.0, 1.0), photo.a);
}
