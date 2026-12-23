#version 100
// FRAMEFLOW key and mask: an overlay's chroma key, then its mask, in one pass over its own
// picture: the colour despilled, the opacity multiplied. The maths mirror KeyMaths line by line.

#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform sampler2D uSource;

// 1 when there is a key.
uniform float uKeyOn;
// The key colour's BT.601 chroma: Cb, Cr.
uniform vec2 uKeyChroma;
// Where the key starts to leave colour (edge), where it leaves all of it (end), and where its
// spill stops (spill end): edge = 0.02 + 0.30 strength, end = edge + 0.001 + 0.25 softness,
// spill end = edge + 0.15 + 0.25 softness.
uniform float uKeyEdge;
uniform float uKeyEnd;
uniform float uSpillEnd;
// How much of the key's cast is pulled out next to it.
uniform float uSpill;

// 1 when there is a mask.
uniform float uMaskOn;
// 0 linear, 1 mirror, 2 circle, 3 rectangle.
uniform float uMaskShape;
// The mask's centre, as fractions of the picture with y down.
uniform vec2 uMaskCenter;
// The mask's width and height, in picture heights.
uniform vec2 uMaskSize;
// Cos and sin of the mask's turn, undone.
uniform vec2 uMaskTurn;
// Half the feather, at least 0.0001, in picture heights.
uniform float uMaskFeather;
// A rectangle's corner radius, in picture heights.
uniform float uMaskRadius;
// 1 shows the outside instead.
uniform float uMaskInvert;
// The picture's width over its height.
uniform float uAspect;

varying vec2 vSource;

vec2 chroma(vec3 c) {
    return vec2(-0.168736 * c.r - 0.331264 * c.g + 0.5 * c.b, 0.5 * c.r - 0.418688 * c.g - 0.081312 * c.b);
}

float roundedBoxDistance(vec2 p, vec2 halfSize, float radius) {
    vec2 q = abs(p) - halfSize + radius;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
}

float maskAlpha(vec2 at) {
    // Picture fractions with v down; Media3's pictures have v = 0 at the bottom.
    vec2 q = vec2((at.x - uMaskCenter.x) * uAspect, (1.0 - at.y) - uMaskCenter.y);
    vec2 p = vec2(q.x * uMaskTurn.x - q.y * uMaskTurn.y, q.x * uMaskTurn.y + q.y * uMaskTurn.x);
    vec2 halfSize = uMaskSize / 2.0;
    float inside;
    if (uMaskShape < 0.5) {
        // Keeps the side above the line.
        inside = -p.y;
    } else if (uMaskShape < 1.5) {
        inside = halfSize.y - abs(p.y);
    } else if (uMaskShape < 2.5) {
        inside = (1.0 - length(p / halfSize)) * min(halfSize.x, halfSize.y);
    } else {
        inside = -roundedBoxDistance(p, halfSize, uMaskRadius);
    }
    float alpha = smoothstep(-uMaskFeather, uMaskFeather, inside);
    return uMaskInvert > 0.5 ? 1.0 - alpha : alpha;
}

void main() {
    vec4 c = texture2D(uSource, vSource);
    vec3 rgb = c.rgb;
    float alpha = c.a;
    if (uKeyOn > 0.5) {
        float d = distance(chroma(rgb), uKeyChroma);
        float amount = uSpill * (1.0 - smoothstep(uKeyEdge, uSpillEnd, d));
        float luma = dot(rgb, vec3(0.299, 0.587, 0.114));
        rgb = rgb + (vec3(luma) - rgb) * amount;
        alpha *= smoothstep(uKeyEdge, uKeyEnd, d);
    }
    if (uMaskOn > 0.5) {
        alpha *= maskAlpha(vSource);
    }
    gl_FragColor = vec4(rgb, alpha);
}
