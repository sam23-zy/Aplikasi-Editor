#version 100
// FRAMEFLOW cut-out: the framed photo over what shows behind its subject. Each point of the frame
// (vSource, fractions with y down) reads the photo from the pass texture (held upright, so its top
// row is at v = 1), the subject's coverage from the mask (a bitmap, top row at v = 0) through the
// photo's framing, and the background: one colour, or a picture read through uBack*, which is
// another photo covering the frame or the photo blurred.

#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform sampler2D uSource;
uniform sampler2D uMask;
uniform sampler2D uBackground;
uniform vec2 uMaskOrigin;
uniform vec2 uMaskX;
uniform vec2 uMaskY;
uniform vec2 uBackOrigin;
uniform vec2 uBackX;
uniform vec2 uBackY;
uniform vec4 uColour;
// 0: the colour; 1: the background picture.
uniform float uMode;
// The coverage edge: smoothstep(centre - half width, centre + half width, mask).
uniform float uCentre;
uniform float uHalfWidth;

varying vec2 vSource;

void main() {
    vec2 frame = vSource;
    vec4 photo = texture2D(uSource, vec2(frame.x, 1.0 - frame.y));
    float mask = texture2D(uMask, uMaskOrigin + frame.x * uMaskX + frame.y * uMaskY).r;
    float coverage = smoothstep(uCentre - uHalfWidth, uCentre + uHalfWidth, mask);
    vec4 behind = uMode < 0.5 ? uColour : texture2D(uBackground, uBackOrigin + frame.x * uBackX + frame.y * uBackY);
    gl_FragColor = vec4(mix(behind.rgb, photo.rgb, coverage), 1.0);
}
