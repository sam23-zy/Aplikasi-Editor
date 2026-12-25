#version 100
// FRAMEFLOW cut-out background blur: one direction of a separable Gaussian blur, uRadius texels
// out (at most 16) along uStep, one texel of the picture being made, with a sigma of half the
// radius. Every tap is read; those past the radius weigh nothing.

#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform sampler2D uSource;
uniform vec2 uStep;
uniform float uRadius;

varying vec2 vSource;

void main() {
    float sigma = max(uRadius * 0.5, 0.5);
    vec4 sum = vec4(0.0);
    float weights = 0.0;
    for (int i = -16; i <= 16; i++) {
        float offset = float(i);
        float weight = step(abs(offset), uRadius) * exp(-0.5 * offset * offset / (sigma * sigma));
        sum += texture2D(uSource, vSource + uStep * offset) * weight;
        weights += weight;
    }
    gl_FragColor = sum / weights;
}
