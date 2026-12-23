#version 100
// FRAMEFLOW shake: the picture moved by smooth 8 Hz noise and zoomed just enough that no edge
// shows.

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
// The drift, -1..1 each way.
uniform vec2 uMotion;

varying vec2 vSource;

void main() {
    vec4 centre = texture2D(uSource, vSource);
    if (uIntensity <= 0.0) {
        gl_FragColor = centre;
        return;
    }
    float zoom = 1.0 + 0.04 * uIntensity;
    // Never further than the zoom leaves room for.
    float reach = min(0.02 * uIntensity, 0.5 - 0.5 / zoom);
    gl_FragColor = texture2D(uSource, (vSource - 0.5) / zoom + 0.5 + uMotion * reach);
}
