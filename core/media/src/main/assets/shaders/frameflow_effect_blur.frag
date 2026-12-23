#version 100
// FRAMEFLOW blur: a disc of 24 samples on a golden-angle spiral, 3% of the shorter side across
// at full intensity.

#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform sampler2D uSource;
// 0..1; at 0 the picture is left exactly as it was.
uniform float uIntensity;
// Seconds since the clip's start.
uniform float uTime;
// The whole frame in this pass's pixels: width, height.
uniform vec2 uFrameSize;
// One pixel of the input, in texture units.
uniform vec2 uTexelSize;

varying vec2 vSource;

// A number in 0..1 that looks random, the same for the same point.
float hash(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

const float GOLDEN_ANGLE = 2.39996323;

void main() {
    vec4 centre = texture2D(uSource, vSource);
    if (uIntensity <= 0.0) {
        gl_FragColor = centre;
        return;
    }
    // The radius in texture units: the same share of the frame at any resolution.
    vec2 radius = 0.03 * uIntensity * min(uFrameSize.x, uFrameSize.y) / uFrameSize;
    vec4 sum = vec4(0.0);
    // The spiral turned differently at each pixel: sparse taps then leave fine grain rather than
    // copies of the picture.
    float turn = hash(gl_FragCoord.xy) * 6.2831853;
    for (int k = 0; k < 24; k++) {
        float along = sqrt((float(k) + 0.5) / 24.0);
        float angle = float(k) * GOLDEN_ANGLE + turn;
        vec4 c = texture2D(uSource, vSource + vec2(cos(angle), sin(angle)) * along * radius);
        // Colour weighted by how much is there, so clear parts of a picture bring no colour in.
        sum += vec4(c.rgb * c.a, c.a);
    }
    gl_FragColor = sum.a > 0.0 ? vec4(sum.rgb / sum.a, sum.a / 24.0) : vec4(0.0);
}
