// The GLSL ES 3.00 port of ios/Chant/Graphics/Kailash.metal: this file holds what Kailash.metal declares outside its
// stage functions (the uniforms' structs and the helpers), in its order and with its comments; each stage function is
// in its own file, named after it (kailashVertex.vert, kailashFragment.frag, bloomBright.frag, bloomBlur.frag,
// bloomCompose.frag), which includes this one. The loader (SkyContext.kt) resolves the `#include` lines textually. A
// change on one side should be easy to find on the other: keep the names, the order and the comments as Metal's.
//
// The port's only departures from Metal, each in one place:
// - Metal measures a fragment's place from its target's top left, GL's gl_FragCoord from its bottom left. The picture
//   and its glow are drawn offscreen (KailashRenderer.kt), into textures whose first row is taken as the top, as
//   Metal's and as the layers are uploaded (their top row first): there gl_FragCoord is Metal's position as it is.
//   Only the last pass, bloomCompose, draws into the view's own surface, whose first row is its bottom: the flip is
//   done once, there, where it takes its `pos`.
// - GLSL converts nothing: every number that is a float is written as one (`2.0`, not `2`).
// - GLSL's smoothstep is undefined with its edges reversed, which Metal's allows: those are written as
//   `1.0 - smoothstep(lower, upper, x)`, the same curve.
// - Metal's samplers are each texture's own filtering and wrapping in GL (set where KailashRenderer.kt uploads it):
//   `s`, linear between mip levels and clamped to the edge, is `texture()`; `sideways` (the mist: repeating across,
//   nothing above or below) is sampleSideways below; `level(n)` is `textureLod()`. Where Metal samples inside a branch
//   that not every pixel takes, GL's derivatives are undefined there, so those read the full-size image
//   (`textureLod(…, 0.0)`), which is what the picture, filling the screen's height, reads anyway.
#include "KailashConstants.glsl"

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

// Must match KailashRenderer.kt's uniforms, field for field (each set by name: "u.w", …).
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

