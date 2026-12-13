# Shiva Shiva animation guide

Refine the current iOS scene of moonlit Kailash. A little snow is already moving when the drums start. Two gusts build around the sung words, and Shiva becomes clearest during the second “Shivaa,” as if the storm briefly makes his shape visible. After the peak, the wind loses lift, flakes drift downward and out, and the figure dissolves back into the sky. The mountain should remain readable through the whole round.

Generate a two-round preview using the commands below. Use the simulator to judge the lyrics and controls over the scene.

The shipped FLAC loops use seam edits for continuous listening. Use `shiva-loop.flac` with its matching cue file when judging sync, including at the full recording repeat. The in-app **Rounds** counter uses the same term for both chants.

## The look and motion we agreed on

- **Composition.** Center Shiva and keep the proportions close to the reference. Kailash’s peak sits near his throat, below the third eye. Keep the peak and the ridge layers legible as the figure appears. Use the reference icon for placement and relative scale.
- **Wind across the scene.** Let sparse snow drift in the quiet air and gradually lift from a broad area on both slopes. Build with overlapping currents that bend, speed up, and loosen. Use groupings of drum hits to drive the wind, especially the different, stronger returning accent. The lull after the first “Shiva” should leave some movement. A brief quiet gap at a cycle boundary can work if the next build starts gently.
- **First “Shiva.”** Keep the storm moving through the first appearance. Let the existing shoulders and hair catch a little light. The whole outline can stay faint at this point.
- **Second “Shivaa.”** The returning gust gives the scene its strongest moment. Make enough of the head, hair, and shoulders legible during the first part of the held “aa.” Let the flakes along those edges shine brightest, in the same family of blue as the painted rim. The tiny, occasional cyan glints should evoke stars twinkling in snow. Use a few moving grains with a brief flash and keep the surrounding snow subdued. The third eye gets a soft point of light at about the scale of a bright star.
- **Moonlit color.** The blue should be strongest around and just behind Kailash, fading outward into the dark. Match the mountain snow’s blue-white highlights to the silhouette’s rim and keep the distant ranges dark. Use the Blender lights on the snow and air to give the blue a direction and falloff. Keep the painted cone of light toward Shiva’s throat and third eye faint, with irregular edges and stars visible through it. Keep the depth visible in the reference behind the summit.
- **Depth.** Keep a low trace of drifting snow between the foreground ridges, with a little nearer the viewer. Let the near ridge hide part of the valley current. The wind direction should agree with the larger storm, and the layers of mountain should stay distinct.
- **Dissolve.** After the second reveal, let the upper outline clear first and allow a few lower patches to linger as the flakes fall. Ease out the gust and the light gradually. The faint snow between rounds should help the next buildup feel continuous. Watch the whole cooldown for a visible fan, ring, or band forming as the snow thins.

### Looks to avoid

A narrow plume looked like someone spraying the summit with a hose. A late fan or defined patch also made the fade look artificial. Other rejected looks included oversized or uniform flakes, large sparkle clusters, a dense dotted outline, smoke-like vertical ascent, a bright shape appearing from the middle of the sky, repeated bands on every drum hit, and a metallic-looking third eye. Another version held back the second reveal until the end of the vowel and cut away too fast. Test whether the current version has addressed these at normal speed.

## Timing for the first round

These are seconds into the bundled [recording and cues](../../shared/chant-assets/shiva-loop.json). The first two voice intervals repeat roughly every 18.67 seconds, and the second pair begins at 27.806 and 32.466 seconds. Blender uses the first “Shiva” as its zero, so subtract 9.14 seconds when comparing these first-round timings with the Blender functions.

| Playback time | What to judge |
| --- | --- |
| 2.14–9.14 s | The baked storm starts its seven-second lead-in. Sparse moving snow gives way to a gradual lift around the mountain. |
| 9.14–11.74 s | First “Shiva.” A partial reveal and soft moonlit flakes through the shoulders. |
| 11.74–13.30 s | The storm eases between the phrases, with visible drift and room for the stronger beat. |
| About 13.30 s | The returning drum pickup, about 4.16 seconds after the first word starts. The snow gathers and lifts over the following beat. |
| 13.80–17.66 s | Second “Shivaa.” Compare 15.7 and 16.4 seconds for early legibility and tiny rim glints. |
| 17.7–21.2 s | Check the descending snow and fading outline at 17.7, 18.45, 19.6, and 20.7 seconds. The bake joins the next lead-in around 20.81 seconds while the live flakes drift across it. |

## Visual references

