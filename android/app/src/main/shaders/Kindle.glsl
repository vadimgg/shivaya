// The GLSL ES 3.00 port of ios/Chant/Graphics/Kindle.metal: this file holds what Kindle.metal declares outside its stage
// functions (the uniforms' structs and the helpers), in its order and with its comments; each stage function is in its
// own file, named after it (kindleVertex.vert, kindleFragment.frag, speckVertex.vert, speckFragment.frag), which
// includes this one. The loader (SkyContext.kt) resolves the `#include` lines textually. A change on one side should be
// easy to find on the other: keep the names, the order and the comments as Metal's.
//
// The port's only departures from Metal, each in one place:
// - Metal measures a fragment's place from the drawable's top left, GL's gl_FragCoord from its bottom left: the flip
//   is done once, where kindleFragment takes its `sp`. The specks' clip-space y already points up as GL's does, and the
//   textures are uploaded with their top row first, so their coordinates are Metal's (0 at the image's top).
// - GLSL converts nothing: every number that is a float is written as one (`2.0`, not `2`).
// - GLSL's smoothstep is undefined with its edges reversed, which Metal's allows: those are written as
//   `1.0 - smoothstep(lower, upper, x)`, the same curve.
// - Metal's samplers become sampleS / sampleSoft below.
#include "KindleConstants.glsl"

// The session's sky, from the user's frames (images/animation, tools/awaken.py) as layers of light laid one over
// another, driven by KindleLight (KindleLight.kt, through KindleRenderer.kt). Each recitation begins in absolute
// darkness. A drop of light falls down the beam (frame 1's light), in the aura's own gold, a drop of water filled with
// light, its trail wavering and curling as it fades, and lands on the linga exactly as "Aum" sounds: a soft splash,
// the stone wakes as its light runs down over it like poured water, and one soft pulse runs out through the aura,
// which starts dim and grows more intense as it takes in the trail's light. Charged, the stone's painted aura comes
// quietly alive: its fine light streams outward along its rays, its glow shifts and swells by sector, light travels
// round the rim, it wavers faintly like warm air and swells with the voice. "Namah" quickens it all and is the aura's
// peak: the disk about its foot ignites (frame 2's light) and a vibrant glow gathers (frame 4's). "Shivaya" is the
// universe's: the energy the stone cannot contain overflows into it (frame 5's), a wave of light on its front, stars
// kindling, light streaming along its filaments through the held vowel. As the voice ends it collapses, quickly at
// first, slowing down slowly, into darkness again.
// Everything lit is quietly alive, slow and slight: soft patches of light drift across the painting, the clouds drift,
// light circles the disk, each layer glimmers at its own pace, the stars twinkle. Lighting is in linear light,
// encoded here with dither. Over it all, the mantra's words; in stillness only the rim and the words.

// Must match KindleRenderer.kt's uniforms, field for field (each set by name: "u.w", …).
struct KindleU {
    float w, h;                 // drawable px
    float ox, oy, s;            // drawable px = (ox, oy) + image px * s
    float iw, ih;               // painting size (image px)
    float progress;             // how far the overflow has spread: 0 … 1.2 every layer everywhere
    float gain;                 // dims a little as it folds
    float presence;             // the linga itself: 0 in the darkness, 1 once the drop strikes it, 0 once folded
    float voice;                // 0…1
    float energy;               // the aura's own clock: it runs faster as "Namah" accelerates and "Shivaya" peaks
    float clock;                // seconds: everything's slow life
    float entering;             // 1 from the drop's strike while it builds up, 0 as it folds
    float fall;                 // seconds since the drop of light set off down the beam; < 0 none
    float fallTime;             // seconds it falls: it strikes the stone as "Aum" sounds
    float charge;               // how charged the aura is: fed by the drop's light, peaks on "Namah", settles, calms
    float fed;                  // how much of the drop's light the stone has taken in: 0 as it strikes … 1
    float glowing;              // frame 4's glow about the stone, spread out from its foot through "Namah": 0 … 1
    float cosmos;               // the universe to the fore while "Shivaya" is held: 0 … 1
    float seed;                 // which recitation's drop it is: its splash scatters differently each time
    float resting;              // the quiet screens' golden rim in the darkness: 0 … 1
    float dropTop;              // where the drop gathers and lets go (image y): just below the screen's top edge
    float quiet;                // stillness: 0 the full painting … 1 only the golden rim and the words, sparing power
    float quietRim;             // the rim's light in stillness, glowing softly on each "Aum"
    float dim;                  // the listener's dimming: 0 … 1, everything nearly black, the chant going on
    float hang;                 // the drop gathers this long (s), hanging, before it lets go (0: it falls at once)
    float pull;                 // then falls ever faster: its place down the beam ∝ time^pull (2 is a weight's fall)
    float impactX, impactY;     // the drop endpoint on the painting, shared with the setup reveal
};