// The canvas, the summit and the tuning below come from shared/chant-assets/kailash.json (KailashConstants.glsl), which
// the Blender bake, the export and the app read too.
// CANVAS (KailashConstants.glsl): the canvas the layers are drawn on (tools/kailash.py)
// the mist band (kailash-mist.png, seamless sideways): its size and top on the canvas, how it is laid over the ranges,
// and how many times an hour it drifts its width (~3.4 px a second); the period divides the clock's hour
// MIST_SIZE (KailashConstants.glsl)
// MIST_TOP (KailashConstants.glsl)
// MIST_GAIN (KailashConstants.glsl)
// MIST_WRAPS (KailashConstants.glsl)
// Shiva in the sky: how much of him shows at rest, at first (`aware` 0) and once the chant has gone on (`aware` 1)
// SHIVA_REST, SHIVA_KEPT (KailashConstants.glsl)
// Kailash's summit: its glow kept close about its tip, fainter further out (the haze it spread was too much)
// SUMMIT (KailashConstants.glsl)
// SUMMIT_GLOW_FAR (KailashConstants.glsl)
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
// SNOW_LIGHT (KailashConstants.glsl): blown snow: white, a little of the night's blue
// STREAM_LOOP (KailashConstants.glsl): px after which the carried patterns repeat (divides V × 3600)
// STREAM_LEN (KailashConstants.glsl): px over which the main stream fades
// STREAM_AMP, STREAM_WAVE, STREAM_PERIOD (KailashConstants.glsl): its wave: px high (at most), px long, seconds
// STREAM_GAIN, WISP_GAIN, VEIL_GAIN (KailashConstants.glsl)
// STREAM_GRAIN (KailashConstants.glsl): how much the snow's fine grain shows in the stream's tail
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
// PLUMES (KailashConstants.glsl), in order: Kailash's summit; its left shoulder: a faint fan up-right; its right shoulder: powder along the ridge
// STREAM_HAZE (KailashConstants.glsl): the haze about the main stream (user: "some more of that halo/haze")
// Snow blowing about Kailash's top, not away (kailash-halo.png: a rim hugging its outline, a faint wide glow beyond),
// measured on the concept: ~+50/255 at the outline, +30 at 15 px, +10 at 40 px, more at the top and windward
// Scattered snow blowing about Kailash, slowly and gently (user: "there should be a more broad and faint snow effect
// like the peak but way more scattered, it feels like a glow behind the mountain but it is just scattered snow in the
// wind"; then: "it is way more diffused, almost like a big cloud, there is no visible individual streams, it mostly
// feels like a glowy cloud with bloom on it, with slight movement"): a broad soft cloud hugging its outline (halo r),
// brightest at the edge, thicker and thinner in big soft shapes that shift slowly; no streaks (streaks along the
// outline read as a stream, wisps standing off it as lines)
// SCATTER_GAIN (KailashConstants.glsl)
// its colour: the snow's white at the edge, turning the night's blue as it thins out, merging with the sky (user: "the
// upper edge of that gradient … more bluish then white, like it merged with the atmosphere"); measured on the
// concept (its glow over the sky, by distance from the slope: 0.82 0.88 1 at the edge, 0.6 0.75 1 at 15 px, 0.43 0.71
// 1 from 50 px), followed by how thick the cloud is
// SCATTER_FAR, SCATTER_NEAR (KailashConstants.glsl)
// A blue aura over Kailash's top (user: "i am not seeing the blue aura feel on top"), measured straight above the summit
// on the concept: smooth (its unevenness 2–5 against ours 9–12), ~+9 in blue at ~70 px up, +3 at 140, gone by ~175
// AURA_GAIN, AURA_REACH (KailashConstants.glsl)
// specks of snow rising from the cloud: their cell (px), how fast they rise and drift right (px a second; both × 3600 /
// the cell whole), how many there are where it is thick, how bright
// SPECK_CELL, SPECK_RISE, SPECK_DRIFT, SPECK_DENSITY, SPECK_GAIN (KailashConstants.glsl): how much; px a second it drifts (divides the loop's hour)
// LINES_GAIN (KailashConstants.glsl): thin white lines of light along the ridges (halo g)
// As the concept has it about the summit (the glow of its snow is the bloom over the whole picture, at the end; not a
// point of light at the tip: user "you created something like a pin glow on top from where the effect starts"): the
// upper edges of both slopes a little white, and fine fibres of spray curling up-right off the tip (rightward to straight up), drifting slowly
// outward, never blowing away; not a wide haze (it greys the night)
// HALO_EDGE, SPRAY_GAIN, SPRAY_REACH (KailashConstants.glsl)
// The start screen's gusts (user: "nice idle animation in shiva shiva menu, like in the other screen the begin button
// animates sometimes"), as Aum's has its drops: the wind gusts at the summit, its snow streaming brighter (GUST_PLUME,
// over `swell`); then a soft band of moonlight leaves the summit, coming up as it goes, and runs down over what is
// painted bright (the snow, the ridge lines, the snowy edges) and on down the screen to the controls (SetupView). No
// light of its own on the sky or the rock, and none gathered at the tip (a swelling aura there read as a hazy flare
// once the bloom took it): only the painting's snow catches it.
// GUST_PLUME (KailashConstants.glsl)
// GUST_WIDTH (KailashConstants.glsl): the band's half-width, in screen heights: a sheen, not a line
// GUST_GAIN (KailashConstants.glsl)

// (kailashVertex: kailashVertex.vert)

const float M_PI_F = 3.14159265358979;

// Metal's helpers that GLSL lacks.
float saturate(float x) { return clamp(x, 0.0, 1.0); }
vec3 saturate(vec3 x) { return clamp(x, 0.0, 1.0); }
float length_squared(vec2 v) { return dot(v, v); }
/// Metal's fmod: the remainder with the sign of `x` (GLSL's mod takes the sign of `y`).
float fmod(float x, float y) { return x - y * trunc(x / y); }
/// The `sideways` sampler: across, the texture repeats (its own wrapping); above and below it, nothing.
vec4 sampleSideways(sampler2D tex, vec2 uv) { return texture(tex, uv) * step(0.0, uv.y) * step(uv.y, 1.0); }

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

