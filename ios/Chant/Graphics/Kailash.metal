#include <metal_stdlib>
using namespace metal;
#include "KailashConstants.h"

// "Shiva Shiva"'s third picture, from the user's layers (images/shiva_shiva_v03, prepared by tools/kailash.py): Kailash
// and its ranges in front, standing where Aum Namah Shivaya's linga stands (its summit on the linga's crown, so one
// chant gives way to the other in place); behind it the starry sky with the Milky Way, and Shiva seated in it, Kailash
// at his heart; a band of mist drifting slowly over the ranges. Kept as painted: only the stars blink, each at its own
// moment and pace, the mist drifts, and the wind blows the snow on Kailash along the mountain's curves.
//
// Shiva comes with his name: as "Shiva" is sung he appears in the sky (`breath`: the chant's inhale), and in the silence
// he fades back among the stars, a little more of him staying each time as the chant goes on (`aware`). On the start
// screen he is not there (`shiva` 0): the night sky alone. He comes through the user's own frames of him appearing (shiva_frames:
// faint, clearer, full), a deep blue form before the stars, shaped by faint lines of light, his tilak glowing.

// Must match KailashUniforms in KailashRenderer.swift, field for field.
struct KailashU {
    float w, h;                 // drawable px
    float ox, oy, s;            // drawable px = (ox, oy) + canvas px * s
    float clock;                // seconds
    float aware;
    float shiva;                // how much of him may show: 0 on the start screen (the night sky alone), 1 in a session
    float crownX, crownY, crownRadius, crownFeather, skyVisibility, starVisibility;
    float stormTime, stormAtlasTime, stormPhraseIndex, stormAmount;
    float gustAge;              // start screen: seconds since its latest gust rose (ShivaGusts), −1 none
    float gustReach;            // …and how far its wave of light has gone from the summit, in screen heights
    // the baked storm clip (kailash.json's storm): its frames (0 with no atlas), rate and grid, the second its sung
    // phrase begins, its length, and whether its colour planes are there (1) or only the blue (0)
    float stormFrames, stormFPS, stormColumns, stormRows, stormLeadIn, stormLength, stormChroma;
};

// The canvas, the summit and the tuning below come from shared/chant-assets/kailash.json (KailashConstants.h), which
// the Blender bake, the export and the app read too.
// CANVAS (KailashConstants.h): the canvas the layers are drawn on (tools/kailash.py)
// the mist band (kailash-mist.png, seamless sideways): its size and top on the canvas, how it is laid over the ranges,
// and how many times an hour it drifts its width (~3.4 px a second); the period divides the clock's hour
// MIST_SIZE (KailashConstants.h)
// MIST_TOP (KailashConstants.h)
// MIST_GAIN (KailashConstants.h)
// MIST_WRAPS (KailashConstants.h)
// Shiva in the sky: how much of him shows at rest, at first (`aware` 0) and once the chant has gone on (`aware` 1)
// SHIVA_REST, SHIVA_KEPT (KailashConstants.h)
// Kailash's summit: its glow kept close about its tip, fainter further out (the haze it spread was too much)
// SUMMIT (KailashConstants.h)
// SUMMIT_GLOW_FAR (KailashConstants.h)
// The snow blown off Kailash's summit, matched to the user's concept (target_concept.png, measured there: its ridge is
// ours within a few px) (user: "try to match the concept anywhat you think may work"). Two parts, a V opening right:
//  - the main stream, leaving the tip and the ridge just below it and blown right almost level, sinking a little as it
//    goes (canvas px below the tip: ~6 at 20 px out, ~8 at 60, ~11 at 120, ~15 at 160); broad and bright at the
//    summit, a silky stream of fine filaments further out, breaking into powder and gone by ~190 px;
//  - fainter wisps above it, leaving the tip rising (~25 px up at 50 px out) and curling right, fading by ~110 px,
//    a faint veil of snow between the two.
// Not lines but snow: its thickness comes from noise carried along the wind (patches thicker and thinner travelling
// outward, filaments braiding a little), on one long low wave; brighter as gusts come. The snow's grain moves with it,
// never twinkling. (One thin thread of strands is a5592fc; streaks off every snowy edge 1601324.)
// SNOW_LIGHT (KailashConstants.h): blown snow: white, a little of the night's blue
// STREAM_LOOP (KailashConstants.h): px after which the carried patterns repeat (divides V × 3600)
// STREAM_LEN (KailashConstants.h): px over which the main stream fades
// STREAM_AMP, STREAM_WAVE, STREAM_PERIOD (KailashConstants.h): its wave: px high (at most), px long, seconds
// STREAM_GAIN, WISP_GAIN, VEIL_GAIN (KailashConstants.h)
// STREAM_GRAIN (KailashConstants.h): how much the snow's fine grain shows in the stream's tail
// The plumes of snow blown off the peaks (user: "we can add the snow effect to other mount peaks … how big the effect
// is, which direction it blows vector and magnitude, density"; then, of the shoulders: "pay attention to direction,
// density, diffusion, size, magnitude … you made them so big for such small hills"). Each:
//   from        where it leaves the mountain (canvas px)
//   angle       its way (radians above rightward)
//   size        its stream's size (1: the summit's, fading by ~190 px)
//   gain        how bright (its magnitude)
//   diffusion   0: strands and streaks, as the summit's; 1: a soft haze of powder
//   wisps       how much of the curling wisps (and the veil of spray) rise above it
//   spray       how much of the fine fibres of spray fan out where it leaves, and their reach (px)
//   burst       a soft glow where it leaves (the shoulders have one in the concept; the summit not: "pin glow")
//   speed       px a second the wind carries it (× 3600 a multiple of STREAM_LOOP); seed: its own patterns
// PLUMES (KailashConstants.h), in order: Kailash's summit; its left shoulder: a faint fan up-right; its right shoulder: powder along the ridge
// STREAM_HAZE (KailashConstants.h): the haze about the main stream (user: "some more of that halo/haze")
// Snow blowing about Kailash's top, not away (kailash-halo.png: a rim hugging its outline, a faint wide glow beyond),
// measured on the concept: ~+50/255 at the outline, +30 at 15 px, +10 at 40 px, more at the top and windward
// Scattered snow blowing about Kailash, slowly and gently (user: "there should be a more broad and faint snow effect
// like the peak but way more scattered, it feels like a glow behind the mountain but it is just scattered snow in the
// wind"; then: "it is way more diffused, almost like a big cloud, there is no visible individual streams, it mostly
// feels like a glowy cloud with bloom on it, with slight movement"): a broad soft cloud hugging its outline (halo r),
// brightest at the edge, thicker and thinner in big soft shapes that shift slowly; no streaks (streaks along the
// outline read as a stream, wisps standing off it as lines)
// SCATTER_GAIN (KailashConstants.h)
// its colour: the snow's white at the edge, turning the night's blue as it thins out, merging with the sky (user: "the
// upper edge of that gradient … more bluish then white, like it merged with the atmosphere"); measured on the
// concept (its glow over the sky, by distance from the slope: 0.82 0.88 1 at the edge, 0.6 0.75 1 at 15 px, 0.43 0.71
// 1 from 50 px), followed by how thick the cloud is
// SCATTER_FAR, SCATTER_NEAR (KailashConstants.h)
// A blue aura over Kailash's top (user: "i am not seeing the blue aura feel on top"), measured straight above the summit
// on the concept: smooth (its unevenness 2–5 against ours 9–12), ~+9 in blue at ~70 px up, +3 at 140, gone by ~175
// AURA_GAIN, AURA_REACH (KailashConstants.h)
// specks of snow rising from the cloud: their cell (px), how fast they rise and drift right (px a second; both × 3600 /
// the cell whole), how many there are where it is thick, how bright
// SPECK_CELL, SPECK_RISE, SPECK_DRIFT, SPECK_DENSITY, SPECK_GAIN (KailashConstants.h): how much; px a second it drifts (divides the loop's hour)
// LINES_GAIN (KailashConstants.h): thin white lines of light along the ridges (halo g)
// As the concept has it about the summit (the glow of its snow is the bloom over the whole picture, at the end; not a
// point of light at the tip: user "you created something like a pin glow on top from where the effect starts"): the
// upper edges of both slopes a little white, and fine fibres of spray curling up-right off the tip (rightward to straight up), drifting slowly
// outward, never blowing away; not a wide haze (it greys the night)
// HALO_EDGE, SPRAY_GAIN, SPRAY_REACH (KailashConstants.h)
// The start screen's gusts (user: "nice idle animation in shiva shiva menu, like in the other screen the begin button
// animates sometimes"), as Aum's has its drops: the wind gusts at the summit, its snow streaming brighter (GUST_PLUME,
// over `swell`); then a soft band of moonlight leaves the summit, coming up as it goes, and runs down over what is
// painted bright (the snow, the ridge lines, the snowy edges) and on down the screen to the controls (SetupView). No
// light of its own on the sky or the rock, and none gathered at the tip (a swelling aura there read as a hazy flare
// once the bloom took it): only the painting's snow catches it.
// GUST_PLUME (KailashConstants.h)
// GUST_WIDTH (KailashConstants.h): the band's half-width, in screen heights: a sheen, not a line
// GUST_GAIN (KailashConstants.h)

