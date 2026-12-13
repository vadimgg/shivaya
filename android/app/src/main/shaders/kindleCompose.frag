#version 300 es
precision highp float;
precision highp int;
#include "Kindle.glsl"

uniform sampler2D painting;
uniform sampler2D displayPainting;
uniform sampler2D atlas;
uniform TextU text;
uniform float dim;
uniform bool useDisplayPainting;
uniform bool wordsVisible;
out vec4 fragColor;

void main() {
    vec2 size = vec2(text.w, text.h);
    vec2 sp = vec2(gl_FragCoord.x, text.h - gl_FragCoord.y);
    vec2 uv = gl_FragCoord.xy / size;
    bool hasLyric = wordsVisible && insideMantra(mantraSlot(sp, text), text);
    if (useDisplayPainting && !hasLyric) {
        fragColor = ditherColor(texture(displayPainting, uv).rgb, sp);
        return;
    }
    vec3 scene = texture(painting, uv).rgb;
    if (hasLyric) scene = mantra(scene, sp, text, atlas);
    fragColor = finishColor(scene * (1.0 - 0.92 * dim), sp);
}