// The painting's places and the drop's tuning come from shared/chant-assets/aum.json (KindleConstants.glsl).
// HEART (KindleConstants.glsl): the middle of the stone (image px)
// BASE (KindleConstants.glsl): the bright point at its foot, the disk's centre
// TRAIL, TRAIL_END (KindleConstants.glsl): its trail fades in ~TRAIL s, gone TRAIL_END s after the drop

// (kindleVertex: kindleVertex.vert)

// Metal's samplers, both clamp_to_zero (nothing beyond the texture's edge; GL ES 3.0 has no border colour, so the
// textures clamp to their edge and these give nothing outside 0 … 1): `s` linear, reading the full-size image only
// (Metal's sampler without mip filter; the textures with mipmaps filter between levels, at level 0 here), and `soft`
// linear between mip levels, at a given level.
float inside(vec2 uv) { return step(0.0, uv.x) * step(0.0, uv.y) * step(uv.x, 1.0) * step(uv.y, 1.0); }
vec4 sampleS(sampler2D tex, vec2 uv) { return textureLod(tex, uv, 0.0) * inside(uv); }
vec4 sampleSoft(sampler2D tex, vec2 uv, float lod) { return textureLod(tex, uv, lod) * inside(uv); }

// Metal's helpers that GLSL lacks.
float saturate(float x) { return clamp(x, 0.0, 1.0); }
vec3 saturate(vec3 x) { return clamp(x, 0.0, 1.0); }
float length_squared(vec2 v) { return dot(v, v); }

float hash(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    vec2 s = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1, 0)), s.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), s.x), s.y);
}

float hash3(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}

// Kindle.metal's noise3, renamed: desktop GLSL, which ANGLE and some drivers translate to, has a built-in noise3.
float valueNoise3(vec3 p) {
    vec3 i = floor(p), f = fract(p), s = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash3(i), hash3(i + vec3(1, 0, 0)), s.x), mix(hash3(i + vec3(0, 1, 0)), hash3(i + vec3(1, 1, 0)), s.x), s.y),
               mix(mix(hash3(i + vec3(0, 0, 1)), hash3(i + vec3(1, 0, 1)), s.x), mix(hash3(i + vec3(0, 1, 1)), hash3(i + 1.0), s.x), s.y),
               s.z);
}

// The aura's large swells depend only on direction and the two clocks.
const float AURA_TURN = 6.28318530718;

vec4 directionalAura(vec2 dir, float t, float e, bool litRim) {
    return vec4(
        valueNoise3(vec3(dir * 1.8, t * 0.04 + 21.0)),
        valueNoise3(vec3(dir * 1.4, t * 0.06 + 11.0)),
        valueNoise3(vec3(dir * 2.6, e * 0.08 + 5.0)),
        litRim ? valueNoise3(vec3(dir * 4.5, t * 0.12 + e * 0.05 + 2.0)) : 0.5
    );
}

float sq(float x) { return x * x; }

vec3 softclip(vec3 x) {
    const float k = 0.75;
    return mix(x, k + (1.0 - k) * (1.0 - exp(-(x - k) / (1.0 - k))), greaterThan(x, vec3(k)));
}

vec3 toSRGB(vec3 c) {
    c = saturate(c);
    return mix(1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, c * 12.92, lessThanEqual(c, vec3(0.0031308)));
}

vec3 displayColor(vec3 col) {
    return toSRGB(softclip(col));
}

vec4 ditherColor(vec3 col, vec2 sp) {
    return vec4(col + (hash(sp) - 0.5) / 255.0, 1.0);
}

