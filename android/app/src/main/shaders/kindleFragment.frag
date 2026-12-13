#version 300 es
// Kindle.metal's kindleFragment, in GLSL ES 3.00 (Kindle.glsl says how the port follows Metal).
precision highp float;
precision highp int;
#include "Kindle.glsl"

uniform KindleU u;
uniform TextU text;
uniform sampler2D map;
uniform sampler2D marks;
uniform sampler2D atlas;
uniform sampler2D layer[5];
uniform sampler2D rest;

out vec4 fragColor;

void main() {
    // Metal's position is from the drawable's top left, GL's from its bottom left: the port's one flip
    vec2 sp = vec2(gl_FragCoord.x, u.h - gl_FragCoord.y);
    float t = u.clock, e = u.energy;
    vec2 p = (sp - vec2(u.ox, u.oy)) / u.s;                  // image px: the painting never zooms, the stone never moves
    // a soft fall into black toward the screen's corners (a little toward its edges): the painting has no edge, the
    // phone's own black frame takes it on; never on the words
    vec2 qv = (sp / vec2(u.w, u.h) - 0.5) * 2.0;
    float vignette = 1.0 - 0.9 * smoothstep(0.7, 1.45, length(qv * vec2(1.0, 0.92)));
    // stillness, to spare power: in the darkness only the linga's golden rim, glowing softly on each "Aum", and the
    // words; nothing else is worked out at all
    vec3 rimStill = u.quiet > 0.001 ? sampleS(rest, p / vec2(u.iw, u.ih)).rgb * u.quietRim * vignette : vec3(0.0);
    if (u.quiet >= 0.999) {
        vec3 col = mantra(rimStill, sp, text, atlas) * (1.0 - 0.92 * u.dim);
        fragColor = vec4(toSRGB(softclip(col)) + (hash(sp) - 0.5) / 255.0, 1.0);
        return;
    }
    float BEAM_X = u.impactX, BEAM_TOP = u.impactY;
    float rH = length(p - HEART);
    vec2 still = p;                                          // where each layer's glimmer is measured from

    // the clouds drift and swirl, slowly; never the stone, and the beam stays straight
    vec2 drift = vec2(noise(p / 190.0 + vec2(t * 0.08, 7.1)), noise(p / 190.0 + vec2(3.3, t * 0.07)))
               + 0.5 * vec2(noise(p / 80.0 + vec2(-t * 0.13, 1.7)), noise(p / 80.0 + vec2(5.2, -t * 0.11)))
               - 0.75;
    drift.x *= 1.0 - exp(-sq((p.x - BEAM_X) / 40.0));
    p += 28.0 * smoothstep(70.0, 260.0, rH) * drift;
    // how near the stone this is, softly (its outline blurred ~10 px): the rim of its aura just outside the edge
    float near = sampleSoft(marks, still / vec2(u.iw, u.ih), 3.5).r;
    float rim = smoothstep(0.02, 0.3, near) * (1.0 - smoothstep(0.4, 0.65, near));
    // about the charged stone its light wavers, like warm air rising; never the stone's own outline
    float quiver = (1.0 - smoothstep(0.04, 0.4, near)) * (1.0 - smoothstep(200.0, 380.0, rH)) * (0.5 + 0.5 * u.charge);
    if (quiver > 0.0)
        p += 3.0 * quiver * vec2(noise(still / vec2(18, 30) + vec2(3.0, e * 0.55)) - 0.5,
                                 noise(still / vec2(24, 36) + vec2(7.0, e * 0.45)) - 0.5);
    // when the drop has struck, one soft pulse runs slowly out from the point of impact through the aura's light, a
    // little uneven, broadening and fading like a ring spreading on water: the light bent a little and lifted where it
    // passes; never the stone's own outline
    float struck = u.fall >= u.fallTime ? u.fall - u.fallTime : -1.0;     // seconds since the drop struck
    float ringing = 0.0;
    if (struck >= 0.0 && struck < 3.5) {
        vec2 fromEntry = still - vec2(BEAM_X, BEAM_TOP + 6.0);
        float d = length(fromEntry);
        vec2 outward = fromEntry / max(d, 0.001);
        float uneven = 10.0 * (noise(outward * 2.5 + vec2(1.3, 4.0)) - 0.5);   // never quite a circle
        float a = struck - 0.03;
        float x = (d + uneven - 95.0 * a - 6.0) / (12.0 + 16.0 * a);             // across the ring
        float fade = smoothstep(0.0, 0.12, a) * exp(-a / 1.1) / (1.0 + d / 220.0) * (1.0 - smoothstep(2.5, 3.5, struck));
        ringing = fade * exp(-x * x);
        p -= 5.0 * fade * x * exp(-x * x) * outward * (1.0 - smoothstep(0.04, 0.4, near));
    }
    vec2 uv = p / vec2(u.iw, u.ih);

    vec3 m = sampleS(map, uv).rgb;                           // each layer's turn: down, disk, universe
    vec3 mk = sampleS(marks, uv).rgb;
    float stone = mk.r, starID = mk.g, starAmount = mk.b;
    float turn4 = m.b;                                       // the universe's turn: out from the foot along the filaments
    float P = u.progress, build = u.entering;
    float dx = p.x - BEAM_X;
    float open = smoothstep(0.6, 1.1, P);

    // the drop of light: out of the darkness it falls down the beam, gathering speed, a drop of water filled with light,
    // and lands on the stone exactly as "Aum" sounds. Behind it a fine thread of its light, straight where it has just
    // passed, wavers and curls as it fades, spreading like a wisp of light in water; the oldest light fades first, so
    // it fades from the top down, into the stone. Frame 1's painted beam lights about the drop as it passes and fades
    // with the trail. Where it lands it splashes, softly: its light runs out over the crown, a few tiny droplets are
    // thrown up and fall back, and a glint of light settles where it entered.
    float beamW = 0.0, strike = 0.0;
    vec3 streamLight = vec3(0.0);
    if (u.fall >= 0.0) {
        float top = u.dropTop, hang = u.hang, pull = u.pull, falling = u.fallTime - hang;   // its fall
        float x = saturate((u.fall - hang) / falling);
        float formed = smoothstep(0.0, max(hang, 0.06), u.fall);   // gathering out of the darkness
        float yDrop = mix(top, BEAM_TOP, dropAt(x, pull));
        float after = max(u.fall - u.fallTime, 0.0);              // seconds since it struck
        strike = u.fall >= u.fallTime ? smoothstep(0.0, 0.03, after) * exp(-after / 0.3) : 0.0;
        // TODO: [perf] Also require `after < 1.5` here (a uniform condition, so no divergence). Every pixel above the
        //  beam's foot has age >= after, trailLife is exactly 0 past TRAIL_END, head is 0 past 0.06 s and the sheet
        //  past 0.4 s, so from 1.5 s after the strike all this block adds is under 0.15·e^(−1.5/0.12) ≈ 6e-7, far below
        //  the dither. Yet for the remaining ~5 s of every drop's `fall` window (dropTime + 6, KindleLight.drop) it
        //  still runs 6 noise(), ~12 exp() and a pow() on every pixel of the upper half of the screen. Make the same
        //  change in Kindle.metal and compare the offline stills.
        if (p.y < BEAM_TOP + 40.0) {
            float f = saturate((p.y - top) / (BEAM_TOP - top));
            float age = max(u.fall - (hang + passedAt(f, pull) * falling), 0.0);   // since the drop passed here
            float dy = p.y - yDrop;                                     // + below it, ahead
            float along = smoothstep(top - 6.0, top + 40.0, p.y);
            float fadeIn = formed;
            // the thread wavers and curls as it ages, and spreads, its light thinning as it spreads
            float loose = smoothstep(0.0, 0.45, age) * (2.0 + 10.0 * age);
            float sway = loose * (1.4 * (noise(vec2(p.y / 55.0 + 2.0, t * 0.45)) - 0.5)
                                + 0.8 * (noise(vec2(p.y / 21.0 + 7.0, t * 0.8)) - 0.5));
            float tx = dx - sway;
            float spreadW = 1.0 + 2.5 * age;
            float trail = (0.55 * trailLife(age) + 0.15 * exp(-age / 0.12)) * (1.0 - smoothstep(-3.0, 3.0, dy))
                        * along * (1.0 - smoothstep(BEAM_TOP, BEAM_TOP + 30.0, p.y)) / spreadW;
            float strands = smoothstep(0.2, 0.85, 0.6 * noise(vec2(tx / (1.2 * spreadW), p.y / 90.0 - t * 3.4))
                                                + 0.4 * noise(vec2(tx / (1.6 * spreadW) + 5.0, p.y / 50.0 - t * 4.4)));
            float swell = noise(vec2(0.5, p.y / 170.0 - t * 1.15));
            float core = exp(-sq(tx / (0.9 * spreadW))) * (0.65 + 0.35 * strands)
                       + 0.25 * exp(-sq(tx / (2.0 * spreadW))) * strands;
            float grain = noise(vec2(tx / 3.0 + 9.0, p.y / 24.0 - t * 2.6));
            float glow = (0.1 * exp(-sq(tx / (4.0 * spreadW))) + 0.015 * exp(-sq(tx / 11.0))) * (0.7 + 0.6 * grain);
            // the drop itself: it gathers, swelling out of a point of light and sagging a little as it hangs, lets go
            // and falls ever faster, a bright skin of light about a softer heart, its motion over a frame streaked out
            // behind it the faster it falls; gone into the stone as it lands
            float head = fadeIn * (1.0 - smoothstep(0.0, 0.06, after));
            float speed = pull * pow(x, pull - 1.0) * (BEAM_TOP - top) / falling;   // image px a second
            float behind = 3.0 + speed / 60.0;
            float r = 1.9 * (0.35 + 0.65 * formed);                      // the drop's radius, image px
            float sag = hang > 0.0 ? 1.0 + 0.45 * smoothstep(0.5 * hang, hang, u.fall) * (1.0 - smoothstep(0.0, 0.25, x)) : 1.0;
            float ahead = max(dy, 0.0) / sag, back = min(dy, 0.0);
            float body = exp(-sq(dx / r) - sq(ahead / r)) * exp(back / behind);
            float skin = exp(-sq((length(vec2(dx, ahead + 0.25 * back)) - 0.75 * r) / (0.45 * r)));
            float dropGlow = exp(-sq(dx / 4.0) - sq(dy > 0.0 ? dy / 4.5 : dy / (1.4 * behind)));
            streamLight = (vec3(1.0, 0.6, 0.3) * 0.95 * core + vec3(1.0, 0.45, 0.19) * glow) * trail
                              * (0.8 + 0.3 * swell) * fadeIn
                        + (vec3(1.0, 0.66, 0.36) * (1.1 * body + 0.9 * skin) + vec3(1.0, 0.5, 0.22) * 0.35 * dropGlow)
                              * head;
            // where it lands its light runs out over the crown for a moment
            if (after > 0.0 && after < 0.4) {
                float crown = BEAM_TOP + 3.0 + dx * dx / 80.0;                // the crown's curve
                float sheet = exp(-sq(dx / (2.0 + 70.0 * after)) - sq((p.y - crown) / (1.6 + 4.0 * after)))
                            * smoothstep(0.0, 0.012, after) * exp(-after / 0.07);
                streamLight += vec3(1.0, 0.62, 0.32) * 0.9 * sheet;
            }
            float onPath = (dy <= 0.0 || after > 0.0) ? trailLife(age)              // and cast a little ahead
                                     : exp(-dy / 50.0) * (1.0 - smoothstep(60.0, 160.0, dy)) * head;
            beamW = 0.6 * onPath * fadeIn * along * (1.0 - smoothstep(BEAM_TOP - 10.0, BEAM_TOP + 30.0, p.y));
        }
        // and it splatters: particles of its light fly off the crown in every direction, as water does off the stone,
        // up and out in arcs, falling back, each streaked a little by its own motion; gone where it falls back on the
        // stone, or fading in the air beside it. Differently each recitation
        // TODO: [perf] Everything in this loop except `rel`, `along`, `dist2` and the exp depends only on u.seed,
        //  `after` and i: 5 hash(), cos, sin, domeAt and the kinematics, 16 times per pixel. The box covers nearly the
        //  whole screen width (the screen spans only about ±300 image px about the beam) and ~700 px of its height,
        //  for the first second after every strike. That is the heaviest the frame gets, and it comes right on "Aum".
        //  Work the 16 particles out once a frame instead, as a pure function in KindleLight (so a fixture can check it
        //  on both platforms): (was, at) as `uniform vec4 splat[SPLATTER]`, and (r, grain·fade·(1 − a/life)², 0 when
        //  not flying) as `uniform vec2 splatLook[SPLATTER]`. Also pass the particles' bounding box to replace this
        //  test. Same in Kindle.metal. The hashes would then run in CPU floats, so compare the stills.
        if (after > 0.0 && after < 1.0 && abs(dx) < 240.0 && p.y > BEAM_TOP - 90.0 && p.y < BEAM_TOP + 300.0) {
            float spray = 0.0;
            for (int i = 0; i < SPLATTER; i++) {
                float k = float(i) + 1.0;
                float h1 = hash(vec2(k * 7.31, u.seed * 3.7 + 1.0)), h2 = hash(vec2(k * 3.17 + 9.0, u.seed * 5.3));
                float h3 = hash(vec2(k * 5.93 + 2.0, u.seed * 2.1 + 7.0)), h4 = hash(vec2(k * 1.71, u.seed + 4.0));
                float side = h1 < 0.5 ? -1.0 : 1.0;
                float rise = mix(0.2, 1.3, h2);                         // elevation, radians
                float speed = mix(60.0, 220.0, h3 * h3);                // image px a second
                float life = mix(0.35, 0.85, h4);
                float a = after - 0.03 * h2;                            // not all in the same instant
                if (a <= 0.0 || a > life) continue;
                vec2 v0 = vec2(side * cos(rise), -sin(rise)) * speed;
                vec2 from = vec2(BEAM_X + side * 1.5, BEAM_TOP + 1.0);
                vec2 at = from + v0 * a + vec2(0.0, 0.5 * SPLASH_FALL * a * a);
                vec2 was = from + v0 * max(a - 0.022, 0.0) + vec2(0.0, 0.5 * SPLASH_FALL * sq(max(a - 0.022, 0.0)));
                if (at.y > domeAt(abs(at.x - BEAM_X)) - 0.5) continue;  // fallen back on the stone
                vec2 seg = at - was, rel = p - was;
                float along = saturate(dot(rel, seg) / max(dot(seg, seg), 0.001));
                float dist2 = length_squared(rel - seg * along);
                float r = mix(0.55, 1.15, h1 * h4);
                float grain = mix(0.7, 1.4, hash(vec2(k, 2.0)));
                spray += exp(-dist2 / sq(r)) * (0.4 + 0.6 * along) * grain * smoothstep(0.0, 0.02, a) * sq(1.0 - a / life);
            }
            streamLight += vec3(1.0, 0.64, 0.34) * 1.3 * spray;
        }
    }
    float beamPart = 1.0 - smoothstep(0.55, 0.66, m.r);
    float onBeam = beamPart * (1.0 - smoothstep(BEAM_TOP - 10.0, BEAM_TOP + 30.0, p.y));   // beside the dome, aura
    // the aura, fed by the drop's light: dim as it strikes, growing more intense as it takes in the trail, from where
    // it struck outward and around; then charged on through "Namah" and "Shivaya"
    float toEntry = length(p - vec2(BEAM_X, BEAM_TOP + 8.0));
    float spread = saturate(0.3 + 1.25 * u.fed - 0.6 * saturate(toEntry / 300.0));
    float halo = u.presence * build * (0.04 + 0.8 * u.charge) * spread * (1.0 - 0.4 * open);
    // from where the drop entered the stone wakes: its light runs down over it like water poured over it, from the
    // crown to its foot, catching on the rim as it runs; until it lands the stone is only faintly there
    float poured = u.fall >= 0.0 ? 0.0 : 1.0;
    float running = 0.0;
    if (struck >= 0.0) {
        // Metal's `front` (here Kindle.glsl's function's): how far from where it entered
        float pouring = 240.0 * (1.0 - exp(-struck / 0.55));
        poured = max(1.0 - smoothstep(pouring - 30.0, pouring + 60.0, toEntry), smoothstep(1.2, 2.5, struck));   // all of it, soon
        running = rim * exp(-sq((toEntry - pouring) / 18.0)) * exp(-struck / 0.9);
    }
    float woken = mix(0.3, 1.0, poured);
    // the aura's light lifted a little where each ripple of its reverberation passes
    float lifted = 1.0 + 0.5 * ringing * (1.0 - stone);             // Metal's `lift` (here Kindle.glsl's function's)
    float w0 = (u.presence * woken * (1.0 + 0.5 * u.charge * (1.0 - stone)) + 0.7 * u.presence * running) * lifted
             + 0.4 * u.presence * ringing * (1.0 - stone);
    float w1 = (beamW * beamPart + halo * (1.0 - onBeam) * woken) * lifted + 0.5 * strike * exp(-sq(toEntry / 26.0))
             + 0.3 * u.presence * ringing * (1.0 - onBeam);

    // the overflow, layer on layer, each spreading with a soft front as it builds
    vec2 f4 = front(turn4, P, 0.55, 1.20);                   // out into the universe, on "Shivaya"
    // the disk igniting about its foot and the glow gathering, through "Namah"; their faint far reaches (specks out in
    // the sky) come with the universe instead, never all at once
    float farOut = smoothstep(0.45, 0.85, m.g);
    vec2 f2 = mix(front(m.g, u.glowing, 0.0, 0.95), f4, farOut);   // dark until "Namah"
    vec2 f3 = mix(front(m.g, u.glowing, 0.15, 1.0), f4, farOut);
    // Each layer below is drawn only where its weight is over 0.001, and the modulations of its weight (all its
    // noise) can raise it at most 1.6× (w2, w3) or 7.7× (w4): while weight × presence is under 1e-4 it can't be
    // drawn, so none of that is worked out. Nothing that would be drawn is skipped.
    float w2 = f2.x + 0.5 * f2.y * build;
    if (w2 * u.presence > 1e-4) {
        vec2 q = (p - BASE) / vec2(240, 55);                 // the disk: light circling it, inner rings faster,
        float r = length(q);                                 // faster still as the energy accelerates
        float ang = atan(q.y, q.x) - e * 0.1 / (0.3 + r);
        float n = noise(vec2(cos(ang), sin(ang)) * 3.0 + r * 4.0);
        float onDisk = exp(-sq((r - 0.75) / 0.5)) * (1.0 - stone);
        w2 *= 1.0 + 0.3 * onDisk * (2.0 * n - 1.0);
        w2 *= (0.85 + 0.3 * noise(still / 110.0 + vec2(t * 0.1, 0.0))) * u.presence;
    } else {
        w2 = 0.0;
    }
    float w3 = f3.x * (0.7 + 0.35 * u.voice) + 0.3 * f3.y * build;
    if (w3 * u.presence > 1e-4) {
        w3 *= 0.3 + 1.0 * u.charge;                          // brightest on "Namah"
        w3 *= (0.82 + 0.36 * noise(still / 140.0 + vec2(-t * 0.06, t * 0.04))) * u.presence;
    } else {
        w3 = 0.0;
    }
    // its front a wave of light as it flies out, stars kindling as the wave reaches them, settling to their twinkle
    float w4 = f4.x + 0.5 * f4.y * build;
    vec2 dir = normalize(p - HEART + vec2(0.0, 0.001));      // outward from the stone's heart
    if (w4 * u.presence > 1e-4) {
        w4 *= 1.0 + 1.5 * starAmount * f4.y * build;
        // alive: light travelling out along its filaments, unevenly, never in step; swelling with the held voice
        w4 *= 1.0 + 0.25 * (2.0 * valueNoise3(vec3(dir * 2.5, turn4 * 7.0 - e * 0.35)) - 1.0) * smoothstep(0.05, 0.3, turn4);
        w4 *= (0.82 + 0.36 * noise(still / 90.0 + vec2(t * 0.06, -t * 0.045))) * u.presence;
        w4 *= 1.0 + 0.3 * u.voice * u.cosmos;
        // from "Shivaya" the cosmos comes to the fore: brighter out among the clouds, its light softer where it hugs
        // the stone (the aura's place), so the light about the stone peaks on "Namah" and the universe on "Shivaya"
        float close = 1.0 - smoothstep(110.0, 260.0, rH);
        w4 *= 1.0 + u.cosmos * (0.6 * (1.0 - close) - 1.0 * close);
    } else {
        w4 = 0.0;
    }

    // the stone's aura: its own glow (frame 0), the energy taken in (frame 1), the glow gathering (frame 4)
    // TODO: [perf] Guard frame 0 as frames 1 and 3 are guarded, but with `w0 > 0.0` here and in the zone's `streamed`
    //  and `glow` below: w0 is a multiple of u.presence, so it is exactly 0 on the quiet screens between drops (the
    //  start screen at rest, its most common state). There, 1 fetch per pixel over the whole screen and 3 of the
    //  zone's 7 go to waste, multiplied by 0. Exact, so the image doesn't change. Same in Kindle.metal.
    vec3 aura = sampleS(layer[0], uv).rgb * w0;
    if (w1 > 0.001) aura += sampleS(layer[1], uv).rgb * w1;
    if (w3 > 0.001) aura += sampleS(layer[3], uv).rgb * w3;
    if (u.resting > 0.001) aura += sampleS(rest, uv).rgb * u.resting;   // the quiet screens' golden rim

    // the painted aura alive. Its soft glow (the painting blurred) and its fine light (the painted rays, fibres and
    // grain: the rest) move apart, each the painting's own light, nothing laid on it. Its fine light streams slowly
    // outward from the stone along its own rays, swirling a little, strands of it brightening and fading as they go
    // and glinting, never in step; broad swells of light travel out through its soft glow, which shifts slowly from
    // side to side, its reach waxing and waning by sector; light travels slowly round the rim. All of it quicker as the
    // energy quickens
    float zone = (1.0 - stone) * (1.0 - smoothstep(280.0, 440.0, rH)) * step(0.001, u.presence + u.resting);
    if (zone > 0.001) {
        // streaming: two copies of the painted light carried outward, staggered by half a cycle and cross-faded so it
        // streams on and never jumps, each place on its own phase so it never beats; still at the rim, so the stone's
        // outline never moves
        vec2 size = vec2(u.iw, u.ih);
        vec2 across = vec2(-dir.y, dir.x);
        // TODO: [perf] Four of the zone's seven valueNoise3 (`flow` here, `shift`, `reach` and `rimGain`'s below), each
        //  8 hash3 and 7 mixes, depend only on the angle of `dir` about HEART and the clocks t and e, yet they run for
        //  every pixel of a zone of radius 440 image px (~790 px on a 2400 px screen, its whole width), 30 to 60 times
        //  a second, on the quiet screens' rim too. Work them out once a frame for a few thousand
        //  angles into a 1-D RGBA16F texture (a tiny pass, or the CPU with glTexSubImage2D) and read it at
        //  atan(dir.y, dir.x). It isn't bit-exact (interpolation), so judge it against the offline stills, and do the
        //  same in Kindle.metal.
        vec2 flow = dir + 0.25 * (2.0 * valueNoise3(vec3(dir * 1.8, t * 0.04 + 21.0)) - 1.0) * across;
        // image px carried in a cycle: nothing at the rim, growing slowly away from it (the stone's mask blurred
        // ~30 px), so no copy of the rim's bright line is ever carried out from it
        float far = sampleSoft(marks, still / vec2(u.iw, u.ih), 5.0).r;
        float carry = 22.0 * (1.0 - smoothstep(0.0, 0.4, far));
        float cycle = e / 3.5 + noise(still / 200.0 + vec2(4.1, 8.3));
        float ph1 = fract(cycle), ph2 = fract(cycle + 0.5);
        float k1 = 1.0 - abs(2.0 * ph1 - 1.0), k2 = 1.0 - k1;
        vec2 uv1 = (p - flow * carry * (ph1 - 0.5)) / size, uv2 = (p - flow * carry * (ph2 - 0.5)) / size;
        vec3 streamed = (sampleS(layer[0], uv1).rgb * k1 + sampleS(layer[0], uv2).rgb * k2) * w0;
        if (w1 > 0.001) streamed += (sampleS(layer[1], uv1).rgb * k1 + sampleS(layer[1], uv2).rgb * k2) * w1;
        if (w3 > 0.001) streamed += (sampleS(layer[3], uv1).rgb * k1 + sampleS(layer[3], uv2).rgb * k2) * w3;
        if (u.resting > 0.001) streamed += (sampleS(rest, uv1).rgb * k1 + sampleS(rest, uv2).rgb * k2) * u.resting;

        vec3 glow = sampleSoft(layer[0], uv, 2.0).rgb * w0;
        if (w1 > 0.001) glow += sampleSoft(layer[1], uv, 2.0).rgb * w1;
        if (w3 > 0.001) glow += sampleSoft(layer[3], uv, 2.0).rgb * w3;
        if (u.resting > 0.001) glow += sampleSoft(rest, uv, 2.0).rgb * u.resting;
        vec3 fine = streamed - glow;
        float run = valueNoise3(vec3(dir * 9.0, rH / 55.0 - e * 0.32));
        float glint = valueNoise3(vec3(dir * 21.0 + 3.1, rH / 22.0 - e * 0.75));
        float lively = 0.6 + 0.4 * u.charge;
        float fineGain = max(0.0, 1.0 + lively * (0.75 * (2.0 * run - 1.0) + 0.35 * (2.0 * glint - 1.0)));
        float shift = valueNoise3(vec3(dir * 1.4, t * 0.06 + 11.0));
        float reach = valueNoise3(vec3(dir * 2.6, e * 0.08 + 5.0));
        float swell = valueNoise3(vec3(dir * 2.2 + 9.0, rH / 120.0 - e * 0.2));
        float glowGain = max(0.2, 1.0 + 0.16 * (2.0 * shift - 1.0) + 0.24 * (2.0 * reach - 1.0) * smoothstep(40.0, 260.0, rH)
                                    + 0.3 * (2.0 * swell - 1.0) * smoothstep(20.0, 180.0, rH));
        // TODO: [perf] `rim` is exactly 0 wherever near <= 0.02 or near >= 0.65, which is most of the zone. Write this
        //  as `rim > 0.0 ? 1.0 + 0.5 * rim * (…) : 1.0` so its valueNoise3 (8 hash3) runs only in the thin band at the
        //  stone's outline. Exact. Same in Kindle.metal.
        float rimGain = 1.0 + 0.5 * rim * (2.0 * valueNoise3(vec3(dir * 4.5, t * 0.12 + e * 0.05 + 2.0)) - 1.0);
        aura = mix(aura, max(glow * glowGain + fine * fineGain, 0.0) * rimGain, zone);
    }
    vec3 c = aura;
    if (w2 > 0.001) c += sampleS(layer[2], uv).rgb * w2;
    if (w4 > 0.001) {
        // its light streams slowly outward along the filaments: two copies carried out, staggered by half a cycle and
        // cross-faded so it streams on and never jumps, each place on its own phase so it never beats
        float carry = 14.0 * smoothstep(120.0, 260.0, rH);
        float cycle = e / 4.5 + noise(still / 240.0 + vec2(2.7, 6.1));
        float ph1 = fract(cycle), ph2 = fract(cycle + 0.5), k1 = 1.0 - abs(2.0 * ph1 - 1.0);
        vec2 size = vec2(u.iw, u.ih);
        vec3 s1 = sampleS(layer[4], (p - dir * carry * (ph1 - 0.5)) / size).rgb;
        vec3 s2 = sampleS(layer[4], (p - dir * carry * (ph2 - 0.5)) / size).rgb;
        c += (s1 * k1 + s2 * (1.0 - k1)) * w4;
    }

    // the aura swells a little with the voice
    float around = smoothstep(20.0, 70.0, rH) * exp(-sq(rH / 320.0)) * (1.0 - stone);
    float gain = u.gain * (1.0 + around * u.presence * 0.2 * u.voice);
    // and a play of light over the whole painting: broad soft patches of light drifting across it, very slowly
    gain *= 0.88 + 0.24 * (0.6 * noise(still / 300.0 + vec2(t * 0.025, -t * 0.018))
                         + 0.4 * noise(still / 120.0 + vec2(-t * 0.04, t * 0.03)));
    float overflow = f4.x;

    // the stars of the open universe twinkle
    gain *= mix(1.0, 0.6 + 0.4 * sin(u.clock * (0.7 + 1.1 * starID) + starID * 90.0), starAmount * overflow);

    float edge = smoothstep(0.0, 0.03, uv.y) * (1.0 - smoothstep(0.97, 1.0, uv.y))
               * smoothstep(0.0, 0.03, uv.x) * (1.0 - smoothstep(0.97, 1.0, uv.x));
    vec3 painted = (c * gain * edge + streamLight * u.gain) * vignette;
    vec3 col = mantra(mix(painted, rimStill, u.quiet), sp, text, atlas) * (1.0 - 0.92 * u.dim);
    vec3 o = toSRGB(softclip(col)) + (hash(sp) - 0.5) / 255.0;
    fragColor = vec4(o, 1.0);
}