struct KOut { float4 pos [[position]]; };

vertex KOut kailashVertex(uint vid [[vertex_id]]) {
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

/// A smooth noise repeating every `period` cells along x (a pattern carried along comes round as the clock's hour does).
static float loopNoise(float2 p, float period) {
    const float2 i = floor(p), f = fract(p), k = f * f * (3 - 2 * f);
    const float x0 = i.x - period * floor(i.x / period), x1 = x0 + 1 >= period ? 0 : x0 + 1;
    return mix(mix(hash(float2(x0, i.y)), hash(float2(x1, i.y)), k.x),
               mix(hash(float2(x0, i.y + 1)), hash(float2(x1, i.y + 1)), k.x), k.y);
}

/// How strong the wind blows at `x` now, 0.1 … 1: gusts come and go, travelling with it.
static float gust(float x, float t) {
    return 0.55 + 0.3 * sin(2 * M_PI_F * (t / 90 - x / 700)) + 0.15 * sin(2 * M_PI_F * (t / 48 - x / 400) + 1.7);
}

/// One plume of snow blown off a peak (`p`, see Plume), as Kailash's summit has it: a main stream leaving almost level
/// along its way, a soft band of wandering strands carried by the wind, fading by ~190 px; three broken wisps rising
/// above it and curling; a veil of spray between; fine fibres of spray curling up off where it leaves, drifting slowly
/// out. Its shape is measured in the summit's px × p.size; the snow's grain keeps its own size. How much snow light
/// is at `c`.
static float plume(float2 c, Plume p, float clock) {
    const float2 v = c - p.from;
    const float X = dot(v, float2(cos(p.angle), -sin(p.angle)));      // px along its way
    const float Y = dot(v, float2(sin(p.angle), cos(p.angle)));       // px across it (below its way: positive)
    const float dx = X / p.size, dy = Y / p.size;                       // in the summit's measure
    float light = 0;
    if (dx > -6 && dx < 300 && dy > -120 && dy < 50) {
            const float x = max(dx, 0.0);
            const float shift = fmod(p.speed * clock, STREAM_LOOP);        // how far the wind has carried the snow
            const float a = max(X, 0.0) - shift + 97 * p.seed;             // a place in the carried snow (px)
            const float g = gust(p.from.x + 0.5 * x, clock);
            const float wave = STREAM_AMP * smoothstep(0.0, 70.0, x) * sin(2 * M_PI_F * (x / STREAM_WAVE - clock / STREAM_PERIOD));
            // the main stream's middle (px below the tip) and how far above it the highest wisp is
            const float base = 7 * (1 - exp(-x / 12)) + 0.035 * x + 5 * smoothstep(100.0, 220.0, x) + wave;
            const float over = 60 * (1 - exp(-x / 40));
            // a place in the snow's fine grain (it moves with the wind, never twinkling): its dust
            const float grain = loopNoise(float2(a / 0.75, dy / 0.75), STREAM_LOOP / 0.75);
            const float powder = mix(1.0, 0.3 + 1.4 * grain, STREAM_GRAIN * smoothstep(30.0, 140.0, x));

            // the main stream: a soft band, narrow at the tip and widening as it goes, its snow in soft streaks that
            // wander, two or three brighter strands wandering in it, coming and going; thicker and thinner by turns
            const float d = dy - base;                                     // px below its middle
            const float sig = 4.0 + 0.02 * x + (d > 0 ? 4.0 * exp(-x / 25) : 0.0);
            const float band = exp(-d * d / (2 * sig * sig));
            const float q = d + 5.0 * smoothstep(5.0, 70.0, x) * (loopNoise(float2(a / 24, d / 7 + 3), STREAM_LOOP / 24) - 0.5);
            const float streaks = mix(1.0, 0.35 + 1.3 * loopNoise(float2(a / 30, q / 3.5 + 11), STREAM_LOOP / 30), 0.6 * smoothstep(4.0, 40.0, x));
            float strands = 0;
            for (int i = 0; i < 3; i++) {
                const float off = (i - 1) * 0.9 * sig + 1.2 * sig * (loopNoise(float2(a / 48, 17 + 5 * i), STREAM_LOOP / 48) - 0.5);
                const float w = 0.7 + 0.008 * x;
                const float e = d - off;
                strands += exp(-e * e / (2 * w * w)) * smoothstep(0.3, 0.65, loopNoise(float2(a / 40, 31 + 7 * i), STREAM_LOOP / 40));
            }
            const float patches = mix(0.5, 1.4, loopNoise(float2(a / 40, 3.1), STREAM_LOOP / 40));
            const float len = STREAM_LEN * (0.85 + 0.3 * g);
            const float along = exp(-(x / len) * (x / len)) * smoothstep(-3.0, 8.0, dx);
            const float hazeW = 2.6 * sig;                                 // and a haze about it
            const float haze = exp(-d * d / (2 * hazeW * hazeW));
            const float wide = 1.7 * sig;                                  // diffused: a soft haze of powder, no strands
            const float soft = exp(-d * d / (2 * wide * wide)) * 0.55 + STREAM_HAZE * 1.5 * haze;
            const float stream = mix(band * 0.7 * streaks + 0.3 * strands * smoothstep(20.0, 60.0, x) + STREAM_HAZE * haze, soft, p.diffusion)
                               * mix(1.0, patches, smoothstep(10.0, 50.0, x)) * along * powder;

            // the wisps above it: three, leaving the tip rising and curling right as they go, each coming and going
            float wisps = 0;
            for (int j = 0; j < 3; j++) {
                const float place = 0.4 + 0.27 * j + 0.32 * (loopNoise(float2(a / 48, 70 + 9 * j), STREAM_LOOP / 48) - 0.5);
                const float curl = smoothstep(8.0, 70.0, x) * (7.0 * (loopNoise(float2(a / 24, 80 + 3 * j), STREAM_LOOP / 24) - 0.5)
                                                             + 2.5 * (loopNoise(float2(a / 10, 85 + 3 * j), STREAM_LOOP / 10) - 0.5));
                const float e = dy - (base - place * over + curl);
                const float w = 0.5 + 0.006 * x;
                wisps += (exp(-e * e / (2 * w * w)) + 0.3 * exp(-e * e / (2 * 12 * w * w)))
                       * (1 - 0.25 * j) * smoothstep(0.3, 0.7, loopNoise(float2(a / 20, 90 + 5 * j), STREAM_LOOP / 20))
                       * mix(0.25, 1.2, loopNoise(float2(a / 6, 95 + 5 * j), STREAM_LOOP / 6));   // broken into dust
            }
            wisps *= smoothstep(2.0, 14.0, x) * exp(-x / 45) * mix(1.0, 0.3 + 1.4 * grain, 0.45);
            // the veil: a soft fan of spray from the tip, from level to steeply up, carried out with the wind
            const float rr = length(float2(dx, dy));
            const float rise = atan2(-dy, max(dx, 0.01));                  // radians above level, seen from the tip
            const float veil = smoothstep(-0.15, 0.2, rise) * smoothstep(1.1, 0.5, rise) * smoothstep(0.0, 6.0, rr) * exp(-rr / 45) * smoothstep(115.0, 80.0, rr)
                             * mix(0.5, 1.4, loopNoise(float2(a / 24, dy / 6 + 60), STREAM_LOOP / 24)) * powder;

            const float snow = stream * STREAM_GAIN + wisps * WISP_GAIN * p.wisps + veil * VEIL_GAIN * max(p.wisps, 0.6 * p.diffusion);
            light += snow * (0.75 + 0.35 * g) * smoothstep(-6.0, 1.0, dx) * smoothstep(300.0, 250.0, dx);
    }
    // fine curling fibres of spray off where it leaves, from along its way round to straight up, drifting slowly out
    // (measured at their own reach: the summit's SPRAY_REACH px)
    const float sprayScale = p.reach / SPRAY_REACH;
    const float r = length(float2(X, Y)) / sprayScale;
    const float sdx = X / sprayScale, sdy = Y / sprayScale;
    if (r < SPRAY_REACH * 4 && p.spray > 0) {
        const float ang = atan2(-sdy, sdx);                              // 0 along its way, π/2 up from it
        const float curl = 0.35 * (loopNoise(float2(r / 20 - 0.25 * clock, ang * 3 + 50 + 13 * p.seed), 900) - 0.5) * smoothstep(4.0, 30.0, r);
        const float fibre = smoothstep(0.6, 0.9, loopNoise(float2(r / 16 - 0.25 * clock, (ang + curl) * 26 + 7 * p.seed), 900));
        const float fan = smoothstep(-0.2, 0.2, ang) * smoothstep(1.9, 1.3, ang) * (0.5 + 0.5 * smoothstep(1.3, 0.5, ang));
        const float grain = loopNoise(float2(c.x / 0.75 - clock, c.y / 0.75), 4800);
        light += fibre * fan * exp(-r / SPRAY_REACH) * smoothstep(1.5, 7.0, r) * (0.6 + 0.8 * grain) * SPRAY_GAIN * p.spray;
    }
    // a burst: a soft glow where it leaves the ridge (the shoulders have one in the concept; the summit not)
    light += p.burst * (0.5 * exp(-r * r / (2 * 4.0 * 4.0)) + 0.2 * exp(-r / 12));
    return light * p.gain;
}

/// Light that can only brighten, never past white (screen).
static float3 screen(float3 col, float3 light) { return 1 - (1 - col) * (1 - saturate(light)); }

static float3 stormColor(texture2d<float> chroma, float2 grid, float2 tile, float2 local, float blue) {
    constexpr sampler s(coord::normalized, filter::linear, address::clamp_to_edge);
    const float2 size = float2(chroma.get_width(), chroma.get_height());
    const float2 tileSize = size / float2(2 * grid.x, grid.y);
    const float2 pixel = clamp(local * tileSize, float2(0.5), tileSize - 0.5);
    const float2 red = (tile * tileSize + pixel) / size;
    return blue * float3(chroma.sample(s, red).r, chroma.sample(s, red + float2(0.5, 0)).r, 1);
}

/// Full-resolution flake detail comes from the blue plane. The companion recovers the rendered color.
static float3 blenderStorm(texture2d<float> atlas, texture2d<float> chroma, constant KailashU &u, float2 canvas,
                           float t) {
    const float2 local = (canvas - float2(30, 0)) / float2(964, 1072);
    if (any(local <= 0) || any(local >= 1)) return 0;

    constexpr sampler s(coord::normalized, filter::linear, address::clamp_to_edge);
    const float2 grid = float2(u.stormColumns, u.stormRows);
    const uint columns = uint(u.stormColumns), last = uint(u.stormFrames) - 1;
    const float2 tileSize = float2(atlas.get_width(), atlas.get_height()) / grid;
    const float2 pixel = clamp(local * tileSize, float2(0.5), tileSize - 0.5);
    const float frame = min(t * u.stormFPS, float(last));
    const uint a = uint(frame), b = min(a + 1, last);
    const float2 atlasSize = tileSize * grid;
    const float2 tileA = float2(a % columns, a / columns), tileB = float2(b % columns, b / columns);
    const float v0 = atlas.sample(s, (tileA * tileSize + pixel) / atlasSize).r;
    const float v1 = atlas.sample(s, (tileB * tileSize + pixel) / atlasSize).r;
    const float blue = mix(v0 * v0, v1 * v1, fract(frame));
    if (blue == 0) return 0;
    const float side = smoothstep(0.0, 0.10, min(local.x, 1 - local.x));
    const float fade = side * smoothstep(0.0, 0.22, 1 - local.y);
    if (u.stormChroma == 0) {
        // Older offline bakes have only the blue plane.
        const float3 color = mix(float3(0.11, 0.31, 1), float3(0.48, 0.70, 1), smoothstep(0.08, 0.42, blue * fade));
        return color * blue * fade;
    }
    return mix(stormColor(chroma, grid, tileA, local, v0 * v0), stormColor(chroma, grid, tileB, local, v1 * v1),
               fract(frame)) * fade;
}

static float3 scatterLight(float3 col, float3 light) {
    const float3 display = saturate(col);
    const float3 linear = select(display / 12.92, pow((display + 0.055) / 1.055, float3(2.4)), display > 0.04045);
    const float3 lit = screen(linear, light);
    return select(lit * 12.92, 1.055 * pow(lit, float3(1.0 / 2.4)) - 0.055, lit > 0.0031308);
}

// Integral of a smooth change in wind speed. When a gust eases, the snow keeps the distance it traveled.
static float windTravel(float t, float start, float end) {
    const float u = saturate((t - start) / (end - start));
    return (end - start) * u * u * u * (1 - 0.5 * u) + max(0.0, t - end);
}

static float driftingFlakes(float2 p, float t, float2 flow, float2 velocity, float push,
                            float spacing, float scale, float seed) {
    const float a = p.y / 126 - 0.89 * t + seed;
    const float b = (p.x + 0.21 * p.y) / 91 + 0.63 * t + 1.97 * seed;
    const float2 curl = float2(34 * sin(a) + 13 * sin(b * 1.69), 26 * sin(b) + 10 * cos(a * 1.62));
    const float2 carried = p - flow + curl;
    const float2 q = carried / spacing;
    const float2 cell = floor(q);
    const float h = hash(cell + seed);
    const float k = hash(cell + seed + 31);
    const float2 offset = 0.22 + 0.56 * float2(hash(cell + seed + 11), hash(cell + seed + 71));
    const float2 d = (fract(q) - offset) * spacing;
    const float patch = noise(carried / float2(142, 105) + seed);
    const float visible = smoothstep(0.69 - 0.24 * patch - 0.19 * push, 0.92 - 0.18 * patch, h);
    const float2 flutter = float2(13 * cos(a) - 5 * cos(b * 1.69), 12 * cos(b) + 7 * sin(a * 1.62));
    const float2 direction = velocity + flutter;
    const float rotation = atan2(direction.y, direction.x) + 0.32 * sin(b + h * 6);
    const float2 along = float2(cos(rotation), sin(rotation));
    const float2 across = float2(-along.y, along.x);
    const float radius = scale * mix(0.30, 1.08, k * k);
    const float2 size = float2(radius * (1.22 + 1.14 * smoothstep(8.0, 76.0, length(direction))), radius);
    const float2 flake = float2(dot(d, along), dot(d, across)) / size;
    const float reflect = 0.46 + 0.54 * pow(0.5 + 0.5 * sin(t * (1.7 + 2.3 * k) + h * 12), 4.0);
    return exp(-0.52 * length_squared(flake)) * visible * reflect * mix(0.56, 1.0, k);
}

struct SnowWind {
    float push;
    float swept;
};

static SnowWind stormWind(float t, float phraseIndex) {
    // The returning drum lands 4.16 s after the first "Shiva" in both recorded patterns.
    const float starts[] = {-6.84, -4.85, 4.16, 4.76};
    const float crests[] = {-5.45, 0.85, 5.01, 6.67};
    const float eases[] = {-4.65, 1.85, 7.08, 7.08};
    const float rests[] = {-2.75, 3.05, 10.25, 10.25};
    const float gains[] = {0.19, 0.60, 0.36, 0.64};
    SnowWind wind = {0, 0};
    for (uint i = 0; i < 4; ++i) {
        wind.push += gains[i] * (smoothstep(starts[i], crests[i], t) - smoothstep(eases[i], rests[i], t));
        const float travel = windTravel(t, starts[i], crests[i]) - windTravel(t, eases[i], rests[i]);
        const float cycle = 0.5 * (eases[i] + rests[i] - starts[i] - crests[i]);
        wind.swept += gains[i] * (travel + phraseIndex * cycle);
    }
    return wind;
}

struct AirborneSnow {
    float flakes;
    float pockets;
};

// Two distant currents run throughout the session. A gust lifts them as it speeds up their drift.
static AirborneSnow backgroundSnow(float2 c, float time, SnowWind wind, float coveredLight) {
    const float2 driftA = float2(19, 17), liftA = float2(41, -51);
    const float2 driftB = float2(-16, 14), liftB = float2(-32, -37);
    const float2 flowA = driftA * time + liftA * wind.swept;
    const float2 flowB = driftB * time + liftB * wind.swept;
    const float2 a = c - flowA, b = c - flowB;
    const float pockets = 0.55 * noise(float2(a.x / 114, (a.y + 0.34 * a.x) / 53) + 6.2)
        + 0.45 * noise(float2(b.x / 147, (b.y - 0.25 * b.x) / 69) + 13.5);
    const float distance = min(abs(c.y - (SUMMIT.y + 83)), 680.0);
    const float ridge = exp(-distance / 226);
    const float density = 0.63 + 0.37 * ridge + 0.42 * smoothstep(0.007, 0.095, coveredLight);
    const float light = 0.34 * driftingFlakes(c, time, flowA, driftA + liftA * wind.push, wind.push, 10, 0.77, 2.4)
        + 0.61 * driftingFlakes(c, time, flowB, driftB + liftB * wind.push, wind.push, 16, 1.12, 11.8);
    return {light * density * mix(0.64, 1.0, wind.push) * mix(0.75, 1.18, pockets), pockets};
}

// One current drifts in front of the painting. More grains catch the wind over the two near ranges.
static float foregroundSnow(float2 c, float time, SnowWind wind, float mountainCover, float ridges) {
    const float2 drift = float2(26, 13), lift = float2(22, -34);
    const float2 flow = drift * time + lift * wind.swept;
    const float settles = 1 - smoothstep(SUMMIT.y + 240, SUMMIT.y + 570, c.y);
    const float flakes = driftingFlakes(c, time, flow, drift + lift * wind.push, 0.65 * wind.push * ridges,
                                        34, mix(1.02, 1.35, ridges), 22.1);
    const float loose = settles * (0.16 + 0.09 * wind.push) * (1 - 0.52 * mountainCover);
    const float overRidges = ridges * (0.025 + 0.23 * wind.push);
    return flakes * (loose + overRidges);
}

// The sheltered current moves mostly across the valley, with loose powder between the flakes.
static float valleySnow(float2 c, float time, SnowWind wind) {
    const float2 drift = float2(33, 4), gust = float2(38, -7);
    const float2 flow = drift * time + gust * wind.swept;
    const float2 p = c - flow;
    const float pockets = 0.72 * noise(p / float2(133, 33) + 5.4)
        + 0.28 * noise(p / float2(60, 24) + 18.1);
    const float powder = smoothstep(0.32, 0.84, pockets) * (0.016 + 0.12 * wind.push);
    const float flakes = driftingFlakes(c, time, flow, drift + gust * wind.push, wind.push, 21, 0.84, 34.8);
    return powder + flakes * (0.09 + 0.23 * wind.push);
}

static float starPoint(float distanceSquared, float radius) {
    const float d = distanceSquared / (radius * radius);
    return 0.83 * exp(-0.5 * d) + 0.17 * exp(-0.065 * d);
}

// A handful of distant stars sit among the painted highlights. Each twinkles at its own pace.
constant float2 SHIVA_RIM_STARS[] = {
    float2(306, 508), float2(687, 413), float2(415, 360), float2(385, 327),
    float2(611, 280), float2(406, 223), float2(592, 232), float2(495, 115),
};
// SHIVA_EYE_STAR (KailashConstants.h)

static float shivaRimStarlight(float2 c, float time, float pockets) {
    float light = 0;
    for (uint i = 0; i < sizeof(SHIVA_RIM_STARS) / sizeof(float2); ++i) {
        const float distanceSquared = length_squared(c - SHIVA_RIM_STARS[i]);
        if (distanceSquared > 121) continue;
        const float seed = 1.7 + 13.37 * i;
        const float twinkle = noise(float2(seed + time * (0.46 + 0.065 * i), seed));
        const float shine = smoothstep(0.43, 0.87, twinkle) * mix(0.42, 1.0, pockets);
        light += starPoint(distanceSquared, 0.74 + 0.24 * hash(float2(seed))) * shine;
    }
    return light;
}

fragment float4 kailashFragment(KOut in [[stage_in]], constant KailashU &u [[buffer(0)]],
                                texture2d<float> sky [[texture(0)]], texture2d<float> shiva [[texture(1)]],
                                texture2d<float> stars [[texture(2)]], texture2d<float> mountain [[texture(3)]],
                                texture2d<float> mist [[texture(4)]], texture2d<float> halo [[texture(5)]],
                                texture2d<float> shiva2 [[texture(6)]], texture2d<float> shiva3 [[texture(7)]],
                                texture2d<float> snowRidges [[texture(8)]], texture2d<float> stormPass [[texture(9)]],
                                texture2d<float> stormChroma [[texture(10)]]) {
    constexpr sampler s(filter::linear, mip_filter::linear, address::clamp_to_edge);
    constexpr sampler sideways(filter::linear, mip_filter::linear, s_address::repeat, t_address::clamp_to_zero);
    const float2 sp = in.pos.xy;
    const float2 c = (sp - float2(u.ox, u.oy)) / u.s;           // canvas px: nothing zooms, Kailash never moves
    const float2 uv = c / CANVAS;

    const bool revealing = u.crownFeather > 0;
    const float2 crown = float2(u.crownX * u.w, u.crownY * u.h);
    const float terrain = revealing
        ? 1 - smoothstep(u.crownRadius - u.crownFeather, u.crownRadius, distance(sp, crown) / u.h)
        : 1;
    const float coverage = max(terrain, u.skyVisibility);
    if (coverage == 0) return float4(0);

    // The first updraft reaches the shoulders. The second reveals the figure, which clears as the snow falls.
    const float t = u.stormAtlasTime - u.stormLeadIn;
    const float height = SUMMIT.y - c.y;
    const float snowAmount = u.stormAmount * u.skyVisibility;
    // in over its first seconds, and out over the clip's last 0.7 s
    const float atlasBlend = smoothstep(0.0, 3.15, u.stormAtlasTime)
        * (1 - smoothstep(u.stormLength - 0.72, u.stormLength - 0.04, u.stormAtlasTime));
    const bool playPass = snowAmount > 0 && atlasBlend > 0 && u.stormFrames > 0;
    const float3 stormLight = playPass ? blenderStorm(stormPass, stormChroma, u, c, u.stormAtlasTime) * atlasBlend : 0;
    const float crossingLight = stormLight.b;
    const SnowWind wind = stormWind(t, u.stormPhraseIndex);
    // Live flakes follow the recording clock and stay visible when the baked gust loops.
    const float snowBed = mix(0.75, 1.0, saturate(wind.push));
    const AirborneSnow airborne = snowAmount > 0
        ? backgroundSnow(c, u.stormTime, wind, crossingLight)
        : AirborneSnow{0, 0};
    const float pockets = smoothstep(0.25, 0.69, airborne.pockets);
    const float delay = mix(0.45, -0.32, pockets);
    const float lowGust = smoothstep(0.32, 2.26, t - delay - max(0.0, height - 70) / 435)
        * (1 - 0.79 * smoothstep(2.48, 4.61, t));
    const float highGust = smoothstep(4.65, 6.20, t - delay - max(0.0, height - 95) / 705);
    const float shoulders = 1 - smoothstep(180.0, 302.0, height);
    const float caughtSnow = smoothstep(0.008, 0.067, crossingLight);
    // The upper outline clears first, with patches of lit snow carrying the lower silhouette a little longer.
    const float fallDelay = clamp((142.0 - height) / 480.0, -0.41, 0.37) + 0.34 * (pockets - 0.5) + 0.22 * caughtSnow;
    const float fullReveal = highGust * (1 - smoothstep(7.65, 10.90, t - fallDelay));
    const float firstReveal = lowGust * (1 - highGust);
    const float accumulation = max(firstReveal * shoulders * 0.67, fullReveal) * u.stormAmount;
    const float skyLight = max(firstReveal * 0.45, fullReveal) * u.stormAmount;
    const float remembered = mix(SHIVA_REST, SHIVA_KEPT, u.aware);
    const float rest = mix(SHIVA_REST, remembered, 1 - u.stormAmount + accumulation);
    const float there = mix(rest, 1.0, accumulation * mix(mix(0.46, 0.57, highGust), 1.0,
                                                          max(pockets, 0.58 * caughtSnow))) * u.shiva;
    const float3 flakeColor = float3(0.42, 0.59, 0.81);
    float3 col = sky.sample(s, uv).rgb * (1 + skyLight * float3(0.15, 0.26, 0.42)) * u.skyVisibility;

    // At rest the painted stars twinkle softly. During the storm their brighter glints come from Blender.
    float3 starlight = 0;
    const float4 st = stars.sample(s, uv);
    if (st.a > 0) {
        const float pace = 0.15 + 0.35 * fract(st.a * 7.13);
        const float n = 0.75 * noise(float2(u.clock * pace, st.a * 211))
            + 0.25 * noise(float2(u.clock * pace * 2.3, st.a * 97));
        const float blend = playPass ? smoothstep(0.0, 0.65, t) * atlasBlend * u.stormAmount : 0;
        starlight = st.rgb * mix(0.08 + 3.2 * n * n, 0.80 + 0.6 * skyLight, blend) * u.starVisibility;
    }

    // ---- Shiva, as much as he is there now, through the user's frames: not there (0), faint (1), clearer (2), full (3);
    // each what he does to the sky (rgb his light, alpha how much of it he hides), so mixing two mixes the paintings
    {
        const float stage = 3 * there;
        const float4 faint = shiva.sample(s, uv), clearer = shiva2.sample(s, uv), full = shiva3.sample(s, uv);
        const float4 sv = stage < 1 ? faint * stage : (stage < 2 ? mix(faint, clearer, stage - 1) : mix(clearer, full, stage - 2));
        const float rimLight = 1 + 0.12 * skyLight + 0.64 * min(crossingLight, 0.28);
        col = col * (1 - 0.67 * sv.a) + sv.rgb * rimLight * u.skyVisibility;
        col += starlight * (1 - 0.24 * sv.a);

        // Moving flakes pick up the moonlight where they cross the fine painted edges.
        const float exposure = accumulation * u.shiva * u.skyVisibility;
        if (exposure > 0.002 && (full.b > 0.02 || airborne.flakes > 0.018)) {
            const float broad = shiva3.sample(s, uv, level(4.0)).b;
            const float detail = clamp(full.b - broad, 0.0, 0.11);
            const float awayFromTilak = 1 - (1 - smoothstep(24.0, 65.0, abs(c.x - 512)))
                * (1 - smoothstep(14.0, 37.0, abs(c.y - 228)));
            const float reflected = mix(0.15, 1.30, pockets) + 0.32 * caughtSnow;
            const float2 blown = float2(mix(-16, 21, pockets), mix(4, -17, wind.push));
            const float carried = shiva3.sample(s, uv - blown / CANVAS, level(2.5)).b;
            const float rim = smoothstep(0.003, 0.065, detail);
            const float grains = airborne.flakes * max(rim, 0.56 * smoothstep(0.040, 0.14, carried));
            col += float3(0.38, 0.64, 1.0) * (detail * reflected + 0.43 * grains) * exposure * awayFromTilak;
        }

        if (exposure > 0.002 && c.x > 290 && c.x < 705 && c.y > 100 && c.y < 524) {
            const float rimStars = shivaRimStarlight(c, u.stormTime, pockets);
            const float eyeGather = smoothstep(5.94, 7.18, t) * (1 - smoothstep(7.38, 9.48, t));
            const float eyeDistance = length_squared(c - SHIVA_EYE_STAR);
            const float eye = eyeDistance < 100 && eyeGather > 0 ? starPoint(eyeDistance, 0.84) * eyeGather : 0;
            col += float3(0.66, 0.80, 1.0) * (0.37 * rimStars + 0.24 * eye) * exposure;
        }
    }

    const float3 snowLight = stormLight * (0.95 * snowAmount);
    if (snowLight.b > 0.00001) col = scatterLight(col, snowLight);
    col = screen(col, flakeColor * airborne.flakes * snowAmount * snowBed);

    // the start screen's gust: rising over ~1 s, easing away over the next few
    const float swell = u.shiva == 0 && u.gustAge >= 0
        ? smoothstep(0.0, 0.9, u.gustAge) * (1 - smoothstep(1.8, 4.5, u.gustAge)) : 0;

    // ---- A blue aura over Kailash's top: the night lit by its snow, smooth, brightest just above the summit, wider than
    // tall, fading upward (behind the mountain)
    {
        const float2 at = (c - SUMMIT - float2(-10, -45)) / float2(1.7, 1.0);
        col = screen(col, SCATTER_FAR * AURA_GAIN * exp(-length(at) / AURA_REACH) * terrain);
    }

    // ---- Kailash and its ranges in front, its glow close about its summit
    const float4 m = mountain.sample(s, uv);
    const float nearTip = exp(-length_squared(c - SUMMIT) / (2 * 4.0 * 4.0));
    const float mountainLight = m.a + (1 - m.a) * mix(SUMMIT_GLOW_FAR, 0.45, nearTip);
    col = col * (1 - m.a * terrain) + m.rgb * mountainLight * terrain;

    // Part of the storm is between the viewer and the slopes.
    if (snowLight.b > 0.0001 && m.a > 0.01 && terrain > 0) {
        const float clearAbove = 1 - mountain.sample(s, uv - float2(0, 35) / CANVAS).a;
        col = scatterLight(col, snowLight * (m.a * terrain * (0.36 + 0.26 * clearAbove)));
    }

    // ---- Snow blowing about Kailash's top, not away: a rim of it hugging the outline and a faint glow beyond, its
    // thickness swirling slowly in place (two patterns turning on their own circles; their periods divide the hour)
    {
        const float4 hl = halo.sample(s, uv);
        const float ripple = 4 * terrain * (1 - terrain);
        col = screen(col, hl.g * (SNOW_LIGHT * LINES_GAIN * terrain + float3(0.10, 0.052, 0.027) * ripple));
        if (hl.r > 0.002) {
            // a soft cloud of snow, thicker and thinner in big soft shapes, shifting slowly back and forth on their own
            // circles (their periods divide the hour); no streaks, no grain
            const float turn = 2 * M_PI_F * u.clock;
            const float big = noise(c / 70 + float2(12 * sin(turn / 60), 9 * cos(turn / 60)) / 70);
            const float soft = noise(c / 35 + float2(-8 * cos(turn / 40), 7 * sin(turn / 40)) / 35 + 31);
            const float snowy = 0.55 + 0.9 * (0.65 * big + 0.35 * soft - 0.5);
            const float3 cloudLight = mix(SCATTER_FAR, SCATTER_NEAR, pow(saturate((hl.r - 0.07) / 0.78), 0.8));
            col = screen(col, cloudLight * SCATTER_GAIN * hl.r * snowy * terrain);
            // a few specks of snow rising from it: many close to the mountain, some in the middle, very few high up (user:
            // "as if some particles rise high but very few, some in the mid range, some up close to the mountain"). Each
            // lives in its own cell, rising slowly and drifting a little right, swaying side to side, and is there only
            // where the cloud at its place is thick enough for it: they thin out as they rise, fading in and out, never
            // popping or twinkling. (Cell indices wrap with the hour, so the flow loops without a jump.)
            const float2 flow = float2(c.x - SPECK_DRIFT * u.clock, c.y + SPECK_RISE * u.clock);
            const float2 cell = floor(flow / SPECK_CELL);
            const float2 loop = float2(SPECK_DRIFT, SPECK_RISE) * 3600 / SPECK_CELL;
            const float2 id = cell - loop * floor(cell / loop);
            const float h1 = hash(id + 0.5), h2 = hash(id + 17.3), h3 = hash(id + 41.7), h4 = hash(id + 73.1);
            const float2 home = (cell + 0.25 + 0.5 * float2(h1, h2)) * SPECK_CELL;
            const float periods[4] = {8, 10, 12, 15};
            const float sway = 1.5 * sin(2 * M_PI_F * (u.clock / periods[int(h4 * 3.999)] + h1));
            const float2 apart = flow - home - float2(sway, 0);
            const float2 now = home + float2(sway + SPECK_DRIFT * u.clock, -SPECK_RISE * u.clock);
            const float thick = halo.sample(s, now / CANVAS).r;
            const float there = smoothstep(0.0, 0.12, SPECK_DENSITY * pow(thick, 0.7) - h3);
            const float3 speckLight = mix(SCATTER_FAR, SCATTER_NEAR, pow(saturate((thick - 0.07) / 0.78), 0.8));
            col = screen(col, speckLight * SPECK_GAIN * there * (0.35 + 0.65 * h4) * exp(-dot(apart, apart) / (2 * 0.45 * 0.45)) * terrain);
        }
        if (hl.b > 0.002) {
            const float2 q = c / 20;
            const float turn = 2 * M_PI_F * u.clock;
            const float swirl = 0.6 * noise(q + 5 * float2(sin(turn / 80), cos(turn / 80)))
                              + 0.4 * noise(q * 2.2 + 4 * float2(cos(turn / 48), -sin(turn / 48)) + 17);
            col = screen(col, SNOW_LIGHT * HALO_EDGE * hl.b * mix(0.75, 1.15, swirl) * terrain);
        }
        // the start screen's wave of moonlight, passing down over the snow (fainter as it spreads)
        if (u.shiva == 0 && u.gustReach > -0.2 && u.gustReach < 0.8) {
            const float x = (distance(c, SUMMIT) / CANVAS.y - u.gustReach) / GUST_WIDTH;
            const float band = exp(-x * x) * smoothstep(0.02, 0.12, u.gustReach) * (1 - 0.5 * smoothstep(0.12, 0.35, u.gustReach));
            if (band > 0.002) {
                // only on the mountain (the snowy edges' glow reaches out over the sky, and lit it hazes the night), and
                // little on the snow already near white: lit further, the bloom haloes it (a haze about the summit)
                const float lum = dot(m.rgb, float3(0.3, 0.5, 0.2));
                const float snow = smoothstep(0.2, 0.6, lum) * (1 - 0.6 * smoothstep(0.6, 0.9, lum));
                col = screen(col, SNOW_LIGHT * GUST_GAIN * band * (snow + 0.8 * hl.g + 0.6 * hl.b * m.a) * terrain);
            }
        }
    }

    // Setup keeps a little summit drift, gusting now and then. During the chant the moving storm supplies the gusts.
    if (u.shiva == 0) {
        for (int i = 0; i < PLUME_COUNT; i++) {
            col = screen(col, SNOW_LIGHT * plume(c, PLUMES[i], u.clock) * (1 + GUST_PLUME * swell) * terrain);
        }
    }

    // ---- The mist drifting slowly rightward over the ranges, light laid over them
    const float drift = MIST_SIZE.x * MIST_WRAPS / 3600 * u.clock;
    const float4 v = mist.sample(sideways, float2((c.x - drift) / MIST_SIZE.x, (c.y - MIST_TOP) / MIST_SIZE.y));
    col = screen(col, v.rgb * v.a * MIST_GAIN * terrain);
    if (snowAmount > 0 && c.y < SUMMIT.y + 570) {
        const float2 masks = c.y > SUMMIT.y ? snowRidges.sample(s, uv).rg * terrain : 0;
        const float near = foregroundSnow(c, u.stormTime, wind, m.a * terrain, masks.r);
        const float inValley = masks.g > 0 ? masks.g * valleySnow(c, u.stormTime, wind) : 0;
        col = screen(col, flakeColor * (near + inValley) * snowAmount * snowBed);
    }

    return float4(col + (hash(sp) - 0.5) / 255.0 * coverage, coverage);
}

// ---- A bloom over the whole picture (user: "you can't just apply a bloom filter or something?"): whatever is bright
// glows softly, blurred, as the concept's snow does: the snow on every peak, the snow blowing off Kailash, his tilak.
// KailashRenderer draws the picture apart, takes its bright light at a quarter of its size (bloomBright), blurs it
// there and again at an eighth (bloomBlur, both ways), and lays both back over it (bloomCompose): the light under the
// glow a little softened, the glow screened over it. Kept in display values, as the picture is.
// BLOOM_THRESHOLD, BLOOM_KNEE (KailashConstants.h): light from 0.4 begins to glow, fully from 0.75
// BLOOM_NEAR, BLOOM_FAR (KailashConstants.h): the close glow (σ ≈ 12 px) and the wide (σ ≈ 32 px)
// BLOOM_GAIN, BLOOM_DIM (KailashConstants.h): how much it glows; how much the light under it softens

// Must match BloomUniforms in KailashRenderer.swift.
struct BloomU {
    float2 texel;               // 1 / the target's size (px → uv)
    float2 step;                // one source px (uv), along the blur's way for bloomBlur
    float threshold;            // bloomBright: 0 its bright light (from BLOOM_THRESHOLD), −1 all of it (a smaller copy)
    float sigma;                // bloomBlur: its width, in source px
    float bottomShade;
};

/// A quarter-size (or half-size) copy of `src`'s bright light: four bilinear taps average each 4 × 4 block.
fragment float4 bloomBright(KOut in [[stage_in]], constant BloomU &b [[buffer(0)]], texture2d<float> src [[texture(0)]]) {
    constexpr sampler lin(filter::linear, address::clamp_to_edge);
    const float2 uv = in.pos.xy * b.texel;
    const float3 c = 0.25 * (src.sample(lin, uv + float2(-b.step.x, -b.step.y)).rgb + src.sample(lin, uv + float2(b.step.x, -b.step.y)).rgb
                           + src.sample(lin, uv + float2(-b.step.x, b.step.y)).rgb + src.sample(lin, uv + float2(b.step.x, b.step.y)).rgb);
    const float l = dot(c, float3(0.3, 0.5, 0.2));
    const float from = b.threshold < 0 ? -1.0 : BLOOM_THRESHOLD;
    return float4(c * smoothstep(from, from + BLOOM_KNEE, l), 1);
}

/// `src` blurred one way (b.step) with a gaussian of b.sigma px.
fragment float4 bloomBlur(KOut in [[stage_in]], constant BloomU &b [[buffer(0)]], texture2d<float> src [[texture(0)]]) {
    constexpr sampler lin(filter::linear, address::clamp_to_edge);
    const float2 uv = in.pos.xy * b.texel;
    float3 sum = 0;
    float total = 0;
    for (int i = -12; i <= 12; i++) {
        const float w = exp(-float(i * i) / (2 * b.sigma * b.sigma));
        sum += w * src.sample(lin, uv + float(i) * b.step).rgb;
        total += w;
    }
    return float4(sum / total, 1);
}

/// The picture with its glow: the light under the glow a little softened, the glow screened over it.
fragment float4 bloomCompose(KOut in [[stage_in]], constant BloomU &b [[buffer(0)]], texture2d<float> scene [[texture(0)]],
                             texture2d<float> near [[texture(1)]], texture2d<float> far [[texture(2)]]) {
    constexpr sampler lin(filter::linear, address::clamp_to_edge);
    const float2 uv = in.pos.xy * b.texel;
    const float4 base = scene.read(uint2(in.pos.xy));
    float3 col = base.rgb;
    const float3 glow = BLOOM_NEAR * near.sample(lin, uv).rgb + BLOOM_FAR * far.sample(lin, uv).rgb;
    col *= 1 - BLOOM_DIM * saturate(dot(glow, float3(0.3, 0.5, 0.2)) * 2);
    col = 1 - (1 - col) * (1 - saturate(glow * BLOOM_GAIN));
    const float shade = b.bottomShade * saturate((uv.y - 0.62) / 0.38);
    return float4(min(col, float3(base.a)) * (1 - shade), base.a);
}
