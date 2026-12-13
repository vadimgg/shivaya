"""Builds shiva-timings.json from the "Shiva Shiva" recording.

Usage: .venv/bin/python tools/rounds.py artwork/audio/analysis/shiva.m4a artwork/audio/analysis/shiva-timings.json
Needs ffmpeg, numpy, scipy.

The recording is music, the same melody round after round for an hour, its layers looped in a few rounds: the rounds
are one period (~18.7 s), measured over the whole recording, at one phase, measured from all of them laid over one
another. A round is four phrases of ~4.7 s: two light ones, then two where the deep voice and drone are full. It
begins where the deep sound returns after the hush that ends the round before, the sharpest moment in it; the
recording's own music begins there too.

The chant itself, "Shiva … Shiva", is sung through the round's second half: each "Shiva" opens with a burst of "sh"
(noise from 4 to 10 kHz, ~9.1 s and ~13.8 s into the round), the voice gliding up into a held, overtone-rich note over
the deep tone; it falls silent ~18.2 s in. The first half is music alone (the pure, curling line ~7 s in is a flute-like
instrument, not a voice).

Output:
    rounds  [start, end] of each whole round (s); `end` is the next round's start
    chant   [start, end] of the singing in each round (s): from its first "sh" to where the voice falls silent
    shivas  [start, end] of each "Shiva" in it (s), two a round: from its "sh" to where its voice falls away (the
            first held ~2.6 s, a hush of ~2 s, the second held ~3.9 s)
    drums   the drum hits of one loop (two rounds), as they recur every `period` s from `start`: [[offset, strength]]
            (strength 0 … 1); they fall on a grid of a third of a second, through the music and under the chant alike
    swell   how full the music is, 0 … 1, `rate` values a second over the whole recording: the deep voice and drone,
            held and slowly smoothed (they swell through the round's second half and ebb through its first)
"""
import sys, json, subprocess, tempfile, os
import numpy as np
from scipy.signal import stft, fftconvolve
from scipy.ndimage import uniform_filter1d, maximum_filter1d
from scipy.signal import find_peaks

src, out = sys.argv[1], sys.argv[2]
SR = 22050

tmp = tempfile.NamedTemporaryFile(suffix='.raw', delete=False).name
subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', src, '-map', '0:a:0', '-ac', '1', '-ar', str(SR), '-f', 'f32le',
                tmp], check=True)
x = np.memmap(tmp, dtype=np.float32, mode='r')
dur = len(x) / SR

# --- band loudness, 20 ms hop ------------------------------------------------------------------------------------
H = 0.02
hop = int(SR * H)
nper = 2048
bands = {'deep': (20, 180), 'body': (60, 450), 'all': (20, 11000), 'voice': (180, 500), 'sh': (4000, 10000)}
env = {k: [] for k in bands}
CH = 600 * SR                                                     # chunked, memmap friendly
for a in range(0, len(x), CH):
    seg = np.asarray(x[a:min(len(x), a + CH + nper)])
    f, _, Z = stft(seg, SR, nperseg=nper, noverlap=nper - hop, boundary=None, padded=False)
    P = np.abs(Z) ** 2
    keep = min(P.shape[1], int(np.ceil(min(CH, len(x) - a) / hop)))
    for k, (lo, hi) in bands.items():
        env[k].append(P[(f >= lo) & (f < hi)].sum(0)[:keep])
env = {k: 10 * np.log10(np.concatenate(v) + 1e-12) for k, v in env.items()}
n = len(env['all'])
T = (np.arange(n) * hop + nper / 2) / SR                          # each frame's centre

# where the music sounds: from its first to its last moment above -40 dB of its median
loud = uniform_filter1d(env['all'], 25)
on = np.where(loud > np.median(loud) - 40)[0]
music_start, music_end = T[on[0]], T[on[-1]]

# --- the round's period: the envelope's autocorrelation, refined on the waveform ------------------------------------
e = env['deep'][:int(900 / H)]
e = e - e.mean()
ac = fftconvolve(e, e[::-1], 'full')[len(e) - 1:]
lo, hi = int(12 / H), int(30 / H)
p0 = (lo + int(np.argmax(ac[lo:hi]))) * H

