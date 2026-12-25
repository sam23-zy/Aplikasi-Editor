#version 100
// FRAMEFLOW cut-out with nothing behind it: the finished frame, multiplied by its subject's
// coverage, premultiplied for blending with ONE, ONE_MINUS_SRC_ALPHA. Each point of the frame
// (vSource, fractions with y down) reads the frame from the pass texture (top row at v = 1) and
// the mask (top row at v = 0) through the same perspective (rows uRow0..uRow2, from frame
// fractions to picture fractions) and framing as the photo.

#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform sampler2D uSource;
uniform sampler2D uMask;
uniform vec2 uMaskOrigin;
uniform vec2 uMaskX;
uniform vec2 uMaskY;
uniform vec3 uRow0;
uniform vec3 uRow1;
uniform vec3 uRow2;
uniform float uCentre;
uniform float uHalfWidth;

varying vec2 vSource;

void main() {
    vec4 colour = texture2D(uSource, vec2(vSource.x, 1.0 - vSource.y));
    vec3 point = vec3(vSource, 1.0);
    vec2 picture = vec2(dot(uRow0, point), dot(uRow1, point)) / dot(uRow2, point);
    float mask = texture2D(uMask, uMaskOrigin + picture.x * uMaskX + picture.y * uMaskY).r;
    gl_FragColor = colour * smoothstep(uCentre - uHalfWidth, uCentre + uHalfWidth, mask);
}
