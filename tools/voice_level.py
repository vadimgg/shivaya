"""Writes the voice's loudness through Aum Namah Shivaya's loop (`make levels`), for the Android app, which has no player
meter it could read without the microphone permission:

  shared/chant-assets/chant-loop.flac  ->  shared/chant-assets/chant-loop-level.json

The loudness is the offline preview's (tools/preview/main.swift, `target(t)`), itself the iOS player's meter: the RMS of
the 1024 samples (mono, 48 kHz) ending at each 60th of a second, in dB, as 0 … 1 by clamp((dB + 42) / 36, 0, 1). The
loop repeats, so the first values reach back into its end. Each value is kept as a whole number 0 … 255 (the level
× 255, rounded); the app smooths it as iOS's ChantRecording.sampleLevel smooths the meter.

Usage: python3 tools/voice_level.py   (needs ffmpeg)
"""
import json
import math
import shutil
import subprocess
from array import array
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "shared/chant-assets"
RATE = 48000
WINDOW = 1024
PER_SECOND = 60
SCALE = 255


def decode(path):
    ffmpeg = next((p for p in ["/opt/homebrew/bin/ffmpeg", "/usr/local/bin/ffmpeg"] if Path(p).exists()),
                  shutil.which("ffmpeg") or "ffmpeg")
    raw = subprocess.run([ffmpeg, "-v", "error", "-i", str(path), "-ac", "1", "-ar", str(RATE), "-f", "f32le", "-"],
                         check=True, capture_output=True).stdout
    pcm = array("f")
    pcm.frombytes(raw)
    return pcm


def main():
    duration = json.loads((ASSETS / "chant-loop.json").read_text())["duration"]
    pcm = decode(ASSETS / "chant-loop.flac")
    n = len(pcm)
    # the sums of squares up to each sample, over the loop and once round again, so a window can reach back past its start
    squares = [0.0]
    for i in range(n + WINDOW):
        x = pcm[(i - WINDOW) % n]
        squares.append(squares[-1] + x * x)
    levels = []
    for k in range(math.ceil(duration * PER_SECOND)):
        end = int(k / PER_SECOND * RATE)                   # the window ends here, as the preview's
        energy = max(squares[end + WINDOW] - squares[end], 0.0)
        db = 10 * math.log10(energy / WINDOW + 1e-12)
        level = min(max((db + 42) / 36, 0), 1)
        levels.append(round(level * SCALE))
    out = ASSETS / "chant-loop-level.json"
    out.write_text(json.dumps({
        "about": "The voice's loudness through chant-loop.flac, `perSecond` values a second from its start, each the level "
                 "0 … 1 × `scale`, rounded: the RMS of the 1024 samples (mono, 48 kHz) ending there as clamp((dB + 42) / 36, "
                 "0, 1), as the iOS player's meter and the offline preview read it. Written by tools/voice_level.py "
                 "(make levels); the Android app smooths it as iOS's ChantRecording.sampleLevel does.",
        "duration": duration,
        "perSecond": PER_SECOND,
        "scale": SCALE,
        "levels": levels,
    }, separators=(",", ":")) + "\n")
    print(f"wrote {out.relative_to(ROOT)}: {len(levels)} values")


if __name__ == "__main__":
    main()
