#version 100
// FRAMEFLOW film: grain new 24 times a second, a vignette, a warm S-curve and gate weave.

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
// Changes 24 times a second: the grain.
uniform float uSeed;
// y: the gate weave, -1..1.
uniform vec2 uMotion;

varying vec2 vSource;

// A number in 0..1 that looks random, the same for the same point.
float hash(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float luma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

// 0 at the centre to 1 in the corners, round on any frame.
float cornerness() {
    vec2 shape = uFrameSize / min(uFrameSize.x, uFrameSize.y);
    return length((vSource - 0.5) * shape) / length(0.5 * shape);
}

void main() {
    vec4 centre = texture2D(uSource, vSource);
    if (uIntensity <= 0.0) {
        gl_FragColor = centre;
        return;
    }
    // Gate weave: the frame drifts up and down by up to 0.2% of the height.
    vec3 c = texture2D(uSource, vSource + vec2(0.0, uMotion.y * 0.002 * uIntensity)).rgb;
    vec3 curved = c * c * (3.0 - 2.0 * c);
    vec3 warm = clamp(mix(c, curved, 0.6) * vec3(1.06, 1.0, 0.9), 0.0, 1.0);
    c = mix(c, warm, uIntensity);
    c *= 1.0 - 0.35 * uIntensity * smoothstep(0.35, 1.0, cornerness());
    // Grain, strongest in the mid-tones.
    float y = luma(c);
    float grain = hash(floor(vSource * uFrameSize) + uSeed * 997.0) - 0.5;
    c += grain * 0.24 * uIntensity * (0.5 + 2.0 * y * (1.0 - y));
    gl_FragColor = vec4(clamp(c, 0.0, 1.0), centre.a);
}
