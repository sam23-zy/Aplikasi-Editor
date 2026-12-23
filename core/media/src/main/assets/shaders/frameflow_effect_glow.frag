#version 100
// FRAMEFLOW glow: the parts brighter than 0.6, blurred over 4% of the shorter side and laid
// over the picture in screen mode.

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

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

// A number in 0..1 that looks random, the same for the same point.
float hash(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

const float GOLDEN_ANGLE = 2.39996323;

// What of a pixel glows: its colour where its luma is above 0.6, eased in; nothing where it is clear.
vec3 bright(vec2 at) {
    vec4 c = texture2D(uSource, at);
    return c.rgb * c.a * smoothstep(0.6, 0.7, luma(c.rgb));
}

void main() {
    vec4 centre = texture2D(uSource, vSource);
    if (uIntensity <= 0.0) {
        gl_FragColor = centre;
        return;
    }
    vec2 radius = 0.04 * min(uFrameSize.x, uFrameSize.y) / uFrameSize;
    vec3 sum = vec3(0.0);
    // The spiral turned differently at each pixel: sparse taps then leave fine grain rather than
    // copies of the picture.
    float turn = hash(gl_FragCoord.xy) * 6.2831853;
    for (int k = 0; k < 16; k++) {
        float along = sqrt((float(k) + 0.5) / 16.0);
        float angle = float(k) * GOLDEN_ANGLE + turn;
        sum += bright(vSource + vec2(cos(angle), sin(angle)) * along * radius);
    }
    vec3 glow = clamp(sum / 16.0 * 1.5 * uIntensity, 0.0, 1.0);
    // Screen: brighter, never past white.
    gl_FragColor = vec4(1.0 - (1.0 - centre.rgb) * (1.0 - glow), centre.a);
}
