#version 300 es
// Kailash.metal's bloomCompose, in GLSL ES 3.00 (Kailash.glsl says how the port follows Metal). The one pass drawn into
// the view's own surface, whose first row is its bottom: here, and only here, Metal's position is flipped.
precision highp float;
precision highp int;
#include "Kailash.glsl"

uniform BloomU b;
uniform sampler2D scene;
uniform sampler2D near;
uniform sampler2D far;

out vec4 fragColor;

/// The picture with its glow: the light under the glow a little softened, the glow screened over it.
void main() {
    // Metal's position is from the target's top left, GL's from its bottom left: the port's one flip
    vec2 pos = vec2(gl_FragCoord.x, float(textureSize(scene, 0).y) - gl_FragCoord.y);
    vec2 uv = pos * b.texel;
    vec4 base = texelFetch(scene, ivec2(pos), 0);
    // Bloom is clipped to the reveal coverage. A transparent pixel needs no bloom samples.
    if (base.a == 0.0) {
        fragColor = vec4(0.0);
        return;
    }
    vec3 col = base.rgb;
    vec3 glow = BLOOM_NEAR * texture(near, uv).rgb + BLOOM_FAR * texture(far, uv).rgb;
    col *= 1.0 - BLOOM_DIM * saturate(dot(glow, vec3(0.3, 0.5, 0.2)) * 2.0);
    col = 1.0 - (1.0 - col) * (1.0 - saturate(glow * BLOOM_GAIN));
    float shade = b.bottomShade * saturate((uv.y - 0.62) / 0.38);
    fragColor = vec4(min(col, vec3(base.a)) * (1.0 - shade), base.a);
}
