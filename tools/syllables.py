"""Adds the onset of "ya" (in "Shi-vaa-yaa") to each cycle of timings.json, as its 5th value.

Usage: .venv/bin/python tools/syllables.py artwork/audio/analysis/chant.m4a artwork/audio/analysis/timings.json
Run after tools/analyze.py. Needs ffmpeg, numpy, scipy.

The glide "y" lifts the second formant: the energy at 1.8–2.8 kHz against 0.6–1.5 kHz rises by 7–10 dB for a
moment, 55–70 % of the way through the held "Shivaya". Its onset is where that rise is half done.
The other syllables are steady enough to be fixed offsets (see ChantTimeline.swift): "mah" ~0.40 s after "Namah"
begins, "va" ~0.42 s after "Shivaya" begins.
"""
import sys, json, subprocess, tempfile
import numpy as np
from scipy import signal

src, path = sys.argv[1], sys.argv[2]
SR = 16000
tmp = tempfile.NamedTemporaryFile(suffix=".raw", delete=False).name
subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", src, "-ac", "1", "-ar", str(SR), "-f", "f32le", tmp], check=True)
x = np.memmap(tmp, dtype=np.float32, mode="r")

data = json.load(open(path))
weak = 0
for c in data["cycles"]:
    shi, end = c[2], c[3]
    a = shi - 0.1
    seg = np.asarray(x[int(a * SR):int((end + 0.1) * SR)])
    f, t, Z = signal.stft(seg, SR, nperseg=512, noverlap=512 - 160, boundary=None)
    P = np.abs(Z) ** 2
    band = lambda lo, hi: P[(f >= lo) & (f < hi)].sum(0) + 1e-12
    r = np.convolve(10 * np.log10(band(1800, 2800) / band(600, 1500)), np.ones(7) / 7, mode="same")
    t = t + a
    span = end - shi
    base = np.median(r[(t >= shi + 0.25 * span) & (t <= shi + 0.95 * span)])
    win = (t >= shi + 0.4 * span) & (t <= shi + 0.88 * span)
    tw, rw = t[win], r[win]
    k = int(rw.argmax())
    if rw[k] - base < 3:                     # no clear glide: the typical place
        weak += 1
        ya = shi + 0.6 * span
    else:
        j = k
        while j > 0 and rw[j] > base + 0.5 * (rw[k] - base):
            j -= 1
        ya = tw[j]
    del c[4:]
    c.append(round(float(ya), 2))

json.dump(data, open(path, "w"), separators=(", ", ": "))
print(f"{len(data['cycles'])} cycles, {weak} without a clear glide")
