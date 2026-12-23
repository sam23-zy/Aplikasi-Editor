#version 100
// FRAMEFLOW VHS: colour smeared sideways, scanlines, a tracking band rising every 4 s with its
// rows jittered, and noise.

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
// Changes 24 times a second: the noise and the band's jitter.
uniform float uSeed;
// Where the tracking band is: 0..1 over 4 s.
uniform float uPhase;

varying vec2 vSource;

// A number in 0..1 that looks random, the same for the same point.
float hash(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

const vec3 TO_Y = vec3(0.299, 0.587, 0.114);

void main() {
    vec4 centre = texture2D(uSource, vSource);
    if (uIntensity <= 0.0) {
        gl_FragColor = centre;
        return;
    }
    vec2 at = vSource;
    // The tracking band: 6% of the height, rising from below the frame to above it.
    float bandCentre = uPhase * 1.2 - 0.1;
    float inBand = 1.0 - smoothstep(0.0, 0.03, abs(at.y - bandCentre));
    float row = floor(at.y * uFrameSize.y / 2.0);
    at.x += inBand * (hash(vec2(row, uSeed * 613.0)) - 0.5) * 0.02 * uIntensity;
    vec3 c = texture2D(uSource, at).rgb;
    // Colour smeared to the right: read from up to 0.6% of the width to the left.
    float smear = 0.006 * uIntensity;
    vec3 smeared = (c
        + texture2D(uSource, at - vec2(smear / 3.0, 0.0)).rgb
        + texture2D(uSource, at - vec2(smear * 2.0 / 3.0, 0.0)).rgb
        + texture2D(uSource, at - vec2(smear, 0.0)).rgb) / 4.0;
    vec3 colour = vec3(dot(c, TO_Y)) + smeared - vec3(dot(smeared, TO_Y));
    // Scanlines every 3 pixels or more, up to 15% darker.
    float period = max(3.0, min(uFrameSize.x, uFrameSize.y) / 270.0);
    float line = 0.5 + 0.5 * cos(at.y * uFrameSize.y / period * 6.2831853);
    colour *= 1.0 - 0.15 * uIntensity * line;
    colour += inBand * 0.06 * uIntensity;
    colour += (hash(floor(vSource * uFrameSize) + uSeed * 997.0) - 0.5) * 0.12 * uIntensity;
    gl_FragColor = vec4(clamp(colour, 0.0, 1.0), centre.a);
}
