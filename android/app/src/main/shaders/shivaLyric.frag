#version 300 es
// Kindle.metal's shivaLyric (a SwiftUI shader there, filling the word's rectangle), in GLSL ES 3.00 (Kindle.glsl says
// how the port follows Metal), drawn by ShivaLyrics.kt into its own view: a band down the screen through which the
// word's slot rises. Its arguments are the uniforms below, in Metal's order, with Metal's names (but `layout`); `top` and `opacity`
// are the view's: where the slot's top is in it (px, from the view's top), and the word's opacity (SwiftUI's
// `.opacity`), which multiplies the premultiplied colour as a view's would.
precision highp float;
precision highp int;
#include "Kindle.glsl"

uniform float width;                // the slot's width on screen (px)
uniform vec2 slot;                  // the slot (pt)
uniform vec3 slotLayout;            // Metal's `layout` (a word GLSL keeps): the split, the baseline, the capitals' height (pt)
uniform vec2 level;                 // the print's light and its wider glow's
uniform vec2 mask;                  // the stage's soft edge, and the word's rise (pt)
uniform vec4 light;
uniform vec4 accent;
uniform sampler2D atlas;
uniform float top;
uniform float opacity;
uniform float viewHeight;           // the view (px)

out vec4 fragColor;

void main() {
    // Metal's position is from the shape's top left, GL's from the view's bottom left: the flip, and the slot's place
    vec2 sp = vec2(gl_FragCoord.x, viewHeight - gl_FragCoord.y - top);
    vec2 c = sp * (slot.x / width);
    // clamp_to_zero: nothing outside the slot. iOS hands SwiftUI the masks as a linear-sRGB image, which it reads in
    // display values, as the colours are: encoded the same here
    vec3 masks = toSRGB(sampleS(atlas, c / slot).rgb);
    float split = slotLayout.x, base = slotLayout.y, cap = slotLayout.z;
    float down = saturate((c.y - (base - cap)) / cap);
    vec3 ink = c.y > split ? accent.rgb : mix(light.rgb, accent.rgb, down);
    // A soft edge across the stage lets the upper strokes arrive first as the word moves through it.
    float reveal = 1.0 - smoothstep(mask.x, mask.x + 36.0, c.y + mask.y);
    float coverage = masks.r * level.x * reveal;
    float glow = (0.24 * masks.g * level.x + 0.30 * masks.b * level.y) * reveal;
    vec3 rgb = saturate(ink * coverage + accent.rgb * glow);
    fragColor = vec4(rgb, max(coverage, max(rgb.r, max(rgb.g, rgb.b)))) * opacity;
}