def offset(t_ref, t_guess, length=4.0, search=0.15):
    """Where the 4 s of sound at `t_ref` is found again near `t_guess` (s), and how alike it is (0 … 1)."""
    L = int(length * SR)
    ref = np.asarray(x[int(t_ref * SR):int(t_ref * SR) + L], dtype=np.float64)
    ref -= ref.mean()
    s = int((t_guess - search) * SR)
    seg = np.asarray(x[s:s + 2 * int(search * SR) + L], dtype=np.float64)
    c = fftconvolve(seg, ref[::-1], 'valid')
    e2 = np.convolve(seg ** 2, np.ones(L), 'valid')
    nc = c / np.sqrt(e2 * (ref ** 2).sum() + 1e-12)
    i = int(np.argmax(nc))
    return (s + i) / SR, float(nc[i])

# the passage that loops is a whole number of rounds: the smallest multiple that recurs (nearly) sample for sample
t_ref = music_start + 30
loop = None
for m in range(1, 9):
    t, c = offset(t_ref, t_ref + m * p0, search=0.25)
    if c > 0.9:
        loop, per_loop = t - t_ref, m
        break
if loop:
    k = int((music_end - 60 - t_ref) / loop)                     # refine over the whole recording
    t, c = offset(t_ref, t_ref + k * loop, search=0.05)
    period = (t - t_ref) / (k * per_loop)
else:
    period, per_loop = p0, None

# --- the round's phase: all the rounds laid over one another; it begins at the deep voice's sharpest entry ----------
deep = uniform_filter1d(env['deep'], 5)
frames = int(round(period / H))
first = music_start + 2 * period
stack = []
t0 = first
while t0 + period < music_end - 2 * period:
    i = int(round((t0 - T[0]) / H))
    stack.append(deep[i:i + frames])
    t0 += period
prof = np.mean(stack, 0)
rise = np.roll(prof, -3) - np.roll(prof, 3)                      # rise over 0.12 s, circular
phase = (int(np.argmax(rise)) * H + T[0] + first) % period
start = phase
while start - period >= music_start - 0.05:
    start -= period

rounds = []
s = start
while s + period <= music_end + 0.05:
    rounds.append([round(s, 3), round(s + period, 3)])
    s += period

# --- the chant: where in the round it is sung, from all the rounds laid over one another ----------------------------
def profile(e):
    rows, t0 = [], start + 2 * period
    while t0 + period < music_end - 2 * period:
        i = int(round((t0 - T[0]) / H))
        rows.append(e[i:i + frames])
        t0 += period
    return np.mean(rows, 0)

voice = uniform_filter1d(profile(env['voice']), int(0.3 / H))
voice -= np.median(voice)
sh = profile(env['sh'])
sung = voice > 3                                                  # the voice band 3 dB above the round's middle
# the chant: where the voice sounds for 2 s or more, bridging the breath between its two "Shiva"s (< 2.5 s)
runs, i = [], 0
while i < frames:
    if sung[i]:
        j = i
        while j < frames and sung[j]: j += 1
        runs.append([i, j])
        i = j
    else:
        i += 1
merged = []
for r in runs:
    if (r[1] - r[0]) * H < 2.0: continue                         # not a "Shiva" (the ornament's swell is ~1.3 s)
    if merged and (r[0] - merged[-1][1]) * H < 2.5: merged[-1][1] = r[1]
    else: merged.append(list(r))                                 # a copy: `runs` keeps each "Shiva" apart
a, b = max(merged, key=lambda r: r[1] - r[0])
# it begins with the "sh" just before the voice: the strongest sustained burst (~0.2 s, not a drum's tick) in the
# 0.6 s before
shs = uniform_filter1d(sh, int(0.2 / H))
w = slice(max(a - int(0.6 / H), 0), a + 1)
sh_at = w.start + int(np.argmax(shs[w]))
onset = (sh_at - int(0.1 / H)) * H                               # as the burst begins (its smoothed peak - 0.1 s)
silent = b * H
chant = [[round(r0 + onset, 3), round(r0 + silent, 3)] for r0, _ in rounds]
# each "Shiva" of it on its own: from its "sh" (found as the chant's) to where its voice falls below the round's middle
each = []
for r in runs:
    if (r[1] - r[0]) * H < 2.0 or r[1] <= a or r[0] >= b: continue
    w = slice(max(r[0] - int(0.6 / H), 0), r[0] + 1)
    each.append(((w.start + int(np.argmax(shs[w])) - int(0.1 / H)) * H, r[1] * H))
