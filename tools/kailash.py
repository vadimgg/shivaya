"""Prepares "Shiva Shiva"'s third picture from the user's layers (artwork/source/shiva_shiva), for Chant/Graphics/Kailash.metal:
Kailash and its ranges in front; behind it the starry sky with the Milky Way; Shiva seated in it, coming in the user's
own stages (their frames of him appearing); a band of mist to drift over the ranges. Composed after the user's concept
(target_concept.png; user: "see if we can use it to compose the concept better").

Their place on the screen: Kailash is a Shivalinga, so it stands where Aum Namah Shivaya's linga stands: the bright
edge of its summit on the linga's crown (KindleRenderer: the linga's foot at Stage.kindleY, the Aum painting 1.15
screen heights tall). Every layer fills the screen's height like the Aum painting, so they line up on every phone.
What a move uncovers at an edge is the layer's own edge, mirrored and darkened. Shiva is placed and sized beside
Kailash as in the concept (his topknot then behind the chant's name on the start screen).

The layers (the user's, made with ChatGPT; artwork/source/shiva_shiva/mountains):
  - Kailash, its snowy front range and the dark foreground hills: three cut-outs on the concept's own canvas (PM-1, -3,
    -4), the ranges darkened to the concept's (fitted there: ×0.54, ×0.57); the fourth (PM-2, the foreground's ridge
    fading down) adds nothing the concept has, and is left out.
  - The sky and Shiva: sky-grid.jpeg, four aligned paintings (2 × 2).
    The first tile is the star field. Each remaining tile contributes the light and occlusion of one stage of
    the figure. The shader blends those stages as snow rises through the sky during the chant.

Writes shared/chant-assets/ (both apps bundle them):
  kailash-sky.png       the starry sky without its stars (display values), on the screen's canvas (1024 × 1536)
  kailash-shiva.png     Shiva at the user's second, third and fourth frame: rgb his light (added), alpha how much of the
  kailash-shiva2.png    sky he hides; composed as sky × (1 − alpha) + rgb, so that mixing two of them mixes the two
  kailash-shiva3.png    paintings
  kailash-stars.png     the stars apart: their light (rgb, display values over the sky) and each one's moment (alpha)
  kailash-mountain.png  Kailash and its ranges: rgb the painting as it is (its glow about the summit too, where it is
                        clear), alpha the mountain; composed as sky × (1 − alpha) + rgb
  kailash-mist.png      the mist band, seamless sideways (it drifts), at its size on the canvas; rgb its colour (filled
                        in where it is nearly clear: there ChatGPT left colour fringes), alpha how much is there
  kailash-halo.png      the snow blowing about Kailash's top: r a rim hugging its outline (more at the top and on the
                        windward side: the cloud of snow, from where the edge is white), b the upper edges' tight white glow below the summit (both none where the
                        ranges cover it); g thin white lines of light along the ridges of every layer
  kailash-snow-ridges.png  drifting snow coverage across the front ranges (r) and through the valley between them (g)

Run: .venv/bin/python tools/kailash.py [--sky-only]
An alternate --sky-grid writes to build/artwork/kailash-revision/layers by default.
"""
import argparse
from pathlib import Path

import cv2
import numpy as np
from PIL import Image

from shared_numbers import aum, kailash

D = "artwork/source/shiva_shiva/"
# Kailash and its ranges, back to front, each with its light (the ranges darkened to the concept's)
MOUNTAINS = [(D + "mountains/kailash.png", 0.9),    # Kailash (its peak as the concept's)
             (D + "mountains/midground.png", 0.54),   # its snowy front range
             (D + "mountains/foreground.png", 0.57)]   # the dark foreground hills
FRAMES = D + "sky-grid.jpeg"
TILAK_NEAR = (524, 525)                      # after resizing each tile to the canvas
EASE = 2.45                                  # their light eased to the concept's: x / (1 + EASE x)
SHIVA_SCALE = 0.74
SUMMIT_BELOW_TILAK = 139                     # canvas pixels from the third eye to the summit at Shiva's throat
LINES_BY_LAYER = (1.0, 0.8, 0.4)             # the thin lines of light on Kailash, its front range, the hills
MIST = D + "mist.png"
W, H = kailash()["canvas"]                   # the screen's canvas, as the app's (kailash.json)

# Aum's linga on the screen (KindleRenderer.swift, Stage.swift, the rim measured in awaken-rest.png)
AUM_FILL, AUM_BASE_Y, AUM_FOOT = 1.15, aum()["base"][1], 0.46
AUM_CROWN_Y = 679                        # the rim's crest at the linga's crown (image px of the Aum painting)
MIST_SCALE = 0.55                        # the mist band's size on the canvas
MIST_TOP = 640                           # its top edge on the canvas
MIST_SEAM = 300                          # px of its ends cross-faded to make it seamless (before scaling)


