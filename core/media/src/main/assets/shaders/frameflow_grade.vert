#version 100
// FRAMEFLOW colour grade: places the quad and passes where each corner reads the source.

attribute vec4 aFramePosition;
attribute vec2 aSourceCoord;

varying vec2 vSource;
// The output frame, 0..1 with y down, for the vignette.
varying vec2 vFrame;

void main() {
    gl_Position = aFramePosition;
    vSource = aSourceCoord;
    vFrame = vec2(aFramePosition.x * 0.5 + 0.5, 0.5 - aFramePosition.y * 0.5);
}