/// A smooth noise repeating every `period` cells along x (a pattern carried along comes round as the clock's hour does).
float loopNoise(vec2 p, float period) {
    vec2 i = floor(p), f = fract(p), k = f * f * (3.0 - 2.0 * f);
    float x0 = i.x - period * floor(i.x / period), x1 = x0 + 1.0 >= period ? 0.0 : x0 + 1.0;
    return mix(mix(hash(vec2(x0, i.y)), hash(vec2(x1, i.y)), k.x),
               mix(hash(vec2(x0, i.y + 1.0)), hash(vec2(x1, i.y + 1.0)), k.x), k.y);
}

/// How strong the wind blows at `x` now, 0.1 … 1: gusts come and go, travelling with it.
float gust(float x, float t) {
    return 0.55 + 0.3 * sin(2.0 * M_PI_F * (t / 90.0 - x / 700.0)) + 0.15 * sin(2.0 * M_PI_F * (t / 48.0 - x / 400.0) + 1.7);
}

/// One plume of snow blown off a peak (`p`, see Plume), as Kailash's summit has it: a main stream leaving almost level
/// along its way, a soft band of wandering strands carried by the wind, fading by ~190 px; three broken wisps rising
/// above it and curling; a veil of spray between; fine fibres of spray curling up off where it leaves, drifting slowly
/// out. Its shape is measured in the summit's px × p.size; the snow's grain keeps its own size. How much snow light
/// is at `c`.
float plume(vec2 c, Plume p, float clock) {
    vec2 v = c - p.from;
    float X = dot(v, vec2(cos(p.angle), -sin(p.angle)));      // px along its way
    float Y = dot(v, vec2(sin(p.angle), cos(p.angle)));       // px across it (below its way: positive)
    float dx = X / p.size, dy = Y / p.size;                    // in the summit's measure
    float light = 0.0;
    if (dx > -6.0 && dx < 300.0 && dy > -120.0 && dy < 50.0) {
            float x = max(dx, 0.0);
            float shift = fmod(p.speed * clock, STREAM_LOOP);        // how far the wind has carried the snow
            float a = max(X, 0.0) - shift + 97.0 * p.seed;           // a place in the carried snow (px)
            float g = gust(p.from.x + 0.5 * x, clock);
            float wave = STREAM_AMP * smoothstep(0.0, 70.0, x) * sin(2.0 * M_PI_F * (x / STREAM_WAVE - clock / STREAM_PERIOD));
            // the main stream's middle (px below the tip) and how far above it the highest wisp is
            float base = 7.0 * (1.0 - exp(-x / 12.0)) + 0.035 * x + 5.0 * smoothstep(100.0, 220.0, x) + wave;
            float over = 60.0 * (1.0 - exp(-x / 40.0));
            // a place in the snow's fine grain (it moves with the wind, never twinkling): its dust
            float grain = loopNoise(vec2(a / 0.75, dy / 0.75), STREAM_LOOP / 0.75);
            float powder = mix(1.0, 0.3 + 1.4 * grain, STREAM_GRAIN * smoothstep(30.0, 140.0, x));

            // the main stream: a soft band, narrow at the tip and widening as it goes, its snow in soft streaks that
            // wander, two or three brighter strands wandering in it, coming and going; thicker and thinner by turns
            float d = dy - base;                                     // px below its middle
            float sig = 4.0 + 0.02 * x + (d > 0.0 ? 4.0 * exp(-x / 25.0) : 0.0);
            float band = exp(-d * d / (2.0 * sig * sig));
            float q = d + 5.0 * smoothstep(5.0, 70.0, x) * (loopNoise(vec2(a / 24.0, d / 7.0 + 3.0), STREAM_LOOP / 24.0) - 0.5);
            float streaks = mix(1.0, 0.35 + 1.3 * loopNoise(vec2(a / 30.0, q / 3.5 + 11.0), STREAM_LOOP / 30.0), 0.6 * smoothstep(4.0, 40.0, x));
            float strands = 0.0;
            for (int i = 0; i < 3; i++) {
                float off = float(i - 1) * 0.9 * sig + 1.2 * sig * (loopNoise(vec2(a / 48.0, 17.0 + 5.0 * float(i)), STREAM_LOOP / 48.0) - 0.5);
                float w = 0.7 + 0.008 * x;
                float e = d - off;
                strands += exp(-e * e / (2.0 * w * w)) * smoothstep(0.3, 0.65, loopNoise(vec2(a / 40.0, 31.0 + 7.0 * float(i)), STREAM_LOOP / 40.0));
            }
            float patches = mix(0.5, 1.4, loopNoise(vec2(a / 40.0, 3.1), STREAM_LOOP / 40.0));
            float len = STREAM_LEN * (0.85 + 0.3 * g);
            float along = exp(-(x / len) * (x / len)) * smoothstep(-3.0, 8.0, dx);
            float hazeW = 2.6 * sig;                                 // and a haze about it
            float haze = exp(-d * d / (2.0 * hazeW * hazeW));
            float wide = 1.7 * sig;                                  // diffused: a soft haze of powder, no strands
            float soft = exp(-d * d / (2.0 * wide * wide)) * 0.55 + STREAM_HAZE * 1.5 * haze;
            float stream = mix(band * 0.7 * streaks + 0.3 * strands * smoothstep(20.0, 60.0, x) + STREAM_HAZE * haze, soft, p.diffusion)
                         * mix(1.0, patches, smoothstep(10.0, 50.0, x)) * along * powder;

            // the wisps above it: three, leaving the tip rising and curling right as they go, each coming and going
            float wisps = 0.0;
            for (int j = 0; j < 3; j++) {
                float fj = float(j);
                float place = 0.4 + 0.27 * fj + 0.32 * (loopNoise(vec2(a / 48.0, 70.0 + 9.0 * fj), STREAM_LOOP / 48.0) - 0.5);
                float curl = smoothstep(8.0, 70.0, x) * (7.0 * (loopNoise(vec2(a / 24.0, 80.0 + 3.0 * fj), STREAM_LOOP / 24.0) - 0.5)
                                                       + 2.5 * (loopNoise(vec2(a / 10.0, 85.0 + 3.0 * fj), STREAM_LOOP / 10.0) - 0.5));
                float e = dy - (base - place * over + curl);
                float w = 0.5 + 0.006 * x;
                wisps += (exp(-e * e / (2.0 * w * w)) + 0.3 * exp(-e * e / (2.0 * 12.0 * w * w)))
                       * (1.0 - 0.25 * fj) * smoothstep(0.3, 0.7, loopNoise(vec2(a / 20.0, 90.0 + 5.0 * fj), STREAM_LOOP / 20.0))
                       * mix(0.25, 1.2, loopNoise(vec2(a / 6.0, 95.0 + 5.0 * fj), STREAM_LOOP / 6.0));   // broken into dust
            }
            wisps *= smoothstep(2.0, 14.0, x) * exp(-x / 45.0) * mix(1.0, 0.3 + 1.4 * grain, 0.45);
            // the veil: a soft fan of spray from the tip, from level to steeply up, carried out with the wind
            float rr = length(vec2(dx, dy));
            float rise = atan(-dy, max(dx, 0.01));                   // radians above level, seen from the tip
            float veil = smoothstep(-0.15, 0.2, rise) * (1.0 - smoothstep(0.5, 1.1, rise)) * smoothstep(0.0, 6.0, rr) * exp(-rr / 45.0) * (1.0 - smoothstep(80.0, 115.0, rr))
                       * mix(0.5, 1.4, loopNoise(vec2(a / 24.0, dy / 6.0 + 60.0), STREAM_LOOP / 24.0)) * powder;

            float snow = stream * STREAM_GAIN + wisps * WISP_GAIN * p.wisps + veil * VEIL_GAIN * max(p.wisps, 0.6 * p.diffusion);
            light += snow * (0.75 + 0.35 * g) * smoothstep(-6.0, 1.0, dx) * (1.0 - smoothstep(250.0, 300.0, dx));
    }
    // fine curling fibres of spray off where it leaves, from along its way round to straight up, drifting slowly out
    // (measured at their own reach: the summit's SPRAY_REACH px)
    float sprayScale = p.reach / SPRAY_REACH;
    float r = length(vec2(X, Y)) / sprayScale;
    float sdx = X / sprayScale, sdy = Y / sprayScale;
    if (r < SPRAY_REACH * 4.0 && p.spray > 0.0) {
        float ang = atan(-sdy, sdx);                                  // 0 along its way, π/2 up from it
        float curl = 0.35 * (loopNoise(vec2(r / 20.0 - 0.25 * clock, ang * 3.0 + 50.0 + 13.0 * p.seed), 900.0) - 0.5) * smoothstep(4.0, 30.0, r);
        float fibre = smoothstep(0.6, 0.9, loopNoise(vec2(r / 16.0 - 0.25 * clock, (ang + curl) * 26.0 + 7.0 * p.seed), 900.0));
        float fan = smoothstep(-0.2, 0.2, ang) * (1.0 - smoothstep(1.3, 1.9, ang)) * (0.5 + 0.5 * (1.0 - smoothstep(0.5, 1.3, ang)));
        float grain = loopNoise(vec2(c.x / 0.75 - clock, c.y / 0.75), 4800.0);
        light += fibre * fan * exp(-r / SPRAY_REACH) * smoothstep(1.5, 7.0, r) * (0.6 + 0.8 * grain) * SPRAY_GAIN * p.spray;
    }
    // a burst: a soft glow where it leaves the ridge (the shoulders have one in the concept; the summit not)
    light += p.burst * (0.5 * exp(-r * r / (2.0 * 4.0 * 4.0)) + 0.2 * exp(-r / 12.0));
    return light * p.gain;
}