def to8(x):
    return (np.clip(x, 0, 1) * 255 + 0.5).astype(np.uint8)


def load(path):
    return np.asarray(Image.open(path)).astype(np.float32) / 255


def smoothstep(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0, 1)
    return t * t * (3 - 2 * t)


def moved(img, dy):
    """`img` moved up by `dy` px (down if negative); what it uncovers is its own edge, mirrored, darker as it goes."""
    out = img.copy()
    k = abs(dy)
    if k == 0:
        return out
    fade = (1 - 0.3 * np.linspace(0, 1, k, dtype=np.float32)).reshape((k,) + (1,) * (img.ndim - 1))
    if dy > 0:
        out[: H - k] = img[k:]
        out[H - k :] = img[H - 1 : H - 1 - k : -1] * fade
    else:
        out[k:] = img[: H - k]
        out[:k] = (img[:k][::-1] * fade)[::-1]
    return out


parser = argparse.ArgumentParser(description="Generate the layers used by the Kailash renderer.")
parser.add_argument("--sky-only", action="store_true", help="Write only the sky, stars and Shiva stages.")
parser.add_argument("--sky-grid", type=Path, help="Use an alternate four-panel sky and Shiva grid.")
parser.add_argument("--tilak-near", type=int, nargs=2, metavar=("X", "Y"), default=TILAK_NEAR,
                    help="Approximate third-eye position on the resized 1024 × 1536 tile.")
parser.add_argument("--tilak-at", type=float, nargs=2, metavar=("X", "Y"),
                    help="Place the third eye at these pixels on the rendered 1024 × 1536 canvas.")
parser.add_argument("--shiva-scale", type=float, default=SHIVA_SCALE, help="Scale the sky and Shiva together.")
parser.add_argument("--output-dir", type=Path, help="Write the generated layers to this directory.")
args = parser.parse_args()
tilak_x, tilak_y = args.tilak_near
if not (45 <= tilak_x <= W - 45 and 50 <= tilak_y <= H - 60):
    parser.error("--tilak-near is too close to the tile edge")
if not 0 < args.shiva_scale <= 2:
    parser.error("--shiva-scale must be greater than zero and at most 2")
output = args.output_dir or Path("build/artwork/kailash-revision/layers" if args.sky_grid else "shared/chant-assets")
output.mkdir(parents=True, exist_ok=True)

# ---- Kailash and its ranges, one over another (each ×its light); where none is, Kailash's own colour (its glow)
layers = [load(path) for path, _ in MOUNTAINS]
assert all(m.shape == (H, W, 4) for m in layers)
alpha = np.zeros((H, W), np.float32)
premul = np.zeros((H, W, 3), np.float32)
for m, (_, gain) in zip(layers, MOUNTAINS):
    a = m[..., 3:4]
    premul = premul * (1 - a) + m[..., :3] * gain * a
    alpha = alpha * (1 - a[..., 0]) + a[..., 0]
rgb = np.where(alpha[..., None] > 0.004, premul / np.maximum(alpha, 0.004)[..., None], layers[0][..., :3])
mountain = np.dstack([rgb, alpha]).astype(np.float32)

# ---- Kailash on the linga's crown: the bright edge of its summit (the top of its highest bright shape)
kailash = layers[0]                                                  # Kailash alone
soft = cv2.GaussianBlur(kailash[..., :3].mean(axis=2) * kailash[..., 3], (0, 0), 1.5)
_, blobs, stats, _ = cv2.connectedComponentsWithStats((soft > 0.45).astype(np.uint8), connectivity=8)
big = stats[1:][stats[1:, cv2.CC_STAT_AREA] > 500]                  # (its snowy foothills are larger)
summit_y = int(big[:, cv2.CC_STAT_TOP].min())
crown = AUM_FOOT + (AUM_CROWN_Y - AUM_BASE_Y) * AUM_FILL / aum()["canvas"][1]
raised = int(round(summit_y - crown * H))
print(f"Kailash's summit at painting y {summit_y}; the linga's crown at {crown:.4f} of the screen: raised {raised} px")
mountain = moved(mountain, raised)

# ---- The sky and Shiva: the user's four frames (the sky; Shiva faint, clearer, full), their light eased to the concept's
with Image.open(args.sky_grid or FRAMES) as image:
    grid = np.asarray(image.convert("RGB")).astype(np.float32) / 255
