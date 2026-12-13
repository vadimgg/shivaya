# Asset inventory

## Assets the apps ship

| Used by | Location | Contents |
| --- | --- | --- |
| iOS and Android | [`shared/chant-assets/`](../shared/chant-assets/) | `chant-loop.flac` and `shiva-loop.flac` with their `*-loop.json` cue files; Aum's layers `awaken-0` through `awaken-4`, `awaken-map`, `awaken-marks` and `awaken-rest` (the golden rim); Kailash's sky, stars, mountain, mist, halo, snow ridges and three Shiva reveal layers (`kailash-*.png`); the `kailash-storm*.png` pair, the session storm and its Blender lighting colour; and each painting's numbers, `aum.json` and `kailash.json` (canvas and places on it, timings, the shaders' tuning; the tools and Blender read them too). |
| iOS | [`shared/chant-assets/kailash-blizzard.mov`](../shared/chant-assets/kailash-blizzard.mov) | The chant change's snow, HEVC with alpha. |
| Android | [`shared/chant-assets/`](../shared/chant-assets/) | `kailash-blizzard.mp4`, the same movie as H.264 with its colour and alpha side by side (`make blizzard`, `tools/blizzard_android.py`), and `chant-loop-level.json`, the voice's loudness through Aum's loop (`make levels`, `tools/voice_level.py`), since Android can't read a player meter. |
| iOS and Android | [`shared/fonts/`](../shared/fonts/) | The typefaces both apps bundle (Cinzel; Cormorant Garamond Regular, Medium and Medium Italic, cut with lining figures by `tools/cormorant_medium.py`; Tiro Devanagari Sanskrit) and their OFL licences. iOS's app and its Live Activity bundle them from here; Android's build stages them as font resources. |
| iOS and Android | [`shared/icons/`](../shared/icons/) | `drawable/`: the control icons as vector drawables (gear, back, chevrons, play, pause; `ic_notification`, Android's alone). `drawable-nodpi/`: `app_icon.png` (the borderless Golden Shiva Linga icon), `aum_art.png` and `shiva_art.png` (the lock screen's art). Android reads the folder as resources (the app icon as an adaptive icon, `android/app/src/main/res/mipmap-anydpi/ic_launcher.xml`); `make icons` writes iOS's template icons into `ios/Shared/Icons.xcassets` and copies the pictures into `ios/Chant/Assets.xcassets/AppIcon.appiconset` and `ios/Shared/ActivityArt.xcassets`. |

The tools write into `shared/chant-assets/` (`tools/awaken.py`, `rest.py`, `kailash.py`, `pack_shiva_storm.py`, `export_chant_loops.py`); `ios/Chant/Resources/` is no longer used.

## Production inputs

- [`source/aum_namah_shivaya/`](source/aum_namah_shivaya/) holds the six painted animation frames and the source for the golden rim. `tools/awaken.py` and `tools/rest.py` export the runtime layers.
- [`source/shiva_shiva/`](source/shiva_shiva/) holds the three terrain cutouts, the four-stage Shiva sky grid, and the mist used by `tools/kailash.py`.
- `tools/kailash.py --sky-only` regenerates the five bundled sky layers from `sky-grid.jpeg`. The exporter centers Shiva on the canvas and places his third eye 139 pixels above the aligned summit.
- [`source/icons/`](source/icons/) holds the original golden linga concept. The finished icon is `shared/icons/drawable-nodpi/app_icon.png`.
- [`audio/analysis/`](audio/analysis/) holds the full-recording cue tables. The original recordings live locally in `audio/masters/` as `AumNamahShivaya.mp3` and `shiva_chant.mov`. To rebuild the shipped FLAC loops and cues from those originals, run `.venv/bin/python tools/export_chant_loops.py` from the repository root. The full-length AAC copies in `audio/analysis/` are local analysis files.

## References and retired work

- `reference/` holds local alternate paintings, icon concepts, unused layers, and visual references, including the earlier Shiva meditation art.
- `archive/` holds the local retired Shiva meditation renderer and its textures, plus the experimental Kailash snow-density overlay. `tools/meditation.py` can regenerate the meditation textures from the local reference art.
- The [Kailash animation guide](../docs/design/shiva-animation.md) and its design references are tracked. Blender renders go under `build/artwork/` and preview videos under `build/previews/`.

## Trying a Kailash sky revision

Put candidate grids in the local `artwork/revisions/kailash/` folder. The panels read left to right, then top to bottom, with the bare sky first and three Shiva stages after it. Generate and preview the five sky layers alongside the current mountain, mist, and storm.

```sh
.venv/bin/python tools/kailash.py --sky-only \
  --sky-grid artwork/revisions/kailash/shiva-sky-grid.jpeg \
  --tilak-near 524 525 --tilak-at 512 415 --shiva-scale 0.74
make preview-tools
build/tools/meditation-preview --sky-overrides build/artwork/kailash-revision/layers --session --stills 0,16,35 --out build/previews/kailash-revision
```

## Asset tools

Create a local Python environment for image and audio tools. The app builds use Python 3 without these optional packages.

```sh
python3 -m venv .venv
.venv/bin/python -m pip install numpy scipy pillow opencv-python scikit-image fonttools
```

Install FFmpeg for audio export and preview video. The Blender storm script runs in Blender's Python environment. Full-length masters and analysis audio are local-only; a fresh clone builds with the bundled FLAC loops and their cue files.