/// Light that can only brighten, never past white (screen).
vec3 screen(vec3 col, vec3 light) { return 1.0 - (1.0 - col) * (1.0 - saturate(light)); }

vec3 stormColor(sampler2D chroma, vec2 grid, vec2 tile, vec2 local, float blue) {
    vec2 size = vec2(textureSize(chroma, 0));
    vec2 tileSize = size / vec2(2.0 * grid.x, grid.y);
    vec2 pixel = clamp(local * tileSize, vec2(0.5), tileSize - 0.5);
    vec2 red = (tile * tileSize + pixel) / size;
    return blue * vec3(textureLod(chroma, red, 0.0).r, textureLod(chroma, red + vec2(0.5, 0.0), 0.0).r, 1.0);
}

/// Full-resolution flake detail comes from the blue plane. The companion recovers the rendered color.
// The atlas and chroma reads follow early returns that differ pixel by pixel, so they read level 0 (textureLod): the
// planes have that level alone (glTexStorage2D with 1), so it is the image Metal's `s` samples.
vec3 blenderStorm(sampler2D atlas, sampler2D chroma, KailashU u, vec2 canvas, float t) {
    vec2 local = (canvas - vec2(30.0, 0.0)) / vec2(964.0, 1072.0);
    if (any(lessThanEqual(local, vec2(0.0))) || any(greaterThanEqual(local, vec2(1.0)))) return vec3(0.0);

    vec2 grid = vec2(u.stormColumns, u.stormRows);
    uint columns = uint(u.stormColumns), last = uint(u.stormFrames) - 1u;
    // the tiles as a fraction of the atlas: textureSize, so an atlas scaled down to fit the GPU (whole tiles each)
    // samples the same
    vec2 tileSize = vec2(textureSize(atlas, 0)) / grid;
    vec2 pixel = clamp(local * tileSize, vec2(0.5), tileSize - 0.5);
    float frame = min(t * u.stormFPS, float(last));
    uint a = uint(frame), b = min(a + 1u, last);
    vec2 atlasSize = tileSize * grid;
    vec2 tileA = vec2(float(a % columns), float(a / columns)), tileB = vec2(float(b % columns), float(b / columns));
    float v0 = textureLod(atlas, (tileA * tileSize + pixel) / atlasSize, 0.0).r;
    float v1 = textureLod(atlas, (tileB * tileSize + pixel) / atlasSize, 0.0).r;
    float blue = mix(v0 * v0, v1 * v1, fract(frame));
    if (blue == 0.0) return vec3(0.0);
    float side = smoothstep(0.0, 0.10, min(local.x, 1.0 - local.x));
    float fade = side * smoothstep(0.0, 0.22, 1.0 - local.y);
    if (u.stormChroma == 0.0) {
        // Older offline bakes have only the blue plane.
        vec3 color = mix(vec3(0.11, 0.31, 1), vec3(0.48, 0.70, 1), smoothstep(0.08, 0.42, blue * fade));
        return color * blue * fade;
    }
    return mix(stormColor(chroma, grid, tileA, local, v0 * v0), stormColor(chroma, grid, tileB, local, v1 * v1),
               fract(frame)) * fade;
}