shivas = [[round(r0 + s0, 3), round(r0 + s1, 3)] for r0, _ in rounds for s0, s1 in each]

# --- the drums: onsets (the spectrum's rise, in three bands, ~10 ms apart) of all the loops laid over one another -----
dh, dn = 220, 1024
dH = dh / SR
dflux = []
prev = None
for a0 in range(0, len(x), CH):
    seg = np.asarray(x[a0:min(len(x), a0 + CH + dn)])
    f, _, Z = stft(seg, SR, nperseg=dn, noverlap=dn - dh, boundary=None, padded=False)
    Lg = np.log(np.abs(Z) + 1e-6)[:, :min(Z.shape[1], int(np.ceil(min(CH, len(x) - a0) / dh)))]
    D = np.maximum(np.diff(np.concatenate([(Lg[:, :1] if prev is None else prev[:, None]), Lg], 1), axis=1), 0)
    dflux.append(np.stack([D[(f >= lo) & (f < hi)].mean(0) for lo, hi in [(40, 200), (200, 2000), (2000, 10000)]]))
    prev = Lg[:, -1]
dflux = np.concatenate(dflux, 1)
dT0 = dn / 2 / SR
loop_period = 2 * period
dframes = int(loop_period / dH)
rows, t0 = [], rounds[2][0]
while t0 + loop_period < rounds[-3][0]:
    i = int(round((t0 - dT0) / dH))
    rows.append(dflux[:, i:i + dframes])
    t0 += loop_period
dprof = np.mean(rows, 0)
dprof = dprof - uniform_filter1d(dprof, int(0.5 / dH), axis=1)        # above the passage's own level
struck = np.mean(np.maximum(dprof, 0) / dprof.std(1, keepdims=True), 0)  # each band as much
peaks, props = find_peaks(struck, prominence=2.0, distance=int(0.15 / dH))
strength = props['prominences'] / np.percentile(props['prominences'], 95)
drums = {"start": rounds[0][0], "period": round(loop_period, 4),
         "hits": [[round(i * dH, 3), round(float(min(v, 1)), 2)] for i, v in zip(peaks, strength)]}

# --- swell: the deep voice and drone, slowly smoothed, 0 … 1 --------------------------------------------------------
rate = 10
body = uniform_filter1d(env['body'], int(0.5 / H))
# held over the hush between the two full phrases, then smoothed: one broad rise and ebb a round, never a pulse
sm = uniform_filter1d(maximum_filter1d(body, int(3.0 / H)), int(5.0 / H))
inside = (T > music_start + 5) & (T < music_end - 20)
lo_, hi_ = np.percentile(sm[inside], [3, 97])
sw = np.clip((sm - lo_) / (hi_ - lo_), 0, 1)
grid = np.arange(0, dur, 1 / rate)
swell = np.interp(grid, T, sw)
swell[grid > music_end] = 0

os.unlink(tmp)
json.dump({"duration": round(dur, 2), "rounds": rounds, "chant": chant, "shivas": shivas, "drums": drums,
           "swell": {"rate": rate, "values": [round(float(v), 2) for v in swell]},
           "format": "rounds: [start, end] (s); chant: [start, end] of the singing in each round (s); "
                     "shivas: [start, end] of each \"Shiva\" sung (s), two a round; "
                     "drums: hits [offset, strength] recurring every `period` s from `start`; "
                     "swell: 0 … 1 at `rate` a second"},
          open(out, 'w'), separators=(',', ':'))

print(f'music {music_start:.2f} … {music_end:.2f} s of {dur:.2f}')
print(f'round {period:.4f} s (first guess {p0:.2f}); its sound recurs exactly every {per_loop} rounds' if per_loop else
      f'round {period:.4f} s, no exact loop found')
print(f'{len(rounds)} rounds, the first at {rounds[0][0]:.2f} s, the last ending {rounds[-1][1]:.2f} s')
print(f'the chant: {onset:.2f} … {silent:.2f} s into each round; each "Shiva":',
      ', '.join(f'{s0:.2f} … {s1:.2f}' for s0, s1 in each))
print(f'the drums: {len(drums["hits"])} hits a loop of two rounds; strengths', np.round(np.percentile(strength, [10, 50, 90]), 2))
r = rounds[3][0]
print('swell through a round (per second):',
      ' '.join(f'{swell[int((r + i) * rate)]:.2f}' for i in range(int(period) + 1)))
