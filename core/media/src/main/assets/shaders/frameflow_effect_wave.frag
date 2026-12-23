#version 100
// FRAMEFLOW wave: rows swaying sideways and columns swaying up and down, moving 0.8 times a
// second.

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
// fract(0.8 t).
uniform float uPhase;

varying vec2 vSource;

void main() {
    vec4 centre = texture2D(uSource, vSource);
    if (uIntensity <= 0.0) {
        gl_FragColor = centre;
        return;
    }
    float amount = 0.015 * uIntensity;
    vec2 sway = vec2(
        sin(6.2831853 * (3.0 * vSource.y + uPhase)) * amount,
        0.5 * sin(6.2831853 * (3.0 * vSource.x + uPhase)) * amount);
    gl_FragColor = texture2D(uSource, vSource + sway);
}
