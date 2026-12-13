"""Prepares the session sky from the user's frames in artwork/source/aum_namah_shivaya/animation (03_00 … 03_05): the linga barely visible,
energy coming down to empower it, the disk and first clouds awakening, and the energy overflowing into the universe.

Writes into shared/chant-assets:
  awaken-0.png … awaken-4.png   layers of light from the frames, the linga aligned onto frame 5's (a warp local to the
                   stone only): 0 the base (frame 0); then what each adds over all before it, in linear light stored
                   sRGB-encoded: 1 the energy entering the stone (frame 1), 2 the disk (frame 2), 3 the gathering glow
                   (frame 4), 4 the universe (frame 5)
  awaken-map.png   when each layer reaches each pixel, as a recitation unfolds (RGB, linear):
                   R  down: the beam of energy coming down from above into the stone (layer 1)
                   G  disk: out from the stone's foot over the disk (layers 2 and 3)
                   B  universe: out from the foot along the clouds' bright filaments (layer 4)
  awaken-marks.png R the stone, G star id (0 none), B how much of the pixel is star

Run: .venv/bin/python tools/awaken.py
"""
import glob

import cv2
import numpy as np
from PIL import Image
from scipy import ndimage as ndi
from skimage.graph import MCP_Geometric

from shared_numbers import aum

OUT = "shared/chant-assets/"
W, H = aum()["canvas"]                  # as the app's (aum.json)
BASE = tuple(aum()["base"])             # the bright point at the stone's foot (x, y)
HEART = tuple(aum()["heart"])           # the middle of the stone

frames = []
for f in sorted(glob.glob("artwork/source/aum_namah_shivaya/animation/03_0*.png")):
    a = np.asarray(Image.open(f).convert("RGB")).astype(np.float32) / 255
    if a.shape[:2] != (H, W):
        a = cv2.resize(a, (W, H), interpolation=cv2.INTER_LINEAR)
    frames.append(a)
assert len(frames) == 6, "expected artwork/source/aum_namah_shivaya/animation/03_00 … 03_05"
yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)


def luma(a):
    return 0.2126 * a[..., 0] + 0.7152 * a[..., 1] + 0.0722 * a[..., 2]


def outline(a):
    """The stone's outline, whatever the frame's brightness."""
    L = luma(a)
    L = np.clip(L / max(np.percentile(L[620:860, 400:624], 99.5), 0.05), 0, 1) ** 0.6
    g = cv2.GaussianBlur(L, (0, 0), 2)
    m = np.hypot(cv2.Sobel(g, cv2.CV_32F, 1, 0), cv2.Sobel(g, cv2.CV_32F, 0, 1))
    out = np.zeros_like(m)
    out[650:800, 430:600] = m[650:800, 430:600]
    return out


# --- align each frame's stone onto frame 5's: an affine fit to the outline, applied only around the stone
ref = outline(frames[5])
fall = np.exp(-((xx - HEART[0]) ** 2 + (yy - HEART[1]) ** 2) / (2 * 170.0 ** 2))
aligned = []
for i, a in enumerate(frames):
    warp = np.eye(2, 3, dtype=np.float32)
    if i != 5:
        _, warp = cv2.findTransformECC(ref, outline(a), warp, cv2.MOTION_AFFINE,
                                       (cv2.TERM_CRITERIA_EPS | cv2.TERM_CRITERIA_COUNT, 300, 1e-6), None, 5)
    sx = warp[0, 0] * xx + warp[0, 1] * yy + warp[0, 2]
    sy = warp[1, 0] * xx + warp[1, 1] * yy + warp[1, 2]
    mx = (xx + fall * (sx - xx)).astype(np.float32)
    my = (yy + fall * (sy - yy)).astype(np.float32)
    aligned.append(cv2.remap(a, mx, my, cv2.INTER_CUBIC, borderMode=cv2.BORDER_REFLECT))
    print(f"frame {i}: dome moved by {np.hypot(sx - xx, sy - yy)[740, 512]:.1f} px at its heart, "
          f"{np.hypot(sx - xx, sy - yy)[676, 512]:.1f} at its top")

# --- the stone (on frame 5): its dark core grown out to the rim's ridge, rows and columns filled
L5 = luma(aligned[5])
Ls = ndi.gaussian_filter(L5, 1.0)
core = Ls < 0.30
core[:660] = False; core[800:] = False; core[:, :445] = False; core[:, 580:] = False
lab, _ = ndi.label(core)
stone = lab == lab[740, 512]
cand = Ls < 0.55
cand[:655] = False; cand[800:] = False
for _ in range(14):
    stone |= ndi.binary_dilation(stone) & cand
for y in range(H):
    xs = np.where(stone[y])[0]
    if len(xs) > 3: stone[y, xs.min():xs.max() + 1] = True
