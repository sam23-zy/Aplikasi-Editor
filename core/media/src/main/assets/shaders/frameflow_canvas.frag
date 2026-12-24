#version 100
// FRAMEFLOW canvas: the finished frame set over the project's canvas colour, so the letterbox of a
// clip that does not fill the frame, and anything see-through at the bottom of the picture, shows
// that colour. Media3 clears frames to transparent, and its compositor leaves colour already
// multiplied by alpha where it blends over that, so the colour only fills what alpha leaves.

precision mediump float;

uniform sampler2D uSource;
uniform vec3 uCanvas;

varying vec2 vSource;

void main() {
    vec4 color = texture2D(uSource, vSource);
    gl_FragColor = vec4(clamp(color.rgb + uCanvas * (1.0 - color.a), 0.0, 1.0), 1.0);
}
