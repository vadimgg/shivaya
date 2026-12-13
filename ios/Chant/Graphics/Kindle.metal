#include <metal_stdlib>
using namespace metal;
#include "KindleConstants.h"

// The session's sky, from the user's frames (images/animation, tools/awaken.py) as layers of light laid one over
// another, driven by KindleLight (KindleLight.swift, through KindleRenderer.swift). Each recitation begins in absolute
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

// Must match KindleUniforms in KindleRenderer.swift, field for field.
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

// The painting's places and the drop's tuning come from shared/chant-assets/aum.json (KindleConstants.h).
// HEART (KindleConstants.h): the middle of the stone (image px)
// BASE (KindleConstants.h): the bright point at its foot, the disk's centre
// TRAIL, TRAIL_END (KindleConstants.h): its trail fades in ~TRAIL s, gone TRAIL_END s after the drop

struct KOut { float4 pos [[position]]; };

vertex KOut kindleVertex(uint vid [[vertex_id]]) {
    float2 p = float2((vid << 1) & 2, vid & 2);
    KOut o;
    o.pos = float4(p * 2 - 1, 0, 1);
    return o;
}

static float hash(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

static float noise(float2 p) {
    float2 i = floor(p), f = fract(p);
    float2 s = f * f * (3 - 2 * f);
    return mix(mix(hash(i), hash(i + float2(1, 0)), s.x), mix(hash(i + float2(0, 1)), hash(i + float2(1, 1)), s.x), s.y);
}

static float hash3(float3 p) {
    p = fract(p * float3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}

static float noise3(float3 p) {
    const float3 i = floor(p), f = fract(p), s = f * f * (3 - 2 * f);
    return mix(mix(mix(hash3(i), hash3(i + float3(1, 0, 0)), s.x), mix(hash3(i + float3(0, 1, 0)), hash3(i + float3(1, 1, 0)), s.x), s.y),
               mix(mix(hash3(i + float3(0, 0, 1)), hash3(i + float3(1, 0, 1)), s.x), mix(hash3(i + float3(0, 1, 1)), hash3(i + 1), s.x), s.y),
               s.z);
}

static float sq(float x) { return x * x; }

static float3 softclip(float3 x) {
    const float k = 0.75;
    return select(x, k + (1 - k) * (1 - exp(-(x - k) / (1 - k))), x > k);
}

static float3 toSRGB(float3 c) {
    c = saturate(c);
    return select(1.055 * pow(c, 1 / 2.4) - 0.055, c * 12.92, c <= 0.0031308);
}

// ---- The mantra's words (MantraAtlas.swift): the word in Roman capitals over its Devanagari between fine lines.
// Each gathers out of specks of light as it is sung and dissolves back into them, drifting up, as the next comes.

// Must match TextUniforms in KindleRenderer.swift, field for field.
struct TextU {
    float4 word[3];             // per word: (formed 0…1, gone 0…1, its Devanagari line formed, that word's half width)
    float w, h;                 // drawable px
    float k;                    // drawable px per ref px (MantraAtlas: a 1206 px wide screen)
    float ox, oy;               // drawable px of the slots' top left
    float sw, sh;               // one slot, ref px
    float split;                // ref px from a slot's top: below it, the Devanagari line
    float base, cap;            // the word's baseline and capital height, ref px
    float rise;                 // ref px a word rises into place, and drifts up as it goes
    float clock, voice;
};

static float lift(float4 wd, float rise) {     // + is down: up into place, then on up as it goes
    return rise * sq(1 - wd.x) - 1.4 * rise * pow(wd.y, 1.5);
}

struct LetterReveal {
    float formed, arriving, leaving, spark;
};

static LetterReveal revealLetters(float2 c, float4 word, float width, float split) {
    const bool sub = c.y > split;
    const float formed = sub ? word.z : word.x;
    const float off = abs(c.x - width / 2);

    // Grains of light form and dissolve at different moments. The fine lines draw outward from the word.
    const float n = 0.12 + 0.88 * (0.75 * hash(floor(c / 2.0)) + 0.25 * noise(c / 40));
    float arriving = smoothstep(n - 0.12, n, formed);
    if (sub && off > word.w + 4) {
        const float reach = word.w + 4 + formed * (width / 2 - word.w);
        arriving = 1 - smoothstep(reach - 60, reach, off);
    }
    const float leaving = 1 - smoothstep(n - 0.12, n, word.y);
    const float spark = (formed < 0.999 ? exp(-sq((formed - n) / 0.04)) : 0)
                      + (word.y > 0.001 ? exp(-sq((word.y - n) / 0.04)) : 0);
    return {formed, arriving, leaving, spark};
}

static float3 mantra(float3 col, float2 sp, constant TextU &t, texture2d<float> atlas) {
    constexpr sampler s(filter::linear, address::clamp_to_zero);
    for (int i = 0; i < 3; i++) {
        const float4 wd = t.word[i];
        if (wd.x < 0.001 || wd.y > 0.999) continue;
        const float2 c = (sp - float2(t.ox, t.oy)) / t.k - float2(0, lift(wd, t.rise));   // ref px in the slot
        if (c.x < 0 || c.y < 0 || c.x > t.sw || c.y > t.sh) continue;
        const float3 a = atlas.sample(s, float2(c.x / t.sw, (c.y + i * t.sh) / (3 * t.sh))).rgb;
        const bool sub = c.y > t.split;
        const LetterReveal letter = revealLetters(c, wd, t.sw, t.split);

        // warm gold, lighter at the top of the capitals; the Devanagari line a deeper, brighter amber
        const float down = saturate((c.y - (t.base - t.cap)) / t.cap);
        const float3 ink = sub ? float3(1.0, 0.62, 0.26) : mix(float3(1.0, 0.86, 0.62), float3(0.92, 0.5, 0.2), down);
        const float shown = smoothstep(0.0, 1.0, letter.formed) * (1 - wd.y);
        const float glow = shown * (0.35 * a.g + 0.22 * a.b) * (0.8 + 0.6 * t.voice);

        col = mix(col, ink, a.r * letter.arriving * letter.leaving)
            + ink * a.r * letter.spark * 1.2 + float3(1.0, 0.45, 0.12) * glow;
    }
    return col;
}

// Shiva's letters and halo emerge together, with the wider glow lingering as the print fades.
[[ stitchable ]] half4 shivaLyric(float2 sp, float width, float2 slot, float3 layout, float2 level, float2 mask,
                                half4 light, half4 accent, texture2d<half> atlas) {
    constexpr sampler s(filter::linear, address::clamp_to_zero);
    const float2 c = sp * (slot.x / width);
    const float3 masks = float3(atlas.sample(s, c / slot).rgb);
    const float split = layout.x, base = layout.y, cap = layout.z;
    const float down = saturate((c.y - (base - cap)) / cap);
    const float3 ink = c.y > split ? float3(accent.rgb) : mix(float3(light.rgb), float3(accent.rgb), down);
    // A soft edge across the stage lets the upper strokes arrive first as the word moves through it.
    const float reveal = 1 - smoothstep(mask.x, mask.x + 36, c.y + mask.y);
    const float coverage = masks.r * level.x * reveal;
    const float glow = (0.24 * masks.g * level.x + 0.30 * masks.b * level.y) * reveal;
    const float3 rgb = saturate(ink * coverage + float3(accent.rgb) * glow);
    return half4(half3(rgb), half(max(coverage, max(rgb.r, max(rgb.g, rgb.b)))));
}

/// The drop's place down the beam (0…1) after `x` of its fall (0…1): it falls from rest, gathering speed like a
/// weight. And its inverse: when it passed `f` of the way down.
static float dropAt(float x, float pull) { return pow(x, pull); }
static float passedAt(float f, float pull) { return pow(f, 1.0 / pull); }
/// The stone's outline from above: the y of its surface `adx` image px either side of its axis (measured from the stone
/// mask): the crown, its steep sides, the skirt; nothing beyond it.
static float domeAt(float adx) {
    if (adx <= 40) return 680 + adx * adx / 80 + sq(max(adx - 22, 0.0)) * 0.027;
    if (adx <= 48) return mix(709.0, 760.0, (adx - 40) / 8);
    if (adx <= 82) return 760 + (adx - 48) * 0.75;
    return 1e4;
}
// SPLATTER (KindleConstants.h): particles of light splattered as the drop lands
// SPLASH_FALL (KindleConstants.h): how fast they fall back (image px/s²)
/// How much of the trail's light is left `age` seconds after the drop passed: fading fast, and gone (an exponential's
/// faint tail would linger in sight on the black).
static float trailLife(float age) { return exp(-age / TRAIL) * (1 - smoothstep(0.0, TRAIL_END, age)); }

/// How far one layer's light has reached this pixel, and how bright its front is as it passes: the layer spreads
/// over progress lo…hi, reaching the pixel at its turn `a` (0…1), each pixel lighting over a quarter of the stage.
static float2 front(float a, float progress, float lo, float hi) {
    const float w = 0.25 * (hi - lo);
    const float at = lo + 0.75 * (hi - lo) * a;
    return float2(smoothstep(at, at + w, progress), exp(-sq((progress - at - 0.5 * w) / (0.45 * w))));
}

fragment float4 kindleFragment(KOut in [[stage_in]], constant KindleU &u [[buffer(0)]],
                               constant TextU &text [[buffer(2)]],
                               texture2d<float> map [[texture(0)]], texture2d<float> marks [[texture(1)]],
                               texture2d<float> atlas [[texture(2)]],
                               array<texture2d<float>, 5> layer [[texture(3)]],
                               texture2d<float> rest [[texture(8)]]) {
    constexpr sampler s(filter::linear, address::clamp_to_zero);
    const float2 sp = in.pos.xy;
    const float t = u.clock, e = u.energy;
    float2 p = (sp - float2(u.ox, u.oy)) / u.s;                  // image px: the painting never zooms, the stone never moves
    // a soft fall into black toward the screen's corners (a little toward its edges): the painting has no edge, the
    // phone's own black frame takes it on; never on the words
    const float2 qv = (sp / float2(u.w, u.h) - 0.5) * 2.0;
    const float vignette = 1 - 0.9 * smoothstep(0.7, 1.45, length(qv * float2(1.0, 0.92)));
    // stillness, to spare power: in the darkness only the linga's golden rim, glowing softly on each "Aum", and the
    // words; nothing else is worked out at all
    const float3 rimStill = u.quiet > 0.001 ? rest.sample(s, p / float2(u.iw, u.ih)).rgb * u.quietRim * vignette : 0;
    if (u.quiet >= 0.999) {
        const float3 col = mantra(rimStill, sp, text, atlas) * (1 - 0.92 * u.dim);
        return float4(toSRGB(softclip(col)) + (hash(sp) - 0.5) / 255.0, 1);
    }
    const float BEAM_X = u.impactX, BEAM_TOP = u.impactY;
    const float rH = length(p - HEART);
    const float2 still = p;                                      // where each layer's glimmer is measured from

    // the clouds drift and swirl, slowly; never the stone, and the beam stays straight
    float2 drift = float2(noise(p / 190 + float2(t * 0.08, 7.1)), noise(p / 190 + float2(3.3, t * 0.07)))
                 + 0.5 * float2(noise(p / 80 + float2(-t * 0.13, 1.7)), noise(p / 80 + float2(5.2, -t * 0.11)))
                 - 0.75;
    drift.x *= 1 - exp(-sq((p.x - BEAM_X) / 40));
    p += 28 * smoothstep(70.0, 260.0, rH) * drift;
    // how near the stone this is, softly (its outline blurred ~10 px): the rim of its aura just outside the edge
    constexpr sampler soft(filter::linear, mip_filter::linear, address::clamp_to_zero);
    const float near = marks.sample(soft, still / float2(u.iw, u.ih), level(3.5)).r;
    const float rim = smoothstep(0.02, 0.3, near) * (1 - smoothstep(0.4, 0.65, near));
    // about the charged stone its light wavers, like warm air rising; never the stone's own outline
    const float quiver = (1 - smoothstep(0.04, 0.4, near)) * (1 - smoothstep(200.0, 380.0, rH)) * (0.5 + 0.5 * u.charge);
    if (quiver > 0)
        p += 3.0 * quiver * float2(noise(still / float2(18, 30) + float2(3.0, e * 0.55)) - 0.5,
                                   noise(still / float2(24, 36) + float2(7.0, e * 0.45)) - 0.5);
    // when the drop has struck, one soft pulse runs slowly out from the point of impact through the aura's light, a
    // little uneven, broadening and fading like a ring spreading on water: the light bent a little and lifted where it
    // passes; never the stone's own outline
    const float struck = u.fall >= u.fallTime ? u.fall - u.fallTime : -1.0;     // seconds since the drop struck
    float ringing = 0;
    if (struck >= 0 && struck < 3.5) {
        const float2 fromEntry = still - float2(BEAM_X, BEAM_TOP + 6);
        const float d = length(fromEntry);
        const float2 outward = fromEntry / max(d, 0.001);
        const float uneven = 10 * (noise(outward * 2.5 + float2(1.3, 4.0)) - 0.5);   // never quite a circle
        const float a = struck - 0.03;
        const float x = (d + uneven - 95 * a - 6) / (12 + 16 * a);                  // across the ring
        const float fade = smoothstep(0.0, 0.12, a) * exp(-a / 1.1) / (1 + d / 220) * (1 - smoothstep(2.5, 3.5, struck));
        ringing = fade * exp(-x * x);
        p -= 5.0 * fade * x * exp(-x * x) * outward * (1 - smoothstep(0.04, 0.4, near));
    }
    const float2 uv = p / float2(u.iw, u.ih);

    const float3 m = map.sample(s, uv).rgb;                      // each layer's turn: down, disk, universe
    const float3 mk = marks.sample(s, uv).rgb;
    const float stone = mk.r, starID = mk.g, starAmount = mk.b;
    const float turn4 = m.b;                                     // the universe's turn: out from the foot along the filaments
    const float P = u.progress, build = u.entering;
    const float dx = p.x - BEAM_X;
    const float open = smoothstep(0.6, 1.1, P);

    // the drop of light: out of the darkness it falls down the beam, gathering speed, a drop of water filled with light,
    // and lands on the stone exactly as "Aum" sounds. Behind it a fine thread of its light, straight where it has just
    // passed, wavers and curls as it fades, spreading like a wisp of light in water; the oldest light fades first, so
    // it fades from the top down, into the stone. Frame 1's painted beam lights about the drop as it passes and fades
    // with the trail. Where it lands it splashes, softly: its light runs out over the crown, a few tiny droplets are
    // thrown up and fall back, and a glint of light settles where it entered.
    float beamW = 0, strike = 0;
    float3 streamLight = 0;
    if (u.fall >= 0) {
        const float top = u.dropTop, hang = u.hang, pull = u.pull, falling = u.fallTime - hang;   // its fall
        const float x = saturate((u.fall - hang) / falling);
        const float formed = smoothstep(0.0, max(hang, 0.06), u.fall);   // gathering out of the darkness
        const float yDrop = mix(top, BEAM_TOP, dropAt(x, pull));
        const float after = max(u.fall - u.fallTime, 0.0);              // seconds since it struck
        strike = u.fall >= u.fallTime ? smoothstep(0.0, 0.03, after) * exp(-after / 0.3) : 0;
        if (p.y < BEAM_TOP + 40) {
            const float f = saturate((p.y - top) / (BEAM_TOP - top));
            const float age = max(u.fall - (hang + passedAt(f, pull) * falling), 0.0);   // since the drop passed here
            const float dy = p.y - yDrop;                                     // + below it, ahead
            const float along = smoothstep(top - 6, top + 40, p.y);
            const float fadeIn = formed;
            // the thread wavers and curls as it ages, and spreads, its light thinning as it spreads
            const float loose = smoothstep(0.0, 0.45, age) * (2.0 + 10.0 * age);
            const float sway = loose * (1.4 * (noise(float2(p.y / 55 + 2.0, t * 0.45)) - 0.5)
                                      + 0.8 * (noise(float2(p.y / 21 + 7.0, t * 0.8)) - 0.5));
            const float tx = dx - sway;
            const float spreadW = 1 + 2.5 * age;
            const float trail = (0.55 * trailLife(age) + 0.15 * exp(-age / 0.12)) * (1 - smoothstep(-3.0, 3.0, dy))
                              * along * (1 - smoothstep(BEAM_TOP, BEAM_TOP + 30, p.y)) / spreadW;
            const float strands = smoothstep(0.2, 0.85, 0.6 * noise(float2(tx / (1.2 * spreadW), p.y / 90 - t * 3.4))
                                                      + 0.4 * noise(float2(tx / (1.6 * spreadW) + 5.0, p.y / 50 - t * 4.4)));
            const float swell = noise(float2(0.5, p.y / 170 - t * 1.15));
            const float core = exp(-sq(tx / (0.9 * spreadW))) * (0.65 + 0.35 * strands)
                             + 0.25 * exp(-sq(tx / (2.0 * spreadW))) * strands;
            const float grain = noise(float2(tx / 3 + 9.0, p.y / 24 - t * 2.6));
            const float glow = (0.1 * exp(-sq(tx / (4 * spreadW))) + 0.015 * exp(-sq(tx / 11))) * (0.7 + 0.6 * grain);
            // the drop itself: it gathers, swelling out of a point of light and sagging a little as it hangs, lets go
            // and falls ever faster, a bright skin of light about a softer heart, its motion over a frame streaked out
            // behind it the faster it falls; gone into the stone as it lands
            const float head = fadeIn * (1 - smoothstep(0.0, 0.06, after));
            const float speed = pull * pow(x, pull - 1) * (BEAM_TOP - top) / falling;   // image px a second
            const float behind = 3 + speed / 60;
            const float r = 1.9 * (0.35 + 0.65 * formed);                      // the drop's radius, image px
            const float sag = hang > 0 ? 1 + 0.45 * smoothstep(0.5 * hang, hang, u.fall) * (1 - smoothstep(0.0, 0.25, x)) : 1;
            const float ahead = max(dy, 0.0) / sag, back = min(dy, 0.0);
            const float body = exp(-sq(dx / r) - sq(ahead / r)) * exp(back / behind);
            const float skin = exp(-sq((length(float2(dx, ahead + 0.25 * back)) - 0.75 * r) / (0.45 * r)));
            const float dropGlow = exp(-sq(dx / 4.0) - sq(dy > 0 ? dy / 4.5 : dy / (1.4 * behind)));
            streamLight = (float3(1.0, 0.6, 0.3) * 0.95 * core + float3(1.0, 0.45, 0.19) * glow) * trail
                              * (0.8 + 0.3 * swell) * fadeIn
                        + (float3(1.0, 0.66, 0.36) * (1.1 * body + 0.9 * skin) + float3(1.0, 0.5, 0.22) * 0.35 * dropGlow)
                              * head;
            // where it lands its light runs out over the crown for a moment
            if (after > 0 && after < 0.4) {
                const float crown = BEAM_TOP + 3 + dx * dx / 80;                // the crown's curve
                const float sheet = exp(-sq(dx / (2.0 + 70 * after)) - sq((p.y - crown) / (1.6 + 4 * after)))
                                  * smoothstep(0.0, 0.012, after) * exp(-after / 0.07);
                streamLight += float3(1.0, 0.62, 0.32) * 0.9 * sheet;
            }
            const float onPath = (dy <= 0 || after > 0) ? trailLife(age)              // and cast a little ahead
                                         : exp(-dy / 50) * (1 - smoothstep(60.0, 160.0, dy)) * head;
            beamW = 0.6 * onPath * fadeIn * along * (1 - smoothstep(BEAM_TOP - 10, BEAM_TOP + 30, p.y));
        }
        // and it splatters: particles of its light fly off the crown in every direction, as water does off the stone,
        // up and out in arcs, falling back, each streaked a little by its own motion; gone where it falls back on the
        // stone, or fading in the air beside it. Differently each recitation
        if (after > 0 && after < 1.0 && abs(dx) < 240 && p.y > BEAM_TOP - 90 && p.y < BEAM_TOP + 300) {
            float spray = 0;
            for (int i = 0; i < SPLATTER; i++) {
                const float k = float(i) + 1.0;
                const float h1 = hash(float2(k * 7.31, u.seed * 3.7 + 1.0)), h2 = hash(float2(k * 3.17 + 9.0, u.seed * 5.3));
                const float h3 = hash(float2(k * 5.93 + 2.0, u.seed * 2.1 + 7.0)), h4 = hash(float2(k * 1.71, u.seed + 4.0));
                const float side = h1 < 0.5 ? -1.0 : 1.0;
                const float rise = mix(0.2, 1.3, h2);                         // elevation, radians
                const float speed = mix(60.0, 220.0, h3 * h3);                // image px a second
                const float life = mix(0.35, 0.85, h4);
                const float a = after - 0.03 * h2;                            // not all in the same instant
                if (a <= 0 || a > life) continue;
                const float2 v0 = float2(side * cos(rise), -sin(rise)) * speed;
                const float2 from = float2(BEAM_X + side * 1.5, BEAM_TOP + 1);
                const float2 at = from + v0 * a + float2(0, 0.5 * SPLASH_FALL * a * a);
                const float2 was = from + v0 * max(a - 0.022, 0.0) + float2(0, 0.5 * SPLASH_FALL * sq(max(a - 0.022, 0.0)));
                if (at.y > domeAt(abs(at.x - BEAM_X)) - 0.5) continue;        // fallen back on the stone
                const float2 seg = at - was, rel = p - was;
                const float along = saturate(dot(rel, seg) / max(dot(seg, seg), 0.001));
                const float dist2 = length_squared(rel - seg * along);
                const float r = mix(0.55, 1.15, h1 * h4);
                const float grain = mix(0.7, 1.4, hash(float2(k, 2.0)));
                spray += exp(-dist2 / sq(r)) * (0.4 + 0.6 * along) * grain * smoothstep(0.0, 0.02, a) * sq(1 - a / life);
            }
            streamLight += float3(1.0, 0.64, 0.34) * 1.3 * spray;
        }
    }
    const float beamPart = 1 - smoothstep(0.55, 0.66, m.r);
    const float onBeam = beamPart * (1 - smoothstep(BEAM_TOP - 10, BEAM_TOP + 30, p.y));   // beside the dome, aura
    // the aura, fed by the drop's light: dim as it strikes, growing more intense as it takes in the trail, from where
    // it struck outward and around; then charged on through "Namah" and "Shivaya"
    const float toEntry = length(p - float2(BEAM_X, BEAM_TOP + 8));
    const float spread = saturate(0.3 + 1.25 * u.fed - 0.6 * saturate(toEntry / 300));
    const float halo = u.presence * build * (0.04 + 0.8 * u.charge) * spread * (1 - 0.4 * open);
    // from where the drop entered the stone wakes: its light runs down over it like water poured over it, from the
    // crown to its foot, catching on the rim as it runs; until it lands the stone is only faintly there
    float poured = u.fall >= 0 ? 0.0 : 1.0;
    float running = 0;
    if (struck >= 0) {
        const float front = 240 * (1 - exp(-struck / 0.55));              // how far from where it entered
        poured = max(smoothstep(front + 60, front - 30, toEntry), smoothstep(1.2, 2.5, struck));   // all of it, soon
        running = rim * exp(-sq((toEntry - front) / 18)) * exp(-struck / 0.9);
    }
    const float woken = mix(0.3, 1.0, poured);
    // the aura's light lifted a little where each ripple of its reverberation passes
    const float lift = 1 + 0.5 * ringing * (1 - stone);
    const float w0 = (u.presence * woken * (1 + 0.5 * u.charge * (1 - stone)) + 0.7 * u.presence * running) * lift
                   + 0.4 * u.presence * ringing * (1 - stone);
    const float w1 = (beamW * beamPart + halo * (1 - onBeam) * woken) * lift + 0.5 * strike * exp(-sq(toEntry / 26))
                   + 0.3 * u.presence * ringing * (1 - onBeam);

    // the overflow, layer on layer, each spreading with a soft front as it builds
    const float2 f4 = front(turn4, P, 0.55, 1.20);               // out into the universe, on "Shivaya"
    // the disk igniting about its foot and the glow gathering, through "Namah"; their faint far reaches (specks out in
    // the sky) come with the universe instead, never all at once
    const float farOut = smoothstep(0.45, 0.85, m.g);
    const float2 f2 = mix(front(m.g, u.glowing, 0.0, 0.95), f4, farOut);   // dark until "Namah"
    const float2 f3 = mix(front(m.g, u.glowing, 0.15, 1.0), f4, farOut);
    // Each layer below is drawn only where its weight is over 0.001, and the modulations of its weight (all its
    // noise) can raise it at most 1.6× (w2, w3) or 7.7× (w4): while weight × presence is under 1e-4 it can't be
    // drawn, so none of that is worked out. Nothing that would be drawn is skipped.
    float w2 = f2.x + 0.5 * f2.y * build;
    if (w2 * u.presence > 1e-4) {
        const float2 q = (p - BASE) / float2(240, 55);           // the disk: light circling it, inner rings faster,
        const float r = length(q);                               // faster still as the energy accelerates
        const float ang = atan2(q.y, q.x) - e * 0.1 / (0.3 + r);
        const float n = noise(float2(cos(ang), sin(ang)) * 3 + r * 4);
        const float onDisk = exp(-sq((r - 0.75) / 0.5)) * (1 - stone);
        w2 *= 1 + 0.3 * onDisk * (2 * n - 1);
        w2 *= (0.85 + 0.3 * noise(still / 110 + float2(t * 0.1, 0))) * u.presence;
    } else {
        w2 = 0;
    }
    float w3 = f3.x * (0.7 + 0.35 * u.voice) + 0.3 * f3.y * build;
    if (w3 * u.presence > 1e-4) {
        w3 *= 0.3 + 1.0 * u.charge;                              // brightest on "Namah"
        w3 *= (0.82 + 0.36 * noise(still / 140 + float2(-t * 0.06, t * 0.04))) * u.presence;
    } else {
        w3 = 0;
    }
    // its front a wave of light as it flies out, stars kindling as the wave reaches them, settling to their twinkle
    float w4 = f4.x + 0.5 * f4.y * build;
    const float2 dir = normalize(p - HEART + float2(0, 0.001));  // outward from the stone's heart
    if (w4 * u.presence > 1e-4) {
        w4 *= 1 + 1.5 * starAmount * f4.y * build;
        // alive: light travelling out along its filaments, unevenly, never in step; swelling with the held voice
        w4 *= 1 + 0.25 * (2 * noise3(float3(dir * 2.5, turn4 * 7 - e * 0.35)) - 1) * smoothstep(0.05, 0.3, turn4);
        w4 *= (0.82 + 0.36 * noise(still / 90 + float2(t * 0.06, -t * 0.045))) * u.presence;
        w4 *= 1 + 0.3 * u.voice * u.cosmos;
        // from "Shivaya" the cosmos comes to the fore: brighter out among the clouds, its light softer where it hugs
        // the stone (the aura's place), so the light about the stone peaks on "Namah" and the universe on "Shivaya"
        const float close = 1 - smoothstep(110.0, 260.0, rH);
        w4 *= 1 + u.cosmos * (0.6 * (1 - close) - 1.0 * close);
    } else {
        w4 = 0;
    }

    // the stone's aura: its own glow (frame 0), the energy taken in (frame 1), the glow gathering (frame 4)
    float3 aura = layer[0].sample(s, uv).rgb * w0;
    if (w1 > 0.001) aura += layer[1].sample(s, uv).rgb * w1;
    if (w3 > 0.001) aura += layer[3].sample(s, uv).rgb * w3;
    if (u.resting > 0.001) aura += rest.sample(s, uv).rgb * u.resting;   // the quiet screens' golden rim

    // the painted aura alive. Its soft glow (the painting blurred) and its fine light (the painted rays, fibres and
    // grain: the rest) move apart, each the painting's own light, nothing laid on it. Its fine light streams slowly
    // outward from the stone along its own rays, swirling a little, strands of it brightening and fading as they go
    // and glinting, never in step; broad swells of light travel out through its soft glow, which shifts slowly from
    // side to side, its reach waxing and waning by sector; light travels slowly round the rim. All of it quicker as the
    // energy quickens
    const float zone = (1 - stone) * (1 - smoothstep(280.0, 440.0, rH)) * step(0.001, u.presence + u.resting);
    if (zone > 0.001) {
        // streaming: two copies of the painted light carried outward, staggered by half a cycle and cross-faded so it
        // streams on and never jumps, each place on its own phase so it never beats; still at the rim, so the stone's
        // outline never moves
        const float2 size = float2(u.iw, u.ih);
        const float2 across = float2(-dir.y, dir.x);
        const float2 flow = dir + 0.25 * (2 * noise3(float3(dir * 1.8, t * 0.04 + 21.0)) - 1) * across;
        // image px carried in a cycle: nothing at the rim, growing slowly away from it (the stone's mask blurred
        // ~30 px), so no copy of the rim's bright line is ever carried out from it
        const float far = marks.sample(soft, still / float2(u.iw, u.ih), level(5.0)).r;
        const float carry = 22 * (1 - smoothstep(0.0, 0.4, far));
        const float cycle = e / 3.5 + noise(still / 200 + float2(4.1, 8.3));
        const float ph1 = fract(cycle), ph2 = fract(cycle + 0.5);
        const float k1 = 1 - abs(2 * ph1 - 1), k2 = 1 - k1;
        const float2 uv1 = (p - flow * carry * (ph1 - 0.5)) / size, uv2 = (p - flow * carry * (ph2 - 0.5)) / size;
        float3 streamed = (layer[0].sample(s, uv1).rgb * k1 + layer[0].sample(s, uv2).rgb * k2) * w0;
        if (w1 > 0.001) streamed += (layer[1].sample(s, uv1).rgb * k1 + layer[1].sample(s, uv2).rgb * k2) * w1;
        if (w3 > 0.001) streamed += (layer[3].sample(s, uv1).rgb * k1 + layer[3].sample(s, uv2).rgb * k2) * w3;
        if (u.resting > 0.001) streamed += (rest.sample(s, uv1).rgb * k1 + rest.sample(s, uv2).rgb * k2) * u.resting;

        float3 glow = layer[0].sample(soft, uv, level(2.0)).rgb * w0;
        if (w1 > 0.001) glow += layer[1].sample(soft, uv, level(2.0)).rgb * w1;
        if (w3 > 0.001) glow += layer[3].sample(soft, uv, level(2.0)).rgb * w3;
        if (u.resting > 0.001) glow += rest.sample(soft, uv, level(2.0)).rgb * u.resting;
        const float3 fine = streamed - glow;
        const float run = noise3(float3(dir * 9, rH / 55 - e * 0.32));
        const float glint = noise3(float3(dir * 21 + 3.1, rH / 22 - e * 0.75));
        const float lively = 0.6 + 0.4 * u.charge;
        const float fineGain = max(0.0, 1 + lively * (0.75 * (2 * run - 1) + 0.35 * (2 * glint - 1)));
        const float shift = noise3(float3(dir * 1.4, t * 0.06 + 11.0));
        const float reach = noise3(float3(dir * 2.6, e * 0.08 + 5.0));
        const float swell = noise3(float3(dir * 2.2 + 9.0, rH / 120 - e * 0.2));
        const float glowGain = max(0.2, 1 + 0.16 * (2 * shift - 1) + 0.24 * (2 * reach - 1) * smoothstep(40.0, 260.0, rH)
                                          + 0.3 * (2 * swell - 1) * smoothstep(20.0, 180.0, rH));
        const float rimGain = 1 + 0.5 * rim * (2 * noise3(float3(dir * 4.5, t * 0.12 + e * 0.05 + 2.0)) - 1);
        aura = mix(aura, max(glow * glowGain + fine * fineGain, 0.0) * rimGain, zone);
    }
    float3 c = aura;
    if (w2 > 0.001) c += layer[2].sample(s, uv).rgb * w2;
    if (w4 > 0.001) {
        // its light streams slowly outward along the filaments: two copies carried out, staggered by half a cycle and
        // cross-faded so it streams on and never jumps, each place on its own phase so it never beats
        const float carry = 14 * smoothstep(120.0, 260.0, rH);
        const float cycle = e / 4.5 + noise(still / 240 + float2(2.7, 6.1));
        const float ph1 = fract(cycle), ph2 = fract(cycle + 0.5), k1 = 1 - abs(2 * ph1 - 1);
        const float2 size = float2(u.iw, u.ih);
        const float3 s1 = layer[4].sample(s, (p - dir * carry * (ph1 - 0.5)) / size).rgb;
        const float3 s2 = layer[4].sample(s, (p - dir * carry * (ph2 - 0.5)) / size).rgb;
        c += (s1 * k1 + s2 * (1 - k1)) * w4;
    }

    // the aura swells a little with the voice
    const float around = smoothstep(20.0, 70.0, rH) * exp(-sq(rH / 320)) * (1 - stone);
    float gain = u.gain * (1 + around * u.presence * 0.2 * u.voice);
    // and a play of light over the whole painting: broad soft patches of light drifting across it, very slowly
    gain *= 0.88 + 0.24 * (0.6 * noise(still / 300 + float2(t * 0.025, -t * 0.018))
                         + 0.4 * noise(still / 120 + float2(-t * 0.04, t * 0.03)));
    const float overflow = f4.x;

    // the stars of the open universe twinkle
    gain *= mix(1.0, 0.6 + 0.4 * sin(u.clock * (0.7 + 1.1 * starID) + starID * 90), starAmount * overflow);

    const float edge = smoothstep(0.0, 0.03, uv.y) * smoothstep(1.0, 0.97, uv.y)
                     * smoothstep(0.0, 0.03, uv.x) * smoothstep(1.0, 0.97, uv.x);
    const float3 painted = (c * gain * edge + streamLight * u.gain) * vignette;
    const float3 col = mantra(mix(painted, rimStill, u.quiet), sp, text, atlas) * (1 - 0.92 * u.dim);
    const float3 o = toSRGB(softclip(col)) + (hash(sp) - 0.5) / 255.0;
    return float4(o, 1);
}

// ---- The specks: drawn after the painting and the words, added on. Each flies in from below and around to its
// place in a letter as the word forms, and drifts up and away as it dissolves.
struct SOut {
    float4 pos [[position]];
    float size [[point_size]];
    float3 color;
};

vertex SOut speckVertex(uint vid [[vertex_id]], constant float4 *specks [[buffer(0)]], constant TextU &t [[buffer(1)]]) {
    const float4 sk = specks[vid];
    const float4 wd = t.word[int(sk.w)];
    const float formed = sk.y > t.split ? wd.z : wd.x;
    const float h1 = fract(sk.z * 13.7), h2 = fract(sk.z * 71.3), h3 = fract(sk.z * 191.9), h4 = fract(sk.z * 457.1);
    const float fly = saturate((formed - 0.55 * h1) / 0.45);          // its own flight in
    const float leave = saturate((wd.y - 0.55 * h2) / 0.45);          // and out
    const float2 from = float2((h3 - 0.5) * 80, 24 + 70 * h4);
    const float2 away = float2((h4 - 0.5) * 70, -(30 + 100 * h3));
    const float2 off = from * pow(1 - fly, 2.5) + away * leave * leave;
    const float2 sp = float2(t.ox, t.oy) + (sk.xy + off + float2(0, lift(wd, t.rise))) * t.k;
    float a = smoothstep(0.0, 0.15, fly) * (1 - smoothstep(0.55, 1.0, fly))
            + smoothstep(0.0, 0.1, leave) * (1 - leave);
    a *= 0.7 + 0.3 * sin(t.clock * (3 + 4 * h1) + sk.z * 50);
    SOut o;
    o.pos = a > 0.004 ? float4(sp.x / t.w * 2 - 1, 1 - sp.y / t.h * 2, 0, 1) : float4(2, 2, 0, 1);
    o.size = (1.6 + 2.6 * h2) * t.k;
    o.color = float3(1.0, 0.84, 0.58) * a * 0.9;
    return o;
}

fragment float4 speckFragment(SOut in [[stage_in]], float2 pc [[point_coord]]) {
    const float r = saturate(1 - length(pc - 0.5) * 2);
    return float4(in.color * r * r, 0);
}
