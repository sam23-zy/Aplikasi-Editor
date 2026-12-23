#version 100
// FRAMEFLOW light leak: two warm glows drifting along the left and right edges every 7 s,
// laid over the picture in screen mode.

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
// Where the glows are: 0..1 over 7 s.
uniform float uPhase;

varying vec2 vSource;

// How much a glow at [centre], [radius] across, lights [at]; both in shorter sides.
float glowAt(vec2 at, vec2 centre, float radius) {
    vec2 d = (at - centre) / radius;
    return exp(-1.5 * dot(d, d));
}

void main() {
    vec4 centre = texture2D(uSource, vSource);
    if (uIntensity <= 0.0) {
        gl_FragColor = centre;
        return;
    }
    vec2 shape = uFrameSize / min(uFrameSize.x, uFrameSize.y);
    vec2 at = vSource * shape;
    float angle = uPhase * 6.2831853;
    float left = glowAt(at, vec2(0.0, shape.y * (0.5 + 0.45 * sin(angle))), 0.45);
    float right = glowAt(at, vec2(shape.x, shape.y * (0.5 - 0.45 * sin(angle + 1.3))), 0.4);
    vec3 leak = left * vec3(1.0, 0.55, 0.2) + right * vec3(1.0, 0.35, 0.25);
    vec3 glow = clamp(leak * 0.8 * uIntensity, 0.0, 1.0);
    gl_FragColor = vec4(1.0 - (1.0 - centre.rgb) * (1.0 - glow), centre.a);
}