vec4 finishColor(vec3 col, vec2 sp) {
    return ditherColor(displayColor(col), sp);
}

// ---- The mantra's words (MantraAtlas.kt): the word in Roman capitals over its Devanagari between fine lines.
// Each gathers out of specks of light as it is sung and dissolves back into them, drifting up, as the next comes.

// Must match KindleRenderer.kt's text uniforms, field for field (each set by name: "text.w", …).
struct TextU {
    vec4 word[3];               // per word: (formed 0…1, gone 0…1, its Devanagari line formed, that word's half width)
    float w, h;                 // drawable px
    float k;                    // drawable px per ref px (MantraAtlas: a 1206 px wide screen)
    float ox, oy;               // drawable px of the slots' top left
    float sw, sh;               // one slot, ref px
    float split;                // ref px from a slot's top: below it, the Devanagari line
    float base, cap;            // the word's baseline and capital height, ref px
    float rise;                 // ref px a word rises into place, and drifts up as it goes
    float clock, voice;
};

float lift(vec4 wd, float rise) {     // + is down: up into place, then on up as it goes
    return rise * sq(1.0 - wd.x) - 1.4 * rise * pow(wd.y, 1.5);
}

struct LetterReveal {
    float formed, arriving, leaving, spark;
};

LetterReveal revealLetters(vec2 c, vec4 word, float width, float split) {
    bool sub = c.y > split;
    float formed = sub ? word.z : word.x;
    float off = abs(c.x - width / 2.0);

    // Grains of light form and dissolve at different moments. The fine lines draw outward from the word.
    float n = 0.12 + 0.88 * (0.75 * hash(floor(c / 2.0)) + 0.25 * noise(c / 40.0));
    float arriving = smoothstep(n - 0.12, n, formed);
    if (sub && off > word.w + 4.0) {
        float reach = word.w + 4.0 + formed * (width / 2.0 - word.w);
        arriving = 1.0 - smoothstep(reach - 60.0, reach, off);
    }
    float leaving = 1.0 - smoothstep(n - 0.12, n, word.y);
    float spark = (formed < 0.999 ? exp(-sq((formed - n) / 0.04)) : 0.0)
                + (word.y > 0.001 ? exp(-sq((word.y - n) / 0.04)) : 0.0);
    return LetterReveal(formed, arriving, leaving, spark);
}

vec2 mantraSlot(vec2 sp, TextU t) { return (sp - vec2(t.ox, t.oy)) / t.k; }

bool insideMantra(vec2 slot, TextU t) {
    // All words rise within these limits. Pixels outside the lyric band need no per-word work.
    return slot.x >= 0.0 && slot.x <= t.sw && slot.y >= -1.4 * t.rise && slot.y <= t.sh + t.rise;
}

vec3 mantra(vec3 col, vec2 sp, TextU t, sampler2D atlas) {
    vec2 slot = mantraSlot(sp, t);
    if (!insideMantra(slot, t)) return col;
    for (int i = 0; i < 3; i++) {
        vec4 wd = t.word[i];
        if (wd.x < 0.001 || wd.y > 0.999) continue;
        vec2 c = slot - vec2(0.0, lift(wd, t.rise));
        if (c.y < 0.0 || c.y > t.sh) continue;
        vec3 a = sampleS(atlas, vec2(c.x / t.sw, (c.y + float(i) * t.sh) / (3.0 * t.sh))).rgb;
        if (all(equal(a, vec3(0.0)))) continue;
        bool sub = c.y > t.split;
        float formed = sub ? wd.z : wd.x;
        float shown = smoothstep(0.0, 1.0, formed) * (1.0 - wd.y);
        float glow = shown * (0.35 * a.g + 0.22 * a.b) * (0.8 + 0.6 * t.voice);
        if (a.r > 0.0) {
            LetterReveal letter = revealLetters(c, wd, t.sw, t.split);
            float down = saturate((c.y - (t.base - t.cap)) / t.cap);
            vec3 ink = sub ? vec3(1.0, 0.62, 0.26) : mix(vec3(1.0, 0.86, 0.62), vec3(0.92, 0.5, 0.2), down);
            col = mix(col, ink, a.r * letter.arriving * letter.leaving) + ink * a.r * letter.spark * 1.2;
        }
        col += vec3(1.0, 0.45, 0.12) * glow;
    }
    return col;
}

