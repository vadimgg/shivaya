#version 300 es
// Kindle.metal's speckVertex, in GLSL ES 3.00 (Kindle.glsl says how the port follows Metal).
precision highp float;
precision highp int;
#include "Kindle.glsl"

// ---- The specks: drawn after the painting and the words, added on. Each flies in from below and around to its
// place in a letter as the word forms, and drifts up and away as it dissolves.

uniform TextU t;
in vec4 speck;                  // MantraAtlas's specks: (x, y ref px within the slot, seed 0…1, word)
out vec3 color;

void main() {
    vec4 sk = speck;
    vec4 wd = t.word[int(sk.w)];
    float formed = sk.y > t.split ? wd.z : wd.x;
    float h1 = fract(sk.z * 13.7), h2 = fract(sk.z * 71.3), h3 = fract(sk.z * 191.9), h4 = fract(sk.z * 457.1);
    float fly = saturate((formed - 0.55 * h1) / 0.45);          // its own flight in
    float leave = saturate((wd.y - 0.55 * h2) / 0.45);          // and out
    vec2 from = vec2((h3 - 0.5) * 80.0, 24.0 + 70.0 * h4);
    vec2 away = vec2((h4 - 0.5) * 70.0, -(30.0 + 100.0 * h3));
    vec2 off = from * pow(1.0 - fly, 2.5) + away * leave * leave;
    vec2 sp = vec2(t.ox, t.oy) + (sk.xy + off + vec2(0.0, lift(wd, t.rise))) * t.k;
    float a = smoothstep(0.0, 0.15, fly) * (1.0 - smoothstep(0.55, 1.0, fly))
            + smoothstep(0.0, 0.1, leave) * (1.0 - leave);
    a *= 0.7 + 0.3 * sin(t.clock * (3.0 + 4.0 * h1) + sk.z * 50.0);
    gl_Position = a > 0.004 ? vec4(sp.x / t.w * 2.0 - 1.0, 1.0 - sp.y / t.h * 2.0, 0.0, 1.0) : vec4(2.0, 2.0, 0.0, 1.0);
    gl_PointSize = (1.6 + 2.6 * h2) * t.k;
    color = vec3(1.0, 0.84, 0.58) * a * 0.9;
}