vec3 scatterLight(vec3 col, vec3 light) {
    vec3 display = saturate(col);
    vec3 linear = mix(display / 12.92, pow((display + 0.055) / 1.055, vec3(2.4)), vec3(greaterThan(display, vec3(0.04045))));
    vec3 lit = screen(linear, light);
    return mix(lit * 12.92, 1.055 * pow(lit, vec3(1.0 / 2.4)) - 0.055, vec3(greaterThan(lit, vec3(0.0031308))));
}

// Integral of a smooth change in wind speed. When a gust eases, the snow keeps the distance it traveled.
float windTravel(float t, float start, float end) {
    float u = saturate((t - start) / (end - start));
    return (end - start) * u * u * u * (1.0 - 0.5 * u) + max(0.0, t - end);
}

float driftingFlakes(vec2 p, float t, vec2 flow, vec2 velocity, float push,
                     float spacing, float scale, float seed) {
    float a = p.y / 126.0 - 0.89 * t + seed;
    float b = (p.x + 0.21 * p.y) / 91.0 + 0.63 * t + 1.97 * seed;
    vec2 curl = vec2(34.0 * sin(a) + 13.0 * sin(b * 1.69), 26.0 * sin(b) + 10.0 * cos(a * 1.62));
    vec2 carried = p - flow + curl;
    vec2 q = carried / spacing;
    vec2 cell = floor(q);
    float h = hash(cell + seed);
    float k = hash(cell + seed + 31.0);
    vec2 offset = 0.22 + 0.56 * vec2(hash(cell + seed + 11.0), hash(cell + seed + 71.0));
    vec2 d = (fract(q) - offset) * spacing;
    float patchy = noise(carried / vec2(142, 105) + seed);          // Metal's `patch` (a word GLSL keeps)
    float visible = smoothstep(0.69 - 0.24 * patchy - 0.19 * push, 0.92 - 0.18 * patchy, h);
    vec2 flutter = vec2(13.0 * cos(a) - 5.0 * cos(b * 1.69), 12.0 * cos(b) + 7.0 * sin(a * 1.62));
    vec2 direction = velocity + flutter;
    float rotation = atan(direction.y, direction.x) + 0.32 * sin(b + h * 6.0);
    vec2 along = vec2(cos(rotation), sin(rotation));
    vec2 across = vec2(-along.y, along.x);
    float radius = scale * mix(0.30, 1.08, k * k);
    vec2 size = vec2(radius * (1.22 + 1.14 * smoothstep(8.0, 76.0, length(direction))), radius);
    vec2 flake = vec2(dot(d, along), dot(d, across)) / size;
    float glint = 0.46 + 0.54 * pow(0.5 + 0.5 * sin(t * (1.7 + 2.3 * k) + h * 12.0), 4.0);   // Metal's `reflect`
    return exp(-0.52 * length_squared(flake)) * visible * glint * mix(0.56, 1.0, k);
}

