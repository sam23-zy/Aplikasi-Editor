#version 100
// FRAMEFLOW glitch: twelve bands of the picture shifted sideways, and its red and blue pulled
// apart. The shifts and the split are worked out on the CPU for each frame's time.

precision mediump float;

uniform sampler2D uSource;
// How far each band, from the top, moves to the right, as a fraction of the width.
uniform float uShift[12];
uniform float uSplit;

varying vec2 vSource;

void main() {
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
