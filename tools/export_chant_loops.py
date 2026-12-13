"""Export the two lossless playback loops from the original recordings.

Run `.venv/bin/python tools/export_chant_loops.py` from the repository root.
Requires ffmpeg and NumPy.
"""

import json
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory

import numpy as np


RESOURCES = Path("shared/chant-assets")
ANALYSIS = Path("artwork/audio/analysis")
RATE = 48000


def export_audio(source, destination, start, count):
    overlap = round(0.12 * RATE)
    # Decode from the beginning so seeking into an MP3 never shifts the source sample numbers.
    raw = subprocess.check_output([
        "ffmpeg", "-v", "error", "-i", str(source), "-map", "0:a:0", "-af",
        f"atrim=start_sample={start - overlap}:end_sample={start + count}",
        "-ar", str(RATE), "-ac", "2", "-f", "f32le", "-",
    ])
    source_frames = np.frombuffer(raw, dtype="<f4").reshape(-1, 2)
    if len(source_frames) != count + overlap:
        raise ValueError(f"{source} does not contain the expected sample range")
    frames = source_frames[overlap:].copy()
    # The end of the loop blends into the samples immediately before its start.
    # These are phase-aligned copies of the same passage in both source recordings.
    ramp = np.linspace(0, 1, overlap, dtype=np.float32)[:, None]
    blend = ramp * ramp * (3 - 2 * ramp)
    frames[-overlap:] += blend * (source_frames[:overlap] - frames[-overlap:])

    with TemporaryDirectory(dir=destination.parent) as directory:
        output = Path(directory) / destination.name
        subprocess.run([
            "ffmpeg", "-v", "error", "-f", "f32le", "-ar", str(RATE), "-ac", "2", "-i", "-",
            "-c:a", "flac", "-sample_fmt", "s16", str(output),
        ], input=frames.tobytes(), check=True)
        output.replace(destination)
    print(f"{destination}: {count / RATE:.3f} s, {destination.stat().st_size / 2**20:.1f} MiB")


def write_cues(name, frame_count, **cues):
    duration = frame_count / RATE
    data = {"duration": duration, "repeats": True, **cues}
    (RESOURCES / f"{name}-loop.json").write_text(json.dumps(data, indent=2) + "\n")


def export_aum():
    start, frame_count = 6_448_800, 6_430_739  # 134.35 s, a quiet part of the exhale
    # The AAC used to measure these cues starts 529 frames later than the source MP3.
    cue_origin = (start - 529) / RATE
    original = json.loads((ANALYSIS / "timings.json").read_text())
    cycles = [[round(t - cue_origin, 6) for t in row] for row in original["cycles"][8:16]]
    export_audio("artwork/audio/masters/AumNamahShivaya.mp3", RESOURCES / "chant-loop.flac", start, frame_count)
    write_cues("chant", frame_count, cycles=cycles)


def export_shiva():
    start, frame_count = 8_998_080, 8_960_000  # Round 11, after the recording's intro.
    original = json.loads((ANALYSIS / "shiva-timings.json").read_text())
    origin = start / RATE
    duration = frame_count / RATE
    rounds = [[i * duration / 10, (i + 1) * duration / 10] for i in range(10)]
    chant = [[round(t - origin, 6) for t in row] for row in original["chant"][10:20]]
    shivas = [[round(t - origin, 6) for t in row] for row in original["shivas"][20:40]]
    drums = original["drums"]
    drums["period"] = duration / 5
    drums["start"] = original["rounds"][0][0] - origin + 4 * drums["period"]
    # Keep the original level envelope aligned to the new cut, including the seam's next sample.
    swell = original["swell"]
    positions = (np.arange(int(np.ceil(duration * swell["rate"])) + 1) + origin * swell["rate"])
    levels = np.interp(positions, np.arange(len(swell["values"])), swell["values"])
    swell["values"] = np.round(levels, 3).tolist()
    export_audio("artwork/audio/masters/shiva_chant.mov", RESOURCES / "shiva-loop.flac", start, frame_count)
    write_cues("shiva", frame_count, rounds=rounds, chant=chant, shivas=shivas, drums=drums, swell=swell)


if __name__ == "__main__":
    export_aum()
    export_shiva()
