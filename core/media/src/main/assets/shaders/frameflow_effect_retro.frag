#version 100
// FRAMEFLOW retro: lifted blacks, faded colour, a warm yellow cast and a vignette.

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
    vec3 c = centre.rgb;
    c = c * (1.0 - 0.08 * uIntensity) + 0.08 * uIntensity;
    c = mix(vec3(luma(c)), c, 1.0 - 0.35 * uIntensity);
    c += vec3(0.06, 0.04, -0.03) * uIntensity;
    c *= 1.0 - 0.25 * uIntensity * smoothstep(0.35, 1.0, cornerness());
    gl_FragColor = vec4(clamp(c, 0.0, 1.0), centre.a);
}
