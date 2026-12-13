#version 300 es
precision highp float;
precision highp int;
#include "Kindle.glsl"

uniform vec4 sampleTime; // clock, energy, time after impact, and drop seed
uniform vec2 geometry; // profile width in texels, y of the impact in image pixels
out vec4 fragColor;

void main() {
    if (gl_FragCoord.y < 1.0) {
        float angle = (gl_FragCoord.x / geometry.x - 0.5) * AURA_TURN;
        fragColor = directionalAura(vec2(cos(angle), sin(angle)), sampleTime.x, sampleTime.y, true);
    } else {
        int x = int(gl_FragCoord.x);
        float after = sampleTime.z;
        fragColor = vec4(0.0);
        if (x >= 2 * SPLATTER || after <= 0.0 || after >= SPLASH_MAX_LIFE + SPLASH_LAUNCH_SPREAD) return;
        Streak streak = splashStreak(x / 2, sampleTime.w, after, geometry.y);
        fragColor = x % 2 == 0 ? vec4(streak.brightness, streak.inverseRadiusSquared, 0.0, 0.0)
            : vec4(streak.tail, streak.segment);
    }
}
