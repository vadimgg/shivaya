"""Builds timings.json from the chant audio.

Usage: python tools/analyze.py artwork/audio/analysis/chant.m4a artwork/audio/analysis/timings.json
Needs ffmpeg, numpy, scipy.

Each cycle is ONE recitation spread over a breath, then a long silent exhale:
    "Aum" (~2 s)  ·  "Namah" (~1.4 s)  ·  "Shivaya" (~5 s, begins with the only fricative: "sh")  ·  exhale (~8 s)
Output per cycle: [aum, namah, shivaya, voiceEnd]  (seconds)
    aum     – voice onset
    namah   – vowel onset of "Na" (formants return after the "Ommm" hum)
    shivaya – onset of the "sh" fricative
"""
import sys, json, subprocess, tempfile, os
import numpy as np
from scipy.signal import stft

src, out = sys.argv[1], sys.argv[2]
SR = 22050

tmp = tempfile.NamedTemporaryFile(suffix='.raw', delete=False).name
subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', src, '-ac', '1', '-ar', str(SR), '-f', 'f32le', tmp], check=True)
x = np.memmap(tmp, dtype=np.float32, mode='r')
dur = len(x) / SR

# --- 1. coarse loudness envelope → voiced bursts → cycles -------------------
H = 0.02; w = int(SR * H)
n = len(x) // w
db = np.empty(n)
for i in range(0, n, 100000):                       # chunked RMS (memmap friendly)
    seg = np.asarray(x[i * w:min(n, i + 100000) * w]).reshape(-1, w)
    db[i:i + len(seg)] = 20 * np.log10(np.sqrt((seg ** 2).mean(1)) + 1e-9)
d = np.convolve(db, np.ones(5) / 5, 'same')

ev = []; on = False
for i, v in enumerate(d):
    if not on and v > -18: on = True; s = i
    elif on and v < -26: on = False; ev.append((s, i))
ev = [e for e in ev if (e[1] - e[0]) * H > 0.3]
merged = []
for s_, e_ in ev:                                   # fragments within 10 s belong to one cycle
    if merged and (s_ - merged[-1][0]) * H < 10: merged[-1] = (merged[-1][0], e_)
    else: merged.append((s_, e_))
ev = [e for e in merged if (e[1] - e[0]) * H > 2]

# --- 2. per cycle: find the words ----------------------------------------------
def spectral(a, b, nperseg=2048):
    a = max(0, int(a * SR)); b = min(len(x), int(b * SR))
    f, t, Z = stft(np.asarray(x[a:b]), SR, nperseg=nperseg, noverlap=nperseg - 220)   # 10 ms hop
    P = np.abs(Z) ** 2
    band = lambda lo, hi: 10 * np.log10(P[(f >= lo) & (f < hi)].sum(0) + 1e-12)
    return t + a / SR, band(60, 9000), band(60, 400), band(700, 2500), band(3000, 9000)

def smooth(v, k): return np.convolve(v, np.ones(k) / k, 'same')

def na_onset(s1, shivaya):
    """The "a" of "Na": after the long, dark "Ommm" hum, vowel formants (0.7–2.5 kHz) return abruptly.
    Finds the sharpest rise of formant-vs-hum energy, then its half-way crossing."""
    t, _, lo, mid, _ = spectral(s1 - 0.4, shivaya, nperseg=1024)     # ~46 ms window for a crisp edge
    rel = smooth(mid - lo, 3)
    wb, wa = 30, 20                                                   # 0.3 s before, 0.2 s after
    best, bi = -1e9, None
    for i in range(wb, len(t) - wa):
        if t[i] < s1 + 0.7 or t[i] > shivaya - 0.45: continue
        step = rel[i:i + wa].mean() - rel[i - wb:i].mean()
        if step > best: best, bi = step, i
    if bi is None: return s1 + 0.52 * (shivaya - s1), 0.0
    half = (rel[bi - wb:bi].mean() + rel[bi:bi + wa].mean()) / 2
    j = bi - 15
    while j < bi + 15 and rel[j] < half: j += 1
    return float(t[j]), float(best)

cycles = []; weak = []
for s, e in ev:
    s1 = s * H
    # split between the two bursts: deepest dip 2.6–5 s after onset
    a, b = s + int(2.6 / H), min(e, s + int(5.0 / H))
    m = a + int(np.argmin(d[a:b]))
    s2 = (m + int(np.argmax(np.diff(d[m:m + int(0.6 / H)]))) + 1) * H
    # voice end: first frame below -30 dB after the burst
    tail = d[e:e + int(3 / H)]; below = np.where(tail < -30)[0]
    v_end = (e + (int(below[0]) if len(below) else 0)) * H

    t, tot, lo, mid, hi = spectral(s1 - 0.3, s2 + 0.4)

    # "sh": first strong high-frequency burst just before the second onset
    win = (t >= s2 - 0.6) & (t <= s2 + 0.15)
    fr = np.where(win & (hi - tot > -12))[0]
    shivaya = t[fr[0]] if len(fr) else s2 - 0.15

    # "Namah": the vowel onset of "Na" (the "n" itself is inaudible against the "m" of Aum)
    namah, step = na_onset(s1, shivaya)
    if step < 5: weak.append(len(cycles))
    namah = min(max(namah, s1 + 0.8), shivaya - 0.45)

    cycles.append([round(s1, 2), round(float(namah), 2), round(float(shivaya), 2), round(v_end, 2)])

os.unlink(tmp)
json.dump({"duration": round(dur, 2), "cycles": cycles,
           "format": "[aum, namah, shivaya, voiceEnd]"}, open(out, 'w'))

c = np.array(cycles)
pct = lambda v: np.round(np.percentile(v, [5, 50, 95]), 2)
print(f'{len(c)} recitations over {dur / 60:.1f} min')
print('aum  ', pct(c[:, 1] - c[:, 0]), ' namah', pct(c[:, 2] - c[:, 1]),
      ' shivaya', pct(c[:, 3] - c[:, 2]), ' exhale', pct(np.r_[c[1:, 0], dur] - c[:, 3]))
print(cycles[:4])
if weak: print(f'weak "Na" onsets (check by ear): {weak}')
