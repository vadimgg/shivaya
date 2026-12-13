#version 300 es
precision highp float;
precision highp int;
#include "Kindle.glsl"

uniform sampler2D painting;
uniform sampler2D atlas;
uniform TextU text;
uniform float dim;
out vec4 fragColor;

void main() {
    vec2 size = vec2(text.w, text.h);
    vec2 sp = vec2(gl_FragCoord.x, text.h - gl_FragCoord.y);
    vec3 scene = texture(painting, gl_FragCoord.xy / size).rgb;
    fragColor = finishColor(mantra(scene, sp, text, atlas) * (1.0 - 0.92 * dim), sp);
}
