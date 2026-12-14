#!/usr/bin/env python3
"""Kailash's blizzard for Android: shared/chant-assets/kailash-blizzard.mp4 from iOS's kailash-blizzard.mov.

iOS plays the snow as HEVC with an alpha channel over the two skies (BlizzardPlayback). Android's decoders can't read
HEVC's alpha layer, so here the movie is written again as plain H.264 (High profile, yuv420p, BT.709, limited range)
with its colour and its alpha side by side: the colour in the left half, the alpha as grey in the right, each half the
movie's own size, at 30 fps for Android's snow overlay. The clip plays for the same amount of time to within one
output frame. Android's BlizzardOverlay samples both halves and puts them back together (blizzardFragment.frag).

The colour is stored premultiplied, as the movie holds it: its HEVC alpha layer comes from VideoToolbox, whose frames
ffmpeg decodes as premultiplied RGBA (at 1.6 s the frame's colour averages 80 at an average alpha of 161 as decoded;
a PNG written from the same frame shows the straight values, averaging 139, as PNG stores them). The shader then takes the colour as it is and
multiplies both colour and alpha only by its feather, as the overlay's view composes premultiplied frames.

ffmpeg (7.1 and later) decodes the HEVC alpha layer itself. `--check` reads the mp4 back and confirms its size, frame
rate, frame count, that the alpha came through (some frames transparent, some partly opaque) and that each half
carries the movie's own alpha and premultiplied colour; `make blizzard` runs both.
"""

import json
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "shared/chant-assets/kailash-blizzard.mov"
TARGET = ROOT / "shared/chant-assets/kailash-blizzard.mp4"
FRAME_RATE = 30
SAMPLE = f"fps={FRAME_RATE}"


def probe(path: Path) -> dict:
    out = subprocess.run(
        ["ffprobe", "-v", "error", "-select_streams", "v:0", "-count_frames", "-show_entries",
         "stream=width,height,r_frame_rate,nb_read_frames,duration,codec_name,profile,pix_fmt", "-of", "json",
         str(path)],
        check=True, capture_output=True, text=True,
    ).stdout
    return json.loads(out)["streams"][0]


def source_means(path: Path, width: int, height: int) -> list[tuple[float, float]]:
    """The movie's mean grey (premultiplied, as decoded) and mean alpha (0 … 1) in each frame (every 16th pixel)."""
    frame = width * height * 4
    raw = subprocess.run(
        ["ffmpeg", "-v", "error", "-i", str(path), "-vf", SAMPLE, "-f", "rawvideo", "-pix_fmt", "rgba", "-"],
        check=True, capture_output=True,
    ).stdout
    means = []
    for i in range(0, len(raw), frame):
        grey = [(raw[j] + raw[j + 1] + raw[j + 2]) / 3 for j in range(i, i + frame, 4 * 16)]
        alpha = raw[i + 3:i + frame:4 * 16]
        means.append((sum(grey) / (255 * len(grey)), sum(alpha) / (255 * len(alpha))))
    return means


def halves_means(path: Path, width: int, height: int) -> list[tuple[float, float]]:
    """The mp4's mean grey (0 … 1) in each frame's left half and right half: the colour and the alpha it carries."""
    frame = width * height
    raw = subprocess.run(
        ["ffmpeg", "-v", "error", "-i", str(path), "-f", "rawvideo", "-pix_fmt", "gray", "-"],
        check=True, capture_output=True,
    ).stdout
    half = width // 2
    means = []
    for i in range(0, len(raw), frame):
        left = right = count = 0
        for row in range(0, height, 8):
            start = i + row * width
            values = raw[start:start + half:8]
            left += sum(values)
            right += sum(raw[start + half:start + width:8])
            count += len(values)
        means.append((left / (255 * count), right / (255 * count)))
    return means


def make() -> None:
    # the colour as decoded (premultiplied), the alpha as grey, side by side; then BT.709 limited-range 4:2:0
    graph = (
        f"[0:v]{SAMPLE},format=rgba,split[c][a];"
        "[c]format=gbrp[colour];"
        "[a]alphaextract,format=gbrp[alpha];"
        "[colour][alpha]hstack=inputs=2,"
        "scale=out_color_matrix=bt709:out_range=tv,format=yuv420p[v]"
    )
    subprocess.run(
        ["ffmpeg", "-v", "error", "-y", "-i", str(SOURCE), "-filter_complex", graph, "-map", "[v]", "-an",
         "-c:v", "libx264", "-profile:v", "high", "-preset", "slow", "-crf", "16", "-pix_fmt", "yuv420p",
         "-color_primaries", "bt709", "-color_trc", "bt709", "-colorspace", "bt709",
         "-color_range", "tv", "-movflags", "+faststart", str(TARGET)],
        check=True,
    )
    print(f"wrote {TARGET.relative_to(ROOT)} ({TARGET.stat().st_size / 1e6:.1f} MB)")


def check() -> None:
    source, target = probe(SOURCE), probe(TARGET)
    w, h = int(source["width"]), int(source["height"])
    problems = []
    if (int(target["width"]), int(target["height"])) != (2 * w, h):
        problems.append(f"size {target['width']}×{target['height']}, not {2 * w}×{h}")
    if target["r_frame_rate"] != f"{FRAME_RATE}/1":
        problems.append(f"frame rate {target['r_frame_rate']}, expected {FRAME_RATE}")
    if abs(float(target["duration"]) - float(source["duration"])) > 1 / FRAME_RATE:
        problems.append(f"duration {target['duration']} s differs from the source {source['duration']} s")
    if (target["codec_name"], target["profile"], target["pix_fmt"]) != ("h264", "High", "yuv420p"):
        problems.append(f"{target['codec_name']} {target['profile']} {target['pix_fmt']}, not h264 High yuv420p")
    movie = source_means(SOURCE, w, h)
    carried = halves_means(TARGET, 2 * w, h)
    if len(carried) != len(movie):
        problems.append(f"{len(carried)} frames, expected {len(movie)} at {FRAME_RATE} fps")
    alpha = [m[1] for m in movie]
    if min(alpha) > 0.02 or max(alpha) < 0.2 or max(alpha) > 0.98:
        problems.append(f"the source's alpha didn't decode: its mean runs {min(alpha):.3f} … {max(alpha):.3f}")
    worst = max(abs(m[1] - c[1]) for m, c in zip(movie, carried))
    if worst > 0.02:
        problems.append(f"the mp4's alpha differs from the movie's by up to {worst:.3f} (mean per frame)")
    # the colour as the movie holds it, premultiplied: straight colour would be far brighter where the snow is faint
    colour = max(abs(m[0] - c[0]) for m, c in zip(movie, carried))
    if colour > 0.03:
        problems.append(f"the mp4's colour differs from the movie's premultiplied colour by up to {colour:.3f} (mean per frame)")
    if problems:
        sys.exit("kailash-blizzard.mp4: " + "; ".join(problems))
    print(f"kailash-blizzard.mp4 matches: {target['width']}×{target['height']}, {target['r_frame_rate']} fps, "
          f"{target['nb_read_frames']} frames; mean alpha per frame {min(alpha):.3f} … {max(alpha):.3f}, "
          f"carried within {worst:.4f}; premultiplied colour within {colour:.4f}")


if __name__ == "__main__":
    if "--check" not in sys.argv[1:]:
        make()
    check()
