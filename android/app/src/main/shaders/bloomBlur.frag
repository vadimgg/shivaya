#version 300 es
// Kailash.metal's bloomBlur, in GLSL ES 3.00 (Kailash.glsl says how the port follows Metal). Offscreen: gl_FragCoord is
// Metal's position as it is.
precision highp float;
precision highp int;
#include "Kailash.glsl"

uniform BloomU b;
uniform sampler2D src;
uniform vec2 taps[7]; // texel offset and normalized weight, one pair of neighbors per sample

out vec4 fragColor;

/// `src` blurred one way (b.step), using linear filtering to combine adjacent Gaussian taps.
void main() {
    vec2 uv = gl_FragCoord.xy * b.texel;
    vec3 sum = taps[0].y * texture(src, uv).rgb;
    for (int i = 1; i < 7; i++) {
        vec2 step = taps[i].x * b.step;
        sum += taps[i].y * (texture(src, uv - step).rgb + texture(src, uv + step).rgb);
    }
    fragColor = vec4(sum, 1.0);
}
