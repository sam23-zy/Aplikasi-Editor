#version 100
// FRAMEFLOW image layer: the picture (premultiplied, as Android bitmaps are) at the layer's
// opacity, for blending with ONE, ONE_MINUS_SRC_ALPHA.

precision mediump float;

uniform sampler2D uSource;
uniform float uOpacity;

varying vec2 vSource;

void main() {
    gl_FragColor = texture2D(uSource, vSource) * uOpacity;
}