struct SnowWind {
    float push;
    float swept;
};

SnowWind stormWind(float t, float phraseIndex) {
    // The returning drum lands 4.16 s after the first "Shiva" in both recorded patterns.
    const float starts[4] = float[4](-6.84, -4.85, 4.16, 4.76);
    const float crests[4] = float[4](-5.45, 0.85, 5.01, 6.67);
    const float eases[4] = float[4](-4.65, 1.85, 7.08, 7.08);
    const float rests[4] = float[4](-2.75, 3.05, 10.25, 10.25);
    const float gains[4] = float[4](0.19, 0.60, 0.36, 0.64);
    SnowWind wind = SnowWind(0.0, 0.0);
    for (int i = 0; i < 4; ++i) {
        wind.push += gains[i] * (smoothstep(starts[i], crests[i], t) - smoothstep(eases[i], rests[i], t));
        float travel = windTravel(t, starts[i], crests[i]) - windTravel(t, eases[i], rests[i]);
        float cycle = 0.5 * (eases[i] + rests[i] - starts[i] - crests[i]);
        wind.swept += gains[i] * (travel + phraseIndex * cycle);
    }
    return wind;
}

struct AirborneSnow {
    float flakes;
    float pockets;
};

// Two distant currents run throughout the session. A gust lifts them as it speeds up their drift.
AirborneSnow backgroundSnow(vec2 c, float time, SnowWind wind, float coveredLight) {
    const vec2 driftA = vec2(19, 17), liftA = vec2(41, -51);
    const vec2 driftB = vec2(-16, 14), liftB = vec2(-32, -37);
    vec2 flowA = driftA * time + liftA * wind.swept;
    vec2 flowB = driftB * time + liftB * wind.swept;
    vec2 a = c - flowA, b = c - flowB;
    float pockets = 0.55 * noise(vec2(a.x / 114.0, (a.y + 0.34 * a.x) / 53.0) + 6.2)
        + 0.45 * noise(vec2(b.x / 147.0, (b.y - 0.25 * b.x) / 69.0) + 13.5);
    float away = min(abs(c.y - (SUMMIT.y + 83.0)), 680.0);          // Metal's `distance`
    float ridge = exp(-away / 226.0);
    float density = 0.63 + 0.37 * ridge + 0.42 * smoothstep(0.007, 0.095, coveredLight);
    float light = 0.34 * driftingFlakes(c, time, flowA, driftA + liftA * wind.push, wind.push, 10.0, 0.77, 2.4)
        + 0.61 * driftingFlakes(c, time, flowB, driftB + liftB * wind.push, wind.push, 16.0, 1.12, 11.8);
    return AirborneSnow(light * density * mix(0.64, 1.0, wind.push) * mix(0.75, 1.18, pockets), pockets);
}

