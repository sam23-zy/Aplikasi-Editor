#version 100
// FRAMEFLOW glitch effect: in a step that glitches, twelve bands of the picture shifted
// sideways and its red and blue pulled apart. Steps, shifts and split come from the CPU.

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
// How far each band, from the top, moves to the right, as a fraction of the width.
uniform float uShift[12];
// How far red and blue are pulled apart, as a fraction of the width.
uniform float uSplit;

varying vec2 vSource;

void main() {
    vec4 centre = texture2D(uSource, vSource);
    if (uIntensity <= 0.0) {
        gl_FragColor = centre;
        return;
    }
    float band = floor(clamp(1.0 - vSource.y, 0.0, 0.9999) * 12.0);
    float shift = 0.0;
    // A fragment shader may only index a uniform array with a loop's counter.
    for (int i = 0; i < 12; i++) {
        if (float(i) == band) shift = uShift[i];
    }
    vec2 at = vec2(vSource.x - shift, vSource.y);
    vec4 middle = texture2D(uSource, at);
    float red = texture2D(uSource, at + vec2(uSplit, 0.0)).r;
    float blue = texture2D(uSource, at - vec2(uSplit, 0.0)).b;
    gl_FragColor = vec4(red, middle.g, blue, middle.a);
}
