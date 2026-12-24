#version 100
// FRAMEFLOW layer finish: a layer taking part in a transition, set over the opaque canvas colour
// (so its letterbox and see-through parts never show the layer beneath, and match the clips around
// it), mixed toward a dip colour, then cut by a soft wipe edge or circle. The alpha it leaves is
// straight, as Media3's compositor blends.

precision mediump float;

uniform sampler2D uSource;
// 1 to set the picture over the opaque uBackdrop first.
uniform float uOpaque;
uniform vec3 uBackdrop;
uniform vec3 uDipColor;
uniform float uDip;
// 0 no cut, 1 a wipe, 2 a circle.
uniform float uShape;
// A wipe measures u = dot(xy, frame) + z, 0..1 across the frame, and shows u below the edge.
uniform vec3 uAxis;
// The wipe's edge or the circle's radius, 0..1.
uniform float uEdge;
uniform float uFeather;
// Width over height, so a circle is round.
uniform float uAspect;

varying vec2 vSource;

float shown(float u) {
    float edge = mix(-uFeather, 1.0 + uFeather, uEdge);
    return 1.0 - smoothstep(edge - uFeather, edge + uFeather, u);
}

void main() {
    vec4 color = texture2D(uSource, vSource);
    vec3 rgb = mix(color.rgb, color.rgb * color.a + uBackdrop * (1.0 - color.a), uOpaque);
    float alpha = mix(color.a, 1.0, uOpaque);
    rgb = mix(rgb, uDipColor, uDip);
    // Where this pixel is in the frame, 0..1 with y down: Media3's frames have v = 1 at the top.
    vec2 frame = vec2(vSource.x, 1.0 - vSource.y);
    float cut = 1.0;
    if (uShape > 1.5) {
        vec2 fromCentre = (frame - 0.5) * vec2(uAspect, 1.0);
        cut = shown(length(fromCentre) / length(vec2(uAspect, 1.0) * 0.5));
    } else if (uShape > 0.5) {
        cut = shown(dot(uAxis.xy, frame) + uAxis.z);
    }
    gl_FragColor = vec4(rgb, alpha * cut);
}