// One current drifts in front of the painting. More grains catch the wind over the two near ranges.
float foregroundSnow(vec2 c, float time, SnowWind wind, float mountainCover, float ridges) {
    const vec2 drift = vec2(26, 13), lift = vec2(22, -34);
    vec2 flow = drift * time + lift * wind.swept;
    float settles = 1.0 - smoothstep(SUMMIT.y + 240.0, SUMMIT.y + 570.0, c.y);
    float flakes = driftingFlakes(c, time, flow, drift + lift * wind.push, 0.65 * wind.push * ridges,
                                  34.0, mix(1.02, 1.35, ridges), 22.1);
    float loose = settles * (0.16 + 0.09 * wind.push) * (1.0 - 0.52 * mountainCover);
    float overRidges = ridges * (0.025 + 0.23 * wind.push);
    return flakes * (loose + overRidges);
}

// The sheltered current moves mostly across the valley, with loose powder between the flakes.
float valleySnow(vec2 c, float time, SnowWind wind) {
    const vec2 drift = vec2(33, 4), gusting = vec2(38, -7);          // Metal's `gust` (here the function's)
    vec2 flow = drift * time + gusting * wind.swept;
    vec2 p = c - flow;
    float pockets = 0.72 * noise(p / vec2(133, 33) + 5.4)
        + 0.28 * noise(p / vec2(60, 24) + 18.1);
    float powder = smoothstep(0.32, 0.84, pockets) * (0.016 + 0.12 * wind.push);
    float flakes = driftingFlakes(c, time, flow, drift + gusting * wind.push, wind.push, 21.0, 0.84, 34.8);
    return powder + flakes * (0.09 + 0.23 * wind.push);
}

