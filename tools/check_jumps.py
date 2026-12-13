"""Flags sudden jumps in a rendered video: frames whose mean change from the previous one is over 3× the local median.

Run: .venv/bin/python tools/check_jumps.py build/previews/aum.mp4   (assumes 60 fps, as `make preview` writes)

Flags every 250 frames are x264 keyframes, marked as such. Anything else is a real jump to look at, or an intended
moment (the drop's landing can show as one). Smooth, slow animation gives no flags.
"""
import subprocess
import sys

import numpy as np
from scipy.ndimage import median_filter

f = sys.argv[1]
w, h = 201, 437
p = subprocess.run(["ffmpeg", "-v", "error", "-i", f, "-vf", f"scale={w}:{h},format=gray", "-f", "rawvideo", "-"],
                   capture_output=True)
a = np.frombuffer(p.stdout, np.uint8).reshape(-1, h, w).astype(np.float32)
d = np.abs(np.diff(a, axis=0)).mean(axis=(1, 2))
med = median_filter(d, 31)
flags = [(i + 1, d[i], med[i]) for i in range(len(d)) if d[i] > 3 * max(med[i], 0.05) and d[i] > 0.15]
for i, v, m in flags:
    print(f"frame {i} t={i / 60:.2f}s diff={v:.2f} median={m:.2f}", "(keyframe)" if i % 250 == 0 else "")
print(len(a), "frames,", len(flags), "flags")