| Reference | What to look at |
| --- | --- |
| [Composition reference](references/centered-summit-and-throat.png) and [active four-panel source](../../artwork/source/shiva_shiva/sky-grid.jpeg) | Center and relative size of Shiva and Kailash. The active grid supplies the sky, stars, and three appearance stages. |
| [Blue behind the peak](references/moonlight-behind-summit.png) and [marked blue aura](references/marked-blue-aura.png) | The localized blue falls off behind the mountain. The faint painted gradient rises toward the forehead. |
| [Storm and Shiva progression](references/storm-and-shiva-progression.png) and [snow current close-up](references/snow-current-closeup.png) | Thin and thick regions within the wind, varied streaks, stray grains, broken outlines. |
| [Valley between the ridges](references/foreground-ridge-valley.png) | Place the quiet foreground snow low in the recess while keeping the ridge edges clear. |
| [Rejected summit spray](references/rejected-summit-spray.png) and [rejected drum bands](references/rejected-drum-bands.png) | Watch for a fixed point of origin, a smooth edge to the storm, and repeated bands up the mountain. |
| [Bundled blizzard transition](../../shared/chant-assets/kailash-blizzard.mov) | Reference for varied small flakes already in motion as a gust arrives and sparse flakes following it. This movie is used during the setup transition (Android plays `kailash-blizzard.mp4`, written from it by `make blizzard`). |

The [artwork inventory](../../artwork/README.md) lists what ships and where to put alternatives. The local `Luminous Shiva Nebula Progression.png` and effects overlays under `artwork/reference/shiva_shiva_v03/` remain look references.

## Where the current behavior lives