tile_h, tile_w = grid.shape[0] // 2, grid.shape[1] // 2
frames = [np.clip(cv2.resize(grid[y : y + tile_h, x : x + tile_w], (W, H), interpolation=cv2.INTER_CUBIC), 0, 1)
          for y in (0, tile_h) for x in (0, tile_w)]
frames = [f / (1 + EASE * f.mean(axis=2, keepdims=True)) for f in frames]
sky = frames[0]


def what_he_does(f):
    """What Shiva does to the sky in frame `f`: how much of it he hides (alpha) and his own light (rgb), such that
    sky × (1 − alpha) + rgb is `f`. Where the sky is too dark to tell what he hides, as nearby."""
    l0, lf = sky.mean(axis=2), f.mean(axis=2)
    sure = smoothstep(0.02, 0.06, l0)
    hides = np.clip((l0 - lf) / np.maximum(l0, 0.02), 0, 1)
    near = cv2.GaussianBlur(hides * sure, (0, 0), 10) / np.maximum(cv2.GaussianBlur(sure, (0, 0), 10), 1e-3)
    a = sure * hides + (1 - sure) * near
    return np.dstack([np.clip(f - sky * (1 - a[..., None]), 0, 1), a]).astype(np.float32)


stages = [what_he_does(f) for f in frames[1:]]
# where he is: wherever the full frame differs from the sky (his outline, hair, the nebula about his lap), filled in
differs = cv2.GaussianBlur(np.abs(frames[3] - sky).max(axis=2), (0, 0), 6)
where = cv2.dilate((differs > 0.012).astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (31, 31)))
_, lab, st, _ = cv2.connectedComponentsWithStats(where)
where = (lab == 1 + int(np.argmax(st[1:, cv2.CC_STAT_AREA]))).astype(np.float32)
where = cv2.GaussianBlur(where, (0, 0), 12)
stages = [st_ * where[..., None] for st_ in stages]
def tilak(img):
    """Find the center of the tilak's light near the supplied position."""
    x0, y0 = tilak_x - 45, tilak_y - 50
    l = cv2.GaussianBlur(img[..., :3].mean(axis=2), (0, 0), 1.5)[y0 : y0 + 110, x0 : x0 + 90]
    ys, xs = np.where(l > 0.7 * l.max())
    return xs.mean() + x0, ys.mean() + y0


tx, ty = tilak(np.clip(frames[3] - sky, 0, 1))
# Keep the painted Milky Way registered across all four stages.
to = args.tilak_at or (W / 2, summit_y - raised - SUMMIT_BELOW_TILAK)
scale = args.shiva_scale
place = np.float32([[scale, 0, to[0] - scale * tx], [0, scale, to[1] - scale * ty]])
stages = [cv2.warpAffine(cv2.GaussianBlur(st_, (0, 0), 0.4), place, (W, H), flags=cv2.INTER_LINEAR, borderValue=0)
          for st_ in stages]
sky = cv2.warpAffine(sky, place, (W, H), borderMode=cv2.BORDER_REFLECT)
print(f"Shiva and sky scaled to {scale:.0%}, with the tilak at ({to[0]:.0f}, {to[1]:.0f})")

# ---- The stars apart, each with its own moment
L = sky.max(axis=2)
median = cv2.medianBlur(to8(L), 7).astype(np.float32) / 255
n, labels, stats, _ = cv2.connectedComponentsWithStats((L - median > 0.028).astype(np.uint8), connectivity=8)
small = (stats[1:, cv2.CC_STAT_WIDTH] <= 7) & (stats[1:, cv2.CC_STAT_HEIGHT] <= 7)
point = np.concatenate([[False], small])
star_lab = np.where(point[labels], labels, 0).astype(np.float32)
star_lab = cv2.dilate(star_lab, np.ones((5, 5), np.uint8)).astype(np.int32)    # with their glow
star_mask = (star_lab > 0).astype(np.uint8)


def starless(img):
    filled = cv2.inpaint(to8(img), star_mask, 3, cv2.INPAINT_TELEA).astype(np.float32) / 255
    return np.where(star_mask[..., None] > 0, filled, img)


sky_clear = starless(sky)
star_light = np.maximum(sky - sky_clear, 0) * star_mask[..., None]
rng = np.random.default_rng(5)
ids = np.concatenate([[0], rng.uniform(1 / 255, 1, n - 1)]).astype(np.float32)
star_id = np.where(star_lab > 0, ids[star_lab], 0)
print(f"{int(point.sum())} points of light blink; {int((~point[1:]).sum())} larger wisps stay in the sky")
Image.fromarray(to8(sky_clear)).save(output / "kailash-sky.png")
for name, st_ in zip(("shiva", "shiva2", "shiva3"), stages):
    Image.fromarray(to8(st_)).save(output / f"kailash-{name}.png")
