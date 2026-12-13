#version 300 es
// Kailash.metal's bloomBright, in GLSL ES 3.00 (Kailash.glsl says how the port follows Metal). Offscreen: gl_FragCoord
// is Metal's position as it is.
precision highp float;
precision highp int;
#include "Kailash.glsl"

uniform BloomU b;
uniform sampler2D src;

out vec4 fragColor;

/// A quarter-size (or half-size) copy of `src`'s bright light: four bilinear taps average each 4 × 4 block.
void main() {
    vec2 uv = gl_FragCoord.xy * b.texel;
    vec3 c = 0.25 * (texture(src, uv + vec2(-b.step.x, -b.step.y)).rgb + texture(src, uv + vec2(b.step.x, -b.step.y)).rgb
                   + texture(src, uv + vec2(-b.step.x, b.step.y)).rgb + texture(src, uv + vec2(b.step.x, b.step.y)).rgb);
    float l = dot(c, vec3(0.3, 0.5, 0.2));
    float from = b.threshold < 0.0 ? -1.0 : BLOOM_THRESHOLD;
    fragColor = vec4(c * smoothstep(from, from + BLOOM_KNEE, l), 1.0);
}
