#version 300 es
// Kailash.metal's bloomBlur, in GLSL ES 3.00 (Kailash.glsl says how the port follows Metal). Offscreen: gl_FragCoord is
// Metal's position as it is.
precision highp float;
precision highp int;
#include "Kailash.glsl"

uniform BloomU b;
uniform sampler2D src;

out vec4 fragColor;

/// `src` blurred one way (b.step) with a gaussian of b.sigma px.
void main() {
    vec2 uv = gl_FragCoord.xy * b.texel;
    vec3 sum = vec3(0.0);
    float total = 0.0;
    // TODO: [perf] Every pixel of the four blur passes works out the same 25 weights (25 exp() and divisions) and
    // their total, though they depend only on b.sigma (3 or 4). Work the 13 normalised weights out once per sigma in
    // KailashRenderer (at create) and pass them as `uniform float weights[13]` (the tap at ±i takes weights[i]), so
    // a pixel only samples and multiply-adds; the image stays the same to float rounding. Same in Kailash.metal.
    for (int i = -12; i <= 12; i++) {
        float w = exp(-float(i * i) / (2.0 * b.sigma * b.sigma));
        sum += w * texture(src, uv + float(i) * b.step).rgb;
        total += w;
    }
    fragColor = vec4(sum / total, 1.0);
}