for x in range(W):
    ys = np.where(stone[:, x])[0]
    if len(ys) > 3: stone[ys.min():ys.max() + 1, x] = True


# --- when each pixel moves on: light travels fastest through what is bright (geodesic distances over brightness)
def geodesic(L, seeds):
    small = ndi.zoom(ndi.gaussian_filter(L, 2.0), 0.5, order=1)
    cost = (small + 0.015) ** -0.9
    g, _ = MCP_Geometric(cost / cost.min()).find_costs(seeds)
    return ndi.zoom(g, (H / g.shape[0], W / g.shape[1]), order=1)


def pace(g):            # even pace: equal area per moment
    return np.argsort(np.argsort(g.ravel())).reshape(g.shape) / g.size


rng = np.random.default_rng(3)
wob = ndi.gaussian_filter(rng.standard_normal((H, W)), 30)
wob /= np.abs(wob).max()

top = 676               # the dome's top
# down the beam from the top to the dome, then about the stone; the sides a little after the centre
along = np.where(yy < top, 0.62 * yy / top, 0.62 + 0.18 * np.clip((yy - top) / 220, 0, 1))
down = np.clip(along + 0.2 * np.clip(np.abs(xx - HEART[0]) / 300, 0, 1) + 0.03 * wob, 0, 1)

foot = [(BASE[1] // 2, BASE[0] // 2)]
q = np.hypot((xx - BASE[0]) / 260, (yy - BASE[1]) / 70)
disk = np.clip(0.5 * pace(geodesic(luma(aligned[2]), foot)) / 0.25 + 0.5 * q / 3.0, 0, 1)
universe = pace(geodesic(L5, foot)) ** 0.85

# --- stars on frame 5: small bright points above their surroundings
tophat = L5 - ndi.grey_opening(L5, size=(7, 7))
amount = np.clip((tophat - 0.05) / 0.2, 0, 1)
amount[np.hypot(xx - HEART[0], yy - HEART[1]) < 160] = 0
amount[np.abs(xx - BASE[0]) < 6] = 0
blobs, n = ndi.label(ndi.binary_dilation(amount > 0, iterations=1))
star_id = np.concatenate([[0], rng.uniform(0.05, 1.0, n)])[blobs] * (amount > 0)
amount = ndi.gaussian_filter(amount, 0.6)


def save(name, a):
    Image.fromarray((np.clip(a, 0, 1) * 255 + 0.5).astype(np.uint8)).save(OUT + name)


# --- layers of light: the base, then what each frame adds over everything before it, in linear light, so the
# shader can lay them on additively, energy building on energy (frame 3 adds nothing over frame 2, so it is left out)
def linear(a):
    return np.where(a <= 0.04045, a / 12.92, ((a + 0.055) / 1.055) ** 2.4)


def srgb(a):            # stored sRGB-encoded so the sampler hands back linear light with 8-bit precision kept low
    a = np.clip(a, 0, 1)
    return np.where(a <= 0.0031308, a * 12.92, 1.055 * a ** (1 / 2.4) - 0.055)


def warm(d, before, clip=0.6):
    """Where the earlier frame's red is clipped (its bright points, white), the difference leaves a grey or teal fringe
    (a speck at the dome's top); there the added light takes the layer's own typical warm hue instead. For the energy
    entering (layer 1) the whole white-hot point at the dome's top is taken in (`clip` lower)."""
    w = np.array([0.2126, 0.7152, 0.0722])
    lum = d @ w
    hue = d / np.maximum(lum, 1e-6)[..., None]
    bright = (lum > np.percentile(lum, 99)) & (before[..., 0] < 0.3)
    typical = np.median(hue[bright], axis=0)
    fringe = (before[..., 0] > clip) & (hue[..., 1] / np.maximum(hue[..., 0], 1e-6) > typical[1] / typical[0] + 0.08)
    d = d.copy()
    d[fringe] = (typical * lum[..., None])[fringe]
    return d


K = [linear(a) for a in aligned]
layers = [K[0], warm(np.maximum(K[1] - K[0], 0), K[0], clip=0.25)]   # the base; the energy entering the stone
union = K[0].copy()
for i in [2, 4, 5]:                                   # the disk; the gathering glow; the universe
    layers.append(warm(np.maximum(K[i] - union, 0), union))
    union = np.maximum(union, K[i])
for i, a in enumerate(layers):
    save(f"awaken-{i}.png", srgb(a))
    print(f"layer {i}: mean light {a.mean():.4f}")
import os
if os.path.exists(OUT + "awaken-5.png"):
    os.remove(OUT + "awaken-5.png")
save("awaken-map.png", np.stack([down, disk, universe], -1))
save("awaken-marks.png", np.stack([ndi.gaussian_filter(stone.astype(np.float32), 1.0), star_id, amount], -1))
print(f"stone {stone.sum()} px, {n} stars")
