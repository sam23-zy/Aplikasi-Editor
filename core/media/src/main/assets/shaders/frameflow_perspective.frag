#version 100
// FRAMEFLOW photo perspective: each point of the frame reads the cropped picture through the
// homography (rows uRow0..uRow2) from frame fractions to picture fractions, both with y down.
// The picture is held upright, as GL textures are, so its top row is at v = 1.

#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform sampler2D uSource;
uniform vec3 uRow0;
uniform vec3 uRow1;
uniform vec3 uRow2;

varying vec2 vSource;

void main() {
    vec3 point = vec3(vSource, 1.0);
    float w = dot(uRow2, point);
    vec2 picture = vec2(dot(uRow0, point), dot(uRow1, point)) / w;
    gl_FragColor = texture2D(uSource, vec2(picture.x, 1.0 - picture.y));
}