// (shivaLyric, Shiva's letters and halo: a SwiftUI layer effect on iOS, ported with ShivaLyrics.)

/// The drop's place down the beam (0…1) after `x` of its fall (0…1): it falls from rest, gathering speed like a
/// weight. And its inverse: when it passed `f` of the way down.
float dropAt(float x, float pull) { return pow(x, pull); }
float passedAt(float f, float pull) { return pow(f, 1.0 / pull); }
/// The stone's outline from above: the y of its surface `adx` image px either side of its axis (measured from the stone
/// mask): the crown, its steep sides, the skirt; nothing beyond it.
float domeAt(float adx) {
    if (adx <= 40.0) return 680.0 + adx * adx / 80.0 + sq(max(adx - 22.0, 0.0)) * 0.027;
    if (adx <= 48.0) return mix(709.0, 760.0, (adx - 40.0) / 8.0);
    if (adx <= 82.0) return 760.0 + (adx - 48.0) * 0.75;
    return 1e4;
}
const float SPLASH_MAX_SPEED = 220.0;
const float SPLASH_MAX_LIFE = 0.85;
const float SPLASH_LAUNCH_SPREAD = 0.03;
const float SPLASH_STREAK_TIME = 0.022;

// Position relative to the drop's impact point keeps the small segments precise in a half-float texture.
struct Streak {
    vec2 tail, segment;
    float brightness, inverseRadiusSquared;
};

Streak splashStreak(int index, float seed, float after, float impactY) {
    float k = float(index) + 1.0;
    float h1 = hash(vec2(k * 7.31, seed * 3.7 + 1.0)), h2 = hash(vec2(k * 3.17 + 9.0, seed * 5.3));
    float h3 = hash(vec2(k * 5.93 + 2.0, seed * 2.1 + 7.0)), h4 = hash(vec2(k * 1.71, seed + 4.0));
    float life = mix(0.35, SPLASH_MAX_LIFE, h4);
    float age = after - SPLASH_LAUNCH_SPREAD * h2;
    if (age <= 0.0 || age > life) return Streak(vec2(0.0), vec2(0.0), 0.0, 0.0);
    float side = h1 < 0.5 ? -1.0 : 1.0;
    float rise = mix(0.2, 1.3, h2);
    float speed = mix(60.0, SPLASH_MAX_SPEED, h3 * h3);
    vec2 velocity = vec2(side * cos(rise), -sin(rise)) * speed;
    vec2 start = vec2(side * 1.5, 1.0);
    vec2 head = start + velocity * age + vec2(0.0, 0.5 * SPLASH_FALL * sq(age));
    if (head.y + impactY > domeAt(abs(head.x)) - 0.5) return Streak(vec2(0.0), vec2(0.0), 0.0, 0.0);
    float lag = max(age - SPLASH_STREAK_TIME, 0.0);
    vec2 tail = start + velocity * lag + vec2(0.0, 0.5 * SPLASH_FALL * sq(lag));
    float grain = mix(0.7, 1.4, hash(vec2(k, 2.0)));
    float brightness = grain * smoothstep(0.0, 0.02, age) * sq(1.0 - age / life);
    return Streak(tail, head - tail, brightness, 1.0 / sq(mix(0.55, 1.15, h1 * h4)));
}

/// How much of the trail's light is left `age` seconds after the drop passed: fading fast, and gone (an exponential's
/// faint tail would linger in sight on the black).
float trailLife(float age) { return exp(-age / TRAIL) * (1.0 - smoothstep(0.0, TRAIL_END, age)); }

/// How far one layer's light has reached this pixel, and how bright its front is as it passes: the layer spreads
/// over progress lo…hi, reaching the pixel at its turn `a` (0…1), each pixel lighting over a quarter of the stage.
vec2 front(float a, float progress, float lo, float hi) {
    float w = 0.25 * (hi - lo);
    float at = lo + 0.75 * (hi - lo) * a;
    return vec2(smoothstep(at, at + w, progress), exp(-sq((progress - at - 0.5 * w) / (0.45 * w))));
}

// (kindleFragment: kindleFragment.frag; the specks, speckVertex and speckFragment: speckVertex.vert, speckFragment.frag)
