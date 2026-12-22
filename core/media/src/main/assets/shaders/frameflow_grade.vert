#version 100
// FRAMEFLOW colour grade: places the quad and passes where each corner reads the source.

attribute vec4 aFramePosition;
attribute vec2 aSourceCoord;
// Where the corner sits in the photo's frame, 0..1 with y down, for the vignette.
attribute vec2 aFrameCoord;

varying vec2 vSource;
varying vec2 vFrame;

void main() {
    gl_Position = aFramePosition;
    vSource = aSourceCoord;
    vFrame = aFrameCoord;
}