Image.fromarray(np.dstack([to8(star_light), to8(star_id)])).save(output / "kailash-stars.png")
if args.sky_only:
    raise SystemExit(0)

# ---- The mist: its colour filled in where it is nearly clear (from where it is there), its ends cross-faded so it
# repeats sideways without a seam, then sized for the canvas
mist = load(MIST)
rgb, a = mist[..., :3], mist[..., 3]
trust = smoothstep(0.3, 0.6, a)[..., None]
fill = cv2.GaussianBlur(rgb * trust, (0, 0), 25) / np.maximum(cv2.GaussianBlur(trust[..., 0], (0, 0), 25), 1e-4)[..., None]
rgb = rgb * trust + fill * (1 - trust)
rgba = np.dstack([rgb, a])
period = rgba.shape[1] - MIST_SEAM
t = smoothstep(0, 1, np.linspace(0, 1, MIST_SEAM, dtype=np.float32))[None, :, None]
seamless = rgba[:, :period].copy()
seamless[:, :MIST_SEAM] = rgba[:, period:] * (1 - t) + rgba[:, :MIST_SEAM] * t
# the painted band is cut off at its foot, where it is densest: it thins out over its lower two thirds, and fades at its top
rows = np.linspace(0, 1, seamless.shape[0], dtype=np.float32)[:, None]
seamless[..., 3] *= smoothstep(1.0, 0.35, rows) ** 1.5 * smoothstep(0.0, 0.12, rows)
mw, mh = int(round(period * MIST_SCALE)), int(round(rgba.shape[0] * MIST_SCALE))
seamless = cv2.resize(seamless, (mw, mh), interpolation=cv2.INTER_AREA)
print(f"the mist: {mw} × {mh} px from canvas y {MIST_TOP} (Kailash.metal's MIST_SIZE, MIST_TOP)")

# ---- The snow blowing about Kailash's top (user: "there is a halo, glow on top of kailash that helps blend the origin of
# the effect better, like there is some snow blowing around there but doesn't quite blow away from the mountain"),
# measured on the concept (outside its outline, over ours): ~+50/255 at the outline, +30 at 15 px, +10 at 40 px, all
# along it, more at the top and on the windward (left) side. Writes a rim hugging the outline (r), weighted so; none
# where the ranges in front cover Kailash.
yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
k_alpha = moved(kailash, raised)[..., 3]
inside = (k_alpha > 0.5).astype(np.uint8)
sd = np.where(inside > 0, -cv2.distanceTransform(inside, cv2.DIST_L2, 5), cv2.distanceTransform(1 - inside, cv2.DIST_L2, 5))
tops = np.where(inside.any(axis=0), inside.argmax(axis=0), H)
summit_x, summit_top = float(np.argmin(tops)), float(tops.min())
to_tip = np.hypot(xx - summit_x, yy - summit_top)
weight = (0.6 + 0.6 * np.exp(-to_tip / 120)) * (1.0 + 0.3 * np.tanh((summit_x - xx) / 60))   # the top; windward
front = np.zeros((H, W), np.float32)                                    # the ranges in front of Kailash
for m in layers[1:]:
    front = front * (1 - m[..., 3]) + m[..., 3]