| Owner | What to adjust there |
| --- | --- |
| [Artwork export](../../tools/kailash.py) | Reads the centered sky grid and the terrain cutouts. Writes sky, stars, and the faint, clearer, and full Shiva stages as light and sky-occlusion layers. The current third eye is set 139 canvas pixels above the summit. Use `--sky-only`, `--sky-grid`, and `--output-dir` for a new sky trial. Preview with `--sky-overrides` against the existing mountain. If the rim moves, compare the Blender and Metal rim anchors against the new painting. |
| [Blender storm](../../tools/shiva_storm.py) and [snow volume](../../tools/shiva_snow_volume.py) | Tune `gathering_wind` and `gust_push` for drum phrasing. `ice` and `windborne_snow` use gravity and drag. `settling` lets the lift fall away and `snow_cooldown` shares the slow dimming and final 1.45-second fade between grains and powder. Each layer still has its own fade-in and flake lifetimes. |
| [Blender lights and ice](../../tools/shiva_storm.py) | The spotlight behind Kailash rises on the first “Shiva” and lingers through the lull. The stronger blue rim spotlight crests during the second vowel. Fine facets can flash as they turn past the painted topknot, hair, and shoulders. Tune the spotlight falloff, the glint size, and how many flakes catch it before raising overall brightness. Blender renders the snow and air lighting. The mountain itself is painted terrain composited in Metal. |
| [Atlas packer](../../tools/pack_shiva_storm.py) and [renderer](../../ios/Chant/Graphics/KailashRenderer.swift) | Packs 560 RGBA16 Blender frames at 30 fps into a 288 × 320 blue-radiance tile and two 96 × 108 color-ratio tiles per frame. The paired files are `kailash-storm.png` and `kailash-storm-chroma.png` in [the shared assets](../../shared/chant-assets/), which both apps bundle (Android's renderer is [`KailashRenderer.kt`](../../android/app/src/main/java/app/chant/aumnamahshivaya/graphics/KailashRenderer.kt), its shader `android/app/src/main/shaders/Kailash.glsl`, ported from the Metal function by function). The renderer uses both to interpolate colored light across consecutive frames. Together the decoded atlases cost about 62 MiB. Dimensions, frame rate, and lead-in have a review TODO because the packer and runtime currently spell them out separately. |
| [Choreography](../../ios/Chant/Graphics/KailashChoreography.swift), [session clock](../../ios/Chant/Session/ChantSession.swift), and [lyrics](../../ios/Chant/UI/Session/ShivaLyrics.swift) | The live app and offline preview share `KailashChoreography.light`. The app samples it on the audio-latency-adjusted `ChantSession.elapsed`. The atlas loops at each phrase, while the live flakes keep using continuous playback time. Lyrics follow the recorded word cues and recede in the gaps. |
| [Metal composite](../../ios/Chant/Graphics/Kailash.metal) | `backgroundSnow` supplies two continuous currents through the atlas join. The first gust reveals the lower outline, the second reveals more, and `fallDelay` favors the denser lower patches during the dissolve. `valleySnow` and `foregroundSnow` add depth around the frontmost ridge. Small rim and star highlights augment the moving Blender glints. |
| [Start screen gusts](../../ios/Chant/Graphics/KailashChoreography.swift) (`ShivaGusts`), [Metal](../../ios/Chant/Graphics/Kailash.metal) (`GUST_*`, `swell`), and [setup view](../../ios/Chant/UI/Setup/SetupView.swift) | Only on the start screen (`shiva` 0). Every 11–17 s the snow plumes swell, then a sheen of moonlight runs from the summit down the painted snow and ridge lines and on to the controls, which light as Aum's do. It stays on the mountain and stays faint on near-white snow: a swelling summit aura or lit sky glow became a bloom haze by the tip. Independent of the chant storm. |
| [Setup transition](../../ios/Chant/UI/Setup/ChantChange.swift) and [blizzard playback](../../ios/Chant/Graphics/BlizzardPlayback.swift) | From Aum to Shiva Shiva, a drop at the linga crown starts the incoming terrain ripple; the sky and stars appear on their own fades. Returning to Aum uses the short bundled blizzard. Keep this path independently tunable from the chant storm. |

## Review a new revision

1. **Watch the new preview with audio.** Compare the first two rounds at normal speed. Listen for the returning beat and look for the lighter first reveal, a legible second vowel, a gradual fall, and quiet snow at the join. Set **Settings → Visuals** to **Throughout** for extended checks.
2. **Change one visual property at a time.** Start with the smallest visible correction in buildup, spotlight falloff, rim glints, or fade timing. Compare the same timestamps before and after. Judge the full scene and the close crop together, especially snow behind the summit, the top of the silhouette, and the valley.
3. **Verify the installed iOS build.** Check the composition and lyrics over the moving scene, pause and resume, and the handoff between chants. **Settings → Visuals** offers **Throughout**, **For 1, 3, 9 or 27 rounds** (then stillness), and **Off**. Settings opens as a themed overlay over the setup screen, its lines rising in after the start screen's dissolve away (`SettingsMotion.swift`), with the title on the chant title line and Back in the Settings button’s place. **Length** (rounds, minutes or both), the **Meditation timer**, and the **Daily reminder** live there too. The review TODO in the [session view](../../ios/Chant/UI/Session/SessionView.swift) records an existing artwork reset on Off → Visuals → Stillness. Android draws the same scene from a GLSL port of `Kailash.metal` (`android/app/src/main/shaders/`); a change to the Metal shader needs the same change there.
4. **Keep render cost in view.** The app reuses one renderer and prepares the atlas off the main thread. Profile a physical iPhone before increasing atlas sizes or adding rendering work per frame. The latest visual review and physical-device performance are still open.

## Reproduce the baseline and try a variant

Run from the repository root. The first block regenerates the current preview and timed stills using the bundled atlases. The offline renderer shows the artwork and adds the chant audio to session video. Use the app itself for the SwiftUI overlays.

```sh
mkdir -p build/previews/shiva
make preview-tools
build/tools/meditation-preview --session --fps 30 --from 0 --to 42 \
  --out build/previews/shiva/current-with-chant.mp4
build/tools/meditation-preview --session \
  --stills 2.2,7.5,10.4,12.7,13.3,15.7,16.4,17.7,18.45,19.6,20.7,21.2,37.3 \
  --out build/previews/shiva/checkpoints
```

For a Blender variant, use a fresh output directory and preview the alternate atlas before replacing the two bundled files together. `SHIVA_STORM_STILLS=1` renders only visual checkpoints and is useful in a separate directory. The packer needs the full 560-frame set. The `.hdr.png` files reserve two stops for bright ice, which the packer restores in linear light.

```sh
env SHIVA_STORM_FRAMES=build/artwork/shiva-variant/frames blender \
  --factory-startup -b --python-exit-code 1 --python tools/shiva_storm.py
env SHIVA_STORM_FRAMES=build/artwork/shiva-variant/frames \
  SHIVA_STORM_ATLAS=build/artwork/shiva-variant/kailash-storm.png .venv/bin/python tools/pack_shiva_storm.py
build/tools/meditation-preview --session --fps 30 --from 0 --to 42 \
  --storm-atlas build/artwork/shiva-variant/kailash-storm.png --out build/previews/shiva/variant-with-chant.mp4
make sim
```

The [editable snow-current study](../../tools/shiva_snow_current.py) can be used for small experiments in the shape of the flow.