float starPoint(float distanceSquared, float radius) {
    float d = distanceSquared / (radius * radius);
    return 0.83 * exp(-0.5 * d) + 0.17 * exp(-0.065 * d);
}

// A handful of distant stars sit among the painted highlights. Each twinkles at its own pace.
const int SHIVA_RIM_STAR_COUNT = 8;
const vec2 SHIVA_RIM_STARS[SHIVA_RIM_STAR_COUNT] = vec2[SHIVA_RIM_STAR_COUNT](
    vec2(306, 508), vec2(687, 413), vec2(415, 360), vec2(385, 327),
    vec2(611, 280), vec2(406, 223), vec2(592, 232), vec2(495, 115)
);
// SHIVA_EYE_STAR (KailashConstants.glsl)

float shivaRimStarlight(vec2 c, float time, float pockets) {
    float light = 0.0;
    for (int i = 0; i < SHIVA_RIM_STAR_COUNT; ++i) {
        float distanceSquared = length_squared(c - SHIVA_RIM_STARS[i]);
        if (distanceSquared > 121.0) continue;
        float seed = 1.7 + 13.37 * float(i);
        float twinkle = noise(vec2(seed + time * (0.46 + 0.065 * float(i)), seed));
        float shine = smoothstep(0.43, 0.87, twinkle) * mix(0.42, 1.0, pockets);
        light += starPoint(distanceSquared, 0.74 + 0.24 * hash(vec2(seed))) * shine;
    }
    return light;
}

// (kailashFragment: kailashFragment.frag)

// ---- A bloom over the whole picture (user: "you can't just apply a bloom filter or something?"): whatever is bright
// glows softly, blurred, as the concept's snow does: the snow on every peak, the snow blowing off Kailash, his tilak.
// KailashRenderer draws the picture apart, takes its bright light at a quarter of its size (bloomBright), blurs it
// there and again at an eighth (bloomBlur, both ways), and lays both back over it (bloomCompose): the light under the
// glow a little softened, the glow screened over it. Kept in display values, as the picture is.
// BLOOM_THRESHOLD, BLOOM_KNEE (KailashConstants.glsl): light from 0.4 begins to glow, fully from 0.75
// BLOOM_NEAR, BLOOM_FAR (KailashConstants.glsl): the close glow (σ ≈ 12 px) and the wide (σ ≈ 32 px)
// BLOOM_GAIN, BLOOM_DIM (KailashConstants.glsl): how much it glows; how much the light under it softens

// Must match KailashRenderer.kt's bloom uniforms (each set by name: "b.texel", …).
struct BloomU {
    vec2 texel;                 // 1 / the target's size (px → uv)
    vec2 step;                  // one source px (uv), along the blur's way for bloomBlur
    float threshold;            // bloomBright: 0 its bright light (from BLOOM_THRESHOLD), −1 all of it (a smaller copy)
    float sigma;                // bloomBlur: its width, in source px
    float bottomShade;
};

// (bloomBright, bloomBlur, bloomCompose: their .frag files)
