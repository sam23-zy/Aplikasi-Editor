#version 100
// FRAMEFLOW image layer: places the layer's quad and passes where each corner reads its picture.

attribute vec4 aFramePosition;
attribute vec2 aSourceCoord;

varying vec2 vSource;

void main() {
    gl_Position = aFramePosition;
    vSource = aSourceCoord;
}
