#version 300 es
// Kailash.metal's kailashFragment, in GLSL ES 3.00 (Kailash.glsl says how the port follows Metal). It draws into the
// renderer's offscreen picture, whose first row is its top: gl_FragCoord is Metal's position as it is.
precision highp float;
precision highp int;
#include "Kailash.glsl"

uniform KailashU u;
uniform sampler2D sky;
uniform sampler2D shiva;
uniform sampler2D stars;
uniform sampler2D mountain;
uniform sampler2D mist;
uniform sampler2D halo;
uniform sampler2D shiva2;
uniform sampler2D shiva3;
uniform sampler2D snowRidges;
uniform sampler2D stormPass;
uniform sampler2D stormChroma;

out vec4 fragColor;

void main() {
    vec2 sp = gl_FragCoord.xy;
    vec2 c = (sp - vec2(u.ox, u.oy)) / u.s;                  // canvas px: nothing zooms, Kailash never moves
    vec2 uv = c / CANVAS;

    bool revealing = u.crownFeather > 0.0;
    vec2 crown = vec2(u.crownX * u.w, u.crownY * u.h);
    float terrain = revealing
        ? 1.0 - smoothstep(u.crownRadius - u.crownFeather, u.crownRadius, distance(sp, crown) / u.h)
        : 1.0;
    float coverage = max(terrain, u.skyVisibility);
    if (coverage == 0.0) {
        fragColor = vec4(0.0);
        return;
    }

    // The first updraft reaches the shoulders. The second reveals the figure, which clears as the snow falls.
    float t = u.stormAtlasTime - u.stormLeadIn;
    float height = SUMMIT.y - c.y;
    float snowAmount = u.stormAmount * u.skyVisibility;
    // in over its first seconds, and out over the clip's last 0.7 s
    float atlasBlend = smoothstep(0.0, 3.15, u.stormAtlasTime)
        * (1.0 - smoothstep(u.stormLength - 0.72, u.stormLength - 0.04, u.stormAtlasTime));
    bool playPass = snowAmount > 0.0 && atlasBlend > 0.0 && u.stormFrames > 0.0;
    vec3 stormLight = playPass ? blenderStorm(stormPass, stormChroma, u, c, u.stormAtlasTime) * atlasBlend : vec3(0.0);
    float crossingLight = stormLight.b;
    // TODO: [perf] stormWind (4 gusts × 2 smoothsteps and 2 windTravels), atlasBlend and snowBed depend on uniforms
    // alone, yet every one of the ~2.6 M pixels works them out again each frame, on the start screen too (shiva 0).
    // Work them out once a frame in KailashRenderer.encode (a port of stormWind beside ShivaGusts.reach) and pass
    // u.windPush, u.windSwept and u.atlasBlend; the image is the same to float rounding. Do it in Kailash.metal and
    // KailashRenderer.swift as well, so the two stay function for function.
    SnowWind wind = stormWind(t, u.stormPhraseIndex);
    // Live flakes follow the recording clock and stay visible when the baked gust loops.
    float snowBed = mix(0.75, 1.0, saturate(wind.push));
    // (GLSL takes no structs in a ?:)
    AirborneSnow airborne = AirborneSnow(0.0, 0.0);
    if (snowAmount > 0.0) airborne = backgroundSnow(c, u.stormTime, wind, crossingLight);
    float pockets = smoothstep(0.25, 0.69, airborne.pockets);
    float delay = mix(0.45, -0.32, pockets);
    float lowGust = smoothstep(0.32, 2.26, t - delay - max(0.0, height - 70.0) / 435.0)
        * (1.0 - 0.79 * smoothstep(2.48, 4.61, t));
    float highGust = smoothstep(4.65, 6.20, t - delay - max(0.0, height - 95.0) / 705.0);
    float shoulders = 1.0 - smoothstep(180.0, 302.0, height);
    float caughtSnow = smoothstep(0.008, 0.067, crossingLight);
    // The upper outline clears first, with patches of lit snow carrying the lower silhouette a little longer.
    float fallDelay = clamp((142.0 - height) / 480.0, -0.41, 0.37) + 0.34 * (pockets - 0.5) + 0.22 * caughtSnow;
    float fullReveal = highGust * (1.0 - smoothstep(7.65, 10.90, t - fallDelay));
    float firstReveal = lowGust * (1.0 - highGust);
    float accumulation = max(firstReveal * shoulders * 0.67, fullReveal) * u.stormAmount;
    float skyLight = max(firstReveal * 0.45, fullReveal) * u.stormAmount;
    float remembered = mix(SHIVA_REST, SHIVA_KEPT, u.aware);
    float rest = mix(SHIVA_REST, remembered, 1.0 - u.stormAmount + accumulation);
    float there = mix(rest, 1.0, accumulation * mix(mix(0.46, 0.57, highGust), 1.0,
                                                    max(pockets, 0.58 * caughtSnow))) * u.shiva;
    const vec3 flakeColor = vec3(0.42, 0.59, 0.81);
    vec3 col = texture(sky, uv).rgb * (1.0 + skyLight * vec3(0.15, 0.26, 0.42)) * u.skyVisibility;

    // At rest the painted stars twinkle softly. During the storm their brighter glints come from Blender.
    vec3 starlight = vec3(0.0);
    vec4 st = texture(stars, uv);
    if (st.a > 0.0) {
        float pace = 0.15 + 0.35 * fract(st.a * 7.13);
        float n = 0.75 * noise(vec2(u.clock * pace, st.a * 211.0))
            + 0.25 * noise(vec2(u.clock * pace * 2.3, st.a * 97.0));
        float blend = playPass ? smoothstep(0.0, 0.65, t) * atlasBlend * u.stormAmount : 0.0;
        starlight = st.rgb * mix(0.08 + 3.2 * n * n, 0.80 + 0.6 * skyLight, blend) * u.starVisibility;
    }

    // ---- Shiva, as much as he is there now, through the user's frames: not there (0), faint (1), clearer (2), full (3);
    // each what he does to the sky (rgb his light, alpha how much of it he hides), so mixing two mixes the paintings
    {
        float stage = 3.0 * there;
        vec4 faint = texture(shiva, uv), clearer = texture(shiva2, uv), full = texture(shiva3, uv);
        vec4 sv = stage < 1.0 ? faint * stage : (stage < 2.0 ? mix(faint, clearer, stage - 1.0) : mix(clearer, full, stage - 2.0));
        float rimLight = 1.0 + 0.12 * skyLight + 0.64 * min(crossingLight, 0.28);
        col = col * (1.0 - 0.67 * sv.a) + sv.rgb * rimLight * u.skyVisibility;
        col += starlight * (1.0 - 0.24 * sv.a);

        // Moving flakes pick up the moonlight where they cross the fine painted edges.
        float exposure = accumulation * u.shiva * u.skyVisibility;
        if (exposure > 0.002 && (full.b > 0.02 || airborne.flakes > 0.018)) {
            float broad = textureLod(shiva3, uv, 4.0).b;
            float detail = clamp(full.b - broad, 0.0, 0.11);
            float awayFromTilak = 1.0 - (1.0 - smoothstep(24.0, 65.0, abs(c.x - 512.0)))
                * (1.0 - smoothstep(14.0, 37.0, abs(c.y - 228.0)));
            float reflected = mix(0.15, 1.30, pockets) + 0.32 * caughtSnow;
            vec2 blown = vec2(mix(-16.0, 21.0, pockets), mix(4.0, -17.0, wind.push));
            float carried = textureLod(shiva3, uv - blown / CANVAS, 2.5).b;
            float rim = smoothstep(0.003, 0.065, detail);
            float grains = airborne.flakes * max(rim, 0.56 * smoothstep(0.040, 0.14, carried));
            col += vec3(0.38, 0.64, 1.0) * (detail * reflected + 0.43 * grains) * exposure * awayFromTilak;
        }

        if (exposure > 0.002 && c.x > 290.0 && c.x < 705.0 && c.y > 100.0 && c.y < 524.0) {
            float rimStars = shivaRimStarlight(c, u.stormTime, pockets);
            float eyeGather = smoothstep(5.94, 7.18, t) * (1.0 - smoothstep(7.38, 9.48, t));
            float eyeDistance = length_squared(c - SHIVA_EYE_STAR);
            float eye = eyeDistance < 100.0 && eyeGather > 0.0 ? starPoint(eyeDistance, 0.84) * eyeGather : 0.0;
            col += vec3(0.66, 0.80, 1.0) * (0.37 * rimStars + 0.24 * eye) * exposure;
        }
    }

    vec3 snowLight = stormLight * (0.95 * snowAmount);
    if (snowLight.b > 0.00001) col = scatterLight(col, snowLight);
    col = screen(col, flakeColor * airborne.flakes * snowAmount * snowBed);

    // the start screen's gust: rising over ~1 s, easing away over the next few
    float swell = u.shiva == 0.0 && u.gustAge >= 0.0
        ? smoothstep(0.0, 0.9, u.gustAge) * (1.0 - smoothstep(1.8, 4.5, u.gustAge)) : 0.0;

    // ---- A blue aura over Kailash's top: the night lit by its snow, smooth, brightest just above the summit, wider than
    // tall, fading upward (behind the mountain)
    {
        vec2 at = (c - SUMMIT - vec2(-10, -45)) / vec2(1.7, 1.0);
        col = screen(col, SCATTER_FAR * AURA_GAIN * exp(-length(at) / AURA_REACH) * terrain);
    }

    // ---- Kailash and its ranges in front, its glow close about its summit
    vec4 m = texture(mountain, uv);
    float nearTip = exp(-length_squared(c - SUMMIT) / (2.0 * 4.0 * 4.0));
    float mountainLight = m.a + (1.0 - m.a) * mix(SUMMIT_GLOW_FAR, 0.45, nearTip);
    col = col * (1.0 - m.a * terrain) + m.rgb * mountainLight * terrain;

    // Part of the storm is between the viewer and the slopes.
    if (snowLight.b > 0.0001 && m.a > 0.01 && terrain > 0.0) {
        float clearAbove = 1.0 - textureLod(mountain, uv - vec2(0, 35) / CANVAS, 0.0).a;
        col = scatterLight(col, snowLight * (m.a * terrain * (0.36 + 0.26 * clearAbove)));
    }

    // ---- Snow blowing about Kailash's top, not away: a rim of it hugging the outline and a faint glow beyond, its
    // thickness swirling slowly in place (two patterns turning on their own circles; their periods divide the hour)
    {
        vec4 hl = texture(halo, uv);
        float ripple = 4.0 * terrain * (1.0 - terrain);
        col = screen(col, hl.g * (SNOW_LIGHT * LINES_GAIN * terrain + vec3(0.10, 0.052, 0.027) * ripple));
        if (hl.r > 0.002) {
            // a soft cloud of snow, thicker and thinner in big soft shapes, shifting slowly back and forth on their own
            // circles (their periods divide the hour); no streaks, no grain
            float turn = 2.0 * M_PI_F * u.clock;
            float big = noise(c / 70.0 + vec2(12.0 * sin(turn / 60.0), 9.0 * cos(turn / 60.0)) / 70.0);
            float soft = noise(c / 35.0 + vec2(-8.0 * cos(turn / 40.0), 7.0 * sin(turn / 40.0)) / 35.0 + 31.0);
            float snowy = 0.55 + 0.9 * (0.65 * big + 0.35 * soft - 0.5);
            vec3 cloudLight = mix(SCATTER_FAR, SCATTER_NEAR, pow(saturate((hl.r - 0.07) / 0.78), 0.8));
            col = screen(col, cloudLight * SCATTER_GAIN * hl.r * snowy * terrain);
            // a few specks of snow rising from it: many close to the mountain, some in the middle, very few high up (user:
            // "as if some particles rise high but very few, some in the mid range, some up close to the mountain"). Each
            // lives in its own cell, rising slowly and drifting a little right, swaying side to side, and is there only
            // where the cloud at its place is thick enough for it: they thin out as they rise, fading in and out, never
            // popping or twinkling. (Cell indices wrap with the hour, so the flow loops without a jump.)
            vec2 flow = vec2(c.x - SPECK_DRIFT * u.clock, c.y + SPECK_RISE * u.clock);
            vec2 cell = floor(flow / SPECK_CELL);
            vec2 loop = vec2(SPECK_DRIFT, SPECK_RISE) * 3600.0 / SPECK_CELL;
            vec2 id = cell - loop * floor(cell / loop);
            float h1 = hash(id + 0.5), h2 = hash(id + 17.3), h3 = hash(id + 41.7), h4 = hash(id + 73.1);
            vec2 home = (cell + 0.25 + 0.5 * vec2(h1, h2)) * SPECK_CELL;
            const float periods[4] = float[4](8.0, 10.0, 12.0, 15.0);
            float sway = 1.5 * sin(2.0 * M_PI_F * (u.clock / periods[int(h4 * 3.999)] + h1));
            vec2 apart = flow - home - vec2(sway, 0.0);
            vec2 now = home + vec2(sway + SPECK_DRIFT * u.clock, -SPECK_RISE * u.clock);
            float thick = textureLod(halo, now / CANVAS, 0.0).r;
            float there = smoothstep(0.0, 0.12, SPECK_DENSITY * pow(thick, 0.7) - h3);
            vec3 speckLight = mix(SCATTER_FAR, SCATTER_NEAR, pow(saturate((thick - 0.07) / 0.78), 0.8));
            col = screen(col, speckLight * SPECK_GAIN * there * (0.35 + 0.65 * h4) * exp(-dot(apart, apart) / (2.0 * 0.45 * 0.45)) * terrain);
        }
        if (hl.b > 0.002) {
            vec2 q = c / 20.0;
            float turn = 2.0 * M_PI_F * u.clock;
            float swirl = 0.6 * noise(q + 5.0 * vec2(sin(turn / 80.0), cos(turn / 80.0)))
                        + 0.4 * noise(q * 2.2 + 4.0 * vec2(cos(turn / 48.0), -sin(turn / 48.0)) + 17.0);
            col = screen(col, SNOW_LIGHT * HALO_EDGE * hl.b * mix(0.75, 1.15, swirl) * terrain);
        }
        // the start screen's wave of moonlight, passing down over the snow (fainter as it spreads)
        if (u.shiva == 0.0 && u.gustReach > -0.2 && u.gustReach < 0.8) {
            float x = (distance(c, SUMMIT) / CANVAS.y - u.gustReach) / GUST_WIDTH;
            float band = exp(-x * x) * smoothstep(0.02, 0.12, u.gustReach) * (1.0 - 0.5 * smoothstep(0.12, 0.35, u.gustReach));
            if (band > 0.002) {
                // only on the mountain (the snowy edges' glow reaches out over the sky, and lit it hazes the night), and
                // little on the snow already near white: lit further, the bloom haloes it (a haze about the summit)
                float lum = dot(m.rgb, vec3(0.3, 0.5, 0.2));
                float snow = smoothstep(0.2, 0.6, lum) * (1.0 - 0.6 * smoothstep(0.6, 0.9, lum));
                col = screen(col, SNOW_LIGHT * GUST_GAIN * band * (snow + 0.8 * hl.g + 0.6 * hl.b * m.a) * terrain);
            }
        }
    }

    // Setup keeps a little summit drift, gusting now and then. During the chant the moving storm supplies the gusts.
    if (u.shiva == 0.0) {
        for (int i = 0; i < PLUME_COUNT; i++) {
            col = screen(col, SNOW_LIGHT * plume(c, PLUMES[i], u.clock) * (1.0 + GUST_PLUME * swell) * terrain);
        }
    }

    // ---- The mist drifting slowly rightward over the ranges, light laid over them
    float drift = MIST_SIZE.x * MIST_WRAPS / 3600.0 * u.clock;
    vec4 v = sampleSideways(mist, vec2((c.x - drift) / MIST_SIZE.x, (c.y - MIST_TOP) / MIST_SIZE.y));
    col = screen(col, v.rgb * v.a * MIST_GAIN * terrain);
    if (snowAmount > 0.0 && c.y < SUMMIT.y + 570.0) {
        vec2 masks = c.y > SUMMIT.y ? textureLod(snowRidges, uv, 0.0).rg * terrain : vec2(0.0);
        float near = foregroundSnow(c, u.stormTime, wind, m.a * terrain, masks.r);
        float inValley = masks.g > 0.0 ? masks.g * valleySnow(c, u.stormTime, wind) : 0.0;
        col = screen(col, flakeColor * (near + inValley) * snowAmount * snowBed);
    }

    fragColor = vec4(col + (hash(sp) - 0.5) / 255.0 * coverage, coverage);
}
