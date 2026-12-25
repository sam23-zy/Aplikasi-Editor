#version 100
// FRAMEFLOW retouch smoothing: one direction of an edge-preserving blur, uRadius texels out (at
// most 16) along uStep, one texel of the picture being made. Each tap weighs by its distance (a
// sigma of half the radius) and by how far its colour is from the centre's (a sigma of uRange),
// so skin is smoothed while the edges of eyes, lips and hair stay. A radius of 0 copies.

#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform sampler2D uSource;
uniform vec2 uStep;
uniform float uRadius;
uniform float uRange;

varying vec2 vSource;

void main() {
    vec4 centre = texture2D(uSource, vSource);
    float sigma = max(uRadius * 0.5, 0.5);
    float range = 2.0 * uRange * uRange;
    vec3 sum = vec3(0.0);
    float weights = 0.0;
    for (int i = -16; i <= 16; i++) {
        float offset = float(i);
        vec3 tap = texture2D(uSource, vSource + uStep * offset).rgb;
        vec3 difference = tap - centre.rgb;
        float weight = step(abs(offset), uRadius) * exp(-0.5 * offset * offset / (sigma * sigma) - dot(difference, difference) / range);
        sum += tap * weight;
        weights += weight;
    }
    gl_FragColor = vec4(sum / weights, centre.a);
}