front = moved(np.dstack([front] * 4), raised)[..., 0]
# the cloud of snow rises from where the edge is white (user: "detect the white areas in the edges to get the origin
# points of this effect … it comes from white areas - where the snow is"): the snow within 6 px inside the outline,
# and at each px how much of the edge near it is snow (over ~12 px close by, ~35 px further out), its falloff from
# the outline as fitted to the concept
k_layer = moved(kailash, raised)
band = ((inside > 0) & (sd > -6)).astype(np.float32)
edge_snow = band * np.clip((k_layer[..., :3].mean(axis=2) * MOUNTAINS[0][1] - 0.3) / 0.4, 0, 1)
near_snow = np.clip(cv2.GaussianBlur(edge_snow, (0, 0), 12) / np.maximum(cv2.GaussianBlur(band, (0, 0), 12), 1e-3), 0, 1)
far_snow = np.clip(cv2.GaussianBlur(edge_snow, (0, 0), 35) / np.maximum(cv2.GaussianBlur(band, (0, 0), 35), 1e-3), 0, 1)
out, inn = np.maximum(sd, 0), np.minimum(sd, 0)                      # (each side's distance, so neither overflows)
rim = np.where(sd >= 0, near_snow * np.exp(-out / 10) + 0.35 * far_snow * np.exp(-out / 35), near_snow * np.exp(inn / 4)) / 1.35
# and the upper edges of both slopes glowing white just below the summit, as in the concept: a tight edge (b)
edge = np.where(sd >= 0, np.exp(-out / 7), np.exp(inn / 2)) * np.exp(-to_tip / 150)   # (the edge melting into the snow's veil)
# the thin white lines of light picking out the ridges, as the concept has them (user: "notice there are places in
# the picture with thin white glow line to create highlights"): each layer's top outline, where it stands against what
# is behind it, and the bright ridges painted within it (where it curves most across a bright line, at 1.3 px), the
# stronger of them; Kailash's most, its front range's less, the dark hills' faint; none where a layer in front covers
# them (g, unweighted by the rest)
def ridges(lum, sigma):
    g = cv2.GaussianBlur(lum, (0, 0), sigma)
    dxx, dyy = cv2.Sobel(g, cv2.CV_32F, 2, 0, ksize=3), cv2.Sobel(g, cv2.CV_32F, 0, 2, ksize=3)
    dxy = cv2.Sobel(g, cv2.CV_32F, 1, 1, ksize=3)
    across = 0.5 * (dxx + dyy - np.sqrt((dxx - dyy) ** 2 + 4 * dxy * dxy))      # the most negative curvature
    return np.clip(-across, 0, None) * sigma ** 2


lines = np.zeros((H, W), np.float32)
cover = np.zeros((H, W), np.float32)                                    # what is in front, front to back
for m, (_, gain), strength in reversed(list(zip(layers, MOUNTAINS, LINES_BY_LAYER))):
    a = m[..., 3]
    lum = m[..., :3].mean(axis=2) * gain
    solid = (a > 0.5).astype(np.uint8)
    top = (solid > 0) & (np.roll(solid, 2, axis=0) == 0)
    outline = np.clip(cv2.GaussianBlur(top.astype(np.float32), (0, 0), 0.6) * 2.2, 0, 1)
    outline *= 0.35 + 0.65 * np.clip(lum / 0.6, 0, 1)
    r = ridges(lum, 1.3) * a
    r = np.clip((r / (np.percentile(r[a > 0.5], 99.5) + 1e-6) - 0.5) / 0.5, 0, 1) * np.clip(lum / 0.5, 0.2, 1)
    lines = np.maximum(lines, np.maximum(outline, r) * strength * (1 - cover))
    cover = cover + (1 - cover) * a
lines = moved(np.dstack([lines] * 4), raised)[..., 0]
halo = np.dstack([rim * weight, np.zeros_like(rim), edge, np.ones_like(rim)]) * (1 - front)[..., None]
halo[..., 1] = lines
halo[..., 3] = 1
print(f"snow blows about Kailash's top (summit at canvas ({summit_x:.0f}, {summit_top:.0f}))")

# Give the moving flakes room above and below each crest. The nearer hills cover the far range's snow.
snow_ridges = np.zeros_like(front)
range_opacity = [moved(layer[..., 3], raised) for layer in layers[1:]]
ridge_offsets = []
for opacity, gain in zip(range_opacity, (0.58, 1.0)):
    solid = opacity > 0.5
    crest = np.where(solid.any(axis=0), solid.argmax(axis=0), H)
    below = yy - crest
    ridge_offsets.append(below)
    drift = smoothstep(-43, 28, below) * (1 - smoothstep(74, 174, below))
    snow_ridges = snow_ridges * (1 - opacity) + gain * drift
snow_ridges = cv2.GaussianBlur(snow_ridges, (0, 0), 7)

# The low current lies below the taller ridge and tapers off underneath the nearest one.
below_far, below_near = ridge_offsets
valley = smoothstep(7, 54, below_far) * smoothstep(-151, -56, below_near)
valley *= 1 - smoothstep(-24, 2, below_near)
valley = cv2.GaussianBlur(valley, (0, 0), 6) * (1 - range_opacity[-1])
snow_masks = np.dstack((snow_ridges, valley, np.zeros_like(valley)))
snow_masks = cv2.resize(snow_masks, (W // 4, H // 4), interpolation=cv2.INTER_AREA)

Image.fromarray(to8(mountain)).save(output / "kailash-mountain.png")
Image.fromarray(to8(seamless)).save(output / "kailash-mist.png")
Image.fromarray(to8(halo)).save(output / "kailash-halo.png")
Image.fromarray(to8(snow_masks)).save(output / "kailash-snow-ridges.png")
print("wrote kailash-sky, -shiva, -shiva2, -shiva3, -stars, -mountain, -mist, -halo, -snow-ridges.png")
