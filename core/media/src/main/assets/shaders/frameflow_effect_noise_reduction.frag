#version 100
// FRAMEFLOW noise reduction: a 5x5 bilateral filter, which smooths small differences and
// keeps edges, mixed in by the intensity.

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

varying vec2 vSource;

void main() {
    vec4 centre = texture2D(uSource, vSource);
    if (uIntensity <= 0.0) {
        gl_FragColor = centre;
        return;
    }
    float range = 0.02 + 0.12 * uIntensity;
    vec3 sum = vec3(0.0);
    float weights = 0.0;
    for (int y = -2; y <= 2; y++) {
        for (int x = -2; x <= 2; x++) {
            vec2 offset = vec2(float(x), float(y));
            vec4 tap = texture2D(uSource, vSource + offset * uTexelSize);
            vec3 c = tap.rgb;
            vec3 d = c - centre.rgb;
            // Spatial sigma 1.5 pixels; range sigma as above. Clear pixels bring no colour in.
            float w = exp(-dot(offset, offset) / 4.5 - dot(d, d) / (2.0 * range * range)) * tap.a;
            sum += c * w;
            weights += w;
        }
    }
    gl_FragColor = vec4(mix(centre.rgb, sum / max(weights, 0.0001), uIntensity), centre.a);
}
