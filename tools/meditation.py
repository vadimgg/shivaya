"""Prepares "Shiva Shiva"'s picture from the user's painting, "Cosmic Shiva Meditation in Violet Nebula", and the
layers ChatGPT cut from it (artwork/reference/shiva_shiva/version_02):

    01 sky · 02 stars · 03 galaxies · 04 aura          the cosmos and the light about him (light layers on black)
    05 awakened aura                                    the light the chant brings (new, on black)
    Glowing Indigo Cloud Banks (the 3rd clouds)         the clouds, before the rock
    08 rock · 07 shiva                                  still, before it all

(06, the awakened rim light, lay well inside his outline: the light on his edges is made from his outline instead.)
The layers line up with the painting already (checked: within a third of a px). Wherever something never moves, or
moves only a few px, the screen shows the painting's own pixels: Shiva and the rock are the painting cut out by their
layers' outlines, and so are the clouds where they can be seen (ChatGPT's clouds fill in only behind the rock). The
cosmos behind is ChatGPT's (it must continue behind everything, as the nebula flows), graded to the painting and
corrected by the painting's own light, so that at rest the picture is the painting.

Composed as the layers were made, in display (sRGB-encoded) values: light layers added, the rest laid over.

    .venv/bin/python tools/meditation.py            (~10 s) → artwork/archive/shiva-meditation/resources/meditation-*.png, meditation.json
    .venv/bin/python tools/meditation.py --check    also writes build/artwork/meditation-check.png: painting | at rest | awakened
"""
import glob, json, os, sys
from pathlib import Path
import cv2
import numpy as np
from PIL import Image
from scipy import ndimage
from scipy.spatial import cKDTree

SRC = "artwork/reference/shiva_shiva/version_02/"
PAINTING = "artwork/reference/shiva_shiva/Cosmic Shiva Meditation in Violet Nebula.png"
OUT = "artwork/archive/shiva-meditation/resources/"


def load(name):
    files = glob.glob(SRC + name)
    assert len(files) == 1, f"expected one {SRC}{name}, found {files}"
    img = np.asarray(Image.open(files[0]).convert("RGBA")).astype(np.float32) / 255
    assert img.shape[:2] == (H, W), f"{name} is {img.shape[1]}×{img.shape[0]}, not the painting's {W}×{H}"
    return img


painting = np.asarray(Image.open(PAINTING).convert("RGB")).astype(np.float32) / 255
H, W = painting.shape[:2]
sky = load("01_sky.png")[..., :3]
stars = load("02_stars.png")[..., :3]
galaxies = load("03_galaxies.png")[..., :3]
aura = load("04_aura.png")[..., :3]
awake = load("05_awakened_aura.png")[..., :3]
painted_a = load("07_shiva.png")[..., 3]                  # the painting's Shiva, as ChatGPT cut it
rock = load("08_rock.png")
clouds = load("Glowing Indigo Cloud Banks.png")
for a in (painted_a, rock[..., 3], clouds[..., 3]):          # the painted layers are opaque at 253–254, not 255
    a /= max(float(a.max()), 1e-6)

lum = lambda c: c @ np.float32([0.299, 0.587, 0.114])
yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)


def smoothstep(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0, 1)
    return t * t * (3 - 2 * t)


def to8(x):
    return (np.clip(x, 0, 1) * 255 + 0.5).astype(np.uint8)


def bleed(rgb, a):
    """Carries each edge's colour out into the transparent pixels, so filtering at the edge doesn't pull in black."""
    solid = (a > 0.02).astype(np.uint8)
    _, labels = cv2.distanceTransformWithLabels(1 - solid, cv2.DIST_L2, 5, labelType=cv2.DIST_LABEL_PIXEL)
    ys, xs = np.nonzero(solid)
    nearest = np.zeros((labels.max() + 1, 3), np.float32)
    nearest[labels[ys, xs]] = rgb[ys, xs]
    return np.where(solid[..., None] > 0, rgb, nearest[labels])


placement = {}


def write(name, img, crop=True, rgba=None):
    """Writes a layer, cropped to where it has anything (with a margin), and where its top left sits."""
    x0 = y0 = 0
    if crop:
        seen = (img[..., 3] if img.shape[2] == 4 else img.max(2)) > 0.5 / 255
        ys, xs = np.nonzero(seen)
        x0, y0 = max(int(xs.min()) - 4, 0), max(int(ys.min()) - 4, 0)
        x1, y1 = min(int(xs.max()) + 5, W), min(int(ys.max()) + 5, H)
        img = img[y0:y1, x0:x1]
        placement[name] = [x0, y0]
    mode = "RGBA" if img.shape[2] == 4 else "RGB"
    Image.fromarray(to8(img), mode).save(f"{OUT}meditation-{name}.png", optimize=True)
    print(f"  meditation-{name}.png {img.shape[1]}×{img.shape[0]}" + (f" at {[x0, y0]}" if crop else ""))


ellipse = lambda k: cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (k, k))

# ---- Shiva: the simpler figure the user had ChatGPT make (2026-12-01: hair bound, no moon), the plain panel of the
# chakra grid (artwork/reference/shiva_shiva/shiva_chakras, its panels upscaled by tools/upscale_grid.py; the other panels are
# his light), in place of the painting's. Cut out from the panel's flat background, laid where the painting's sits,
# his knees as wide as the figure before (his lap and hands on the painting's), and darkened to the painting's Shiva:
# his tones matched to theirs, quantile by quantile, and their colour. (Before it: "Serene Indigo Shiva in Meditation",
# chosen 2026-11-30 for his expression, at ×0.44.)

def dark_lines(l):
    """How much darker each px is than the light about it, in lines up to ~10 px wide."""
    return cv2.GaussianBlur(cv2.morphologyEx(l, cv2.MORPH_CLOSE, ellipse(11)), (0, 0), 1) - l


CHAKRAS = "artwork/reference/shiva_shiva/shiva_chakras/upscaled/Shiva’s Four Stages of Illumination v01/"


def from_panel(path):
    """A figure cut out of a panel's flat background (its border's colour): where the panel stands apart from it in
    colour, softly, or carries his blue (his deepest shadows are nearly the background's grey, but blue: the gaps by
    his arms and inside his fingers' circles are grey); specks of the background's grain dropped and pinholes in him
    closed; the colour at his edges unmixed from the background showing through."""
    p = np.asarray(Image.open(path).convert("RGB")).astype(np.float32) / 255
    border = np.concatenate([p[:8].reshape(-1, 3), p[-8:].reshape(-1, 3), p[:, :8].reshape(-1, 3), p[:, -8:].reshape(-1, 3)])
    bg = np.median(border, 0)
    d = np.sqrt(((p - bg) ** 2).sum(-1))
    blue = cv2.GaussianBlur(p[..., 2] - p[..., :2].max(-1), (0, 0), 1.0) - (bg[2] - bg[:2].max())
    a = np.maximum(smoothstep(0.012, 0.04, cv2.GaussianBlur(d, (0, 0), 0.6)), smoothstep(0.008, 0.018, blue))
    n, lab, st, _ = cv2.connectedComponentsWithStats((a > 0.5).astype(np.uint8), connectivity=8)
    keep = np.zeros(n, bool)
    keep[1:] = st[1:, cv2.CC_STAT_AREA] > 400                          # him, not the grain
    body = keep[lab]
    n, lab, st, _ = cv2.connectedComponentsWithStats((~body).astype(np.uint8), connectivity=4)
    holes = np.isin(lab, np.nonzero(st[:, cv2.CC_STAT_AREA] < 150)[0])  # pinholes; the gaps by his arms stay
    soft = cv2.dilate(body.astype(np.uint8), ellipse(5)) > 0
    a = np.where(holes, 1.0, a * soft)
    # his outline drawn thin and dark (unseen on the dark panel, a dark seam against a bright sky): the edge drawn in
    # past it, by ~2 px
    a = cv2.GaussianBlur(cv2.erode(a, ellipse(5)), (0, 0), 0.7)
    # within him, solid: a shadow nearly the background's grey (under his chin) came out half clear, and the edge drawn
    # in widened it, the sky showing through it once lit; ~5 px in from his outline, nothing of him is clear
    inner = cv2.erode((body | holes).astype(np.uint8), ellipse(11)).astype(np.float32)
    a = np.maximum(a, cv2.GaussianBlur(inner, (0, 0), 1.0))
    own = np.clip((p - (1 - np.clip(a, 0.15, 1))[..., None] * bg) / np.clip(a, 0.15, 1)[..., None], 0, 1)
    return np.dstack([np.where((a > 0.02)[..., None], own, 0), a]).astype(np.float32)


src = from_panel(CHAKRAS + "1-plain.png")
sa_ = src[..., 3]
foot = int(np.nonzero(sa_.max(1) > 0.5)[0][-1])
lap = np.nonzero(sa_[foot - 150] > 0.5)[0]
knees = np.nonzero(sa_.max(0) > 0.5)[0]
FIG_SCALE, FIG_FOOT, FIG_CX = 465.0 / (knees[-1] - knees[0]), 1104, 474   # knees 465 px apart, as before
small = cv2.resize(np.dstack([src[..., :3] * sa_[..., None], sa_]), None, fx=FIG_SCALE, fy=FIG_SCALE,
                   interpolation=cv2.INTER_AREA)
M = np.float32([[1, 0, FIG_CX - (lap.min() + lap.max()) / 2 * FIG_SCALE], [0, 1, FIG_FOOT - foot * FIG_SCALE]])
placed = cv2.warpAffine(small, M, (W, H), flags=cv2.INTER_LINEAR, borderValue=(0, 0, 0, 0))
shiva_a = smoothstep(0.35, 0.8, placed[..., 3])
figure = np.clip(placed[..., :3] / np.maximum(placed[..., 3:], 1e-4), 0, 1)
theirs = painting[cv2.erode((painted_a > 0.5).astype(np.uint8), ellipse(7)) > 0]
his = shiva_a > 0.9
fl = lum(figure)
q = np.linspace(0, 1, 201)
toned = np.interp(fl, np.quantile(fl[his], q), np.quantile(lum(theirs), q))
figure = np.clip(figure * (toned / np.maximum(fl, 1e-4))[..., None], 0, 1)
balance = theirs.mean(0) / np.maximum(figure[his].mean(0), 1e-4)
figure = np.clip(figure * (balance / lum(balance[None])[0]), 0, 1)
# still lighter than the painting's to the eye (its light lies on his face and chest, theirs on the outline): darker
# within, as backlit, his outline keeping its light
within = cv2.distanceTransform((shiva_a > 0.5).astype(np.uint8), cv2.DIST_L2, 5)
figure *= (0.55 + 0.45 * np.exp(-within / 9))[..., None]
print(f"  Shiva: ×{FIG_SCALE}, his foot at y {FIG_FOOT}; toned to the painting's (median {np.median(lum(theirs)) * 255:.0f}/255)")

# ---- His prana, as ChatGPT painted it in the grid's other panels: what each adds to the plain one, in linear light
# (its faint veins; its four points: navel, solar plexus, throat, third eye; both, painted fuller), laid exactly as the
# figure is. Taken at the
# panels' own size, where they line up (the upscaled panels each carry a little invented grain of their own), and
# enlarged smoothly: it is soft light, and at the figure's scale the panels' own size is already ~his.
_lin = lambda c: np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)
_srgb = lambda c: np.where(c <= 0.0031308, c * 12.92, 1.055 * np.clip(c, 0, None) ** (1 / 2.4) - 0.055)


def panel_light(name):
    o = lambda n: np.asarray(Image.open(CHAKRAS + "original/" + n).convert("RGB")).astype(np.float32) / 255
    light = np.clip(_lin(o(name)) - _lin(o("1-plain.png")), 0, 1)
    m = light.max(-1, keepdims=True)
    light *= np.clip((m - 0.003) / (m + 1e-6), 0, 1)                  # the panels' faint grain, dropped
    light = cv2.resize(light, (src.shape[1], src.shape[0]), interpolation=cv2.INTER_CUBIC).clip(0, 1)
    light = cv2.resize(light, None, fx=FIG_SCALE, fy=FIG_SCALE, interpolation=cv2.INTER_AREA)
    return cv2.warpAffine(light, M, (W, H), flags=cv2.INTER_LINEAR) * shiva_a[..., None]


# none on his clothes: the cloth from his waistband over his lap (his hands, at the sides, are skin)
clothes = smoothstep(955, 970, yy) * np.maximum(1 - smoothstep(130, 150, np.abs(xx - FIG_CX)), smoothstep(995, 1015, yy))
veins_light, points_light, full_light = (panel_light(n) * (1 - clothes)[..., None]
                                         for n in ("2-veins.png", "3-points.png", "4-full.png"))
print(f"  his prana from the grid: veins up to {veins_light.max():.2f}, points {points_light.max():.2f}, "
      f"full {full_light.max():.2f} (linear)")

# ---- What the painting's figure covered: his loose hair in ChatGPT's aura layer (the thin dark lines there and in the
# painting alike, joined to him) and his figure itself, both to be filled in behind the new figure

off_painted = cv2.distanceTransform((painted_a < 0.5).astype(np.uint8), cv2.DIST_L2, 5)
strand = (smoothstep(0.02, 0.07, dark_lines(lum(painting))) * smoothstep(0.015, 0.05, dark_lines(lum(aura)))
          * (1 - smoothstep(70, 130, off_painted)))
_, parts = cv2.connectedComponents(((painted_a > 0.5) | (strand > 0.4)).astype(np.uint8), connectivity=8)
old_hair = np.isin(parts, np.unique(parts[painted_a > 0.5])) & (painted_a < 0.5)

# ---- What never moves, as painted (for grading the rest to the painting): the painting's Shiva on his rock

still_a = 1 - (1 - painted_a) * (1 - rock[..., 3])

# ---- Behind him the aura continues: the painting's figure and his loose hair filled in, so that about the new
# figure, and as the light sways a few px, no trace of them shows. The same for the awakened aura (painted with his
# figure lit).

behind = cv2.dilate(((painted_a > 0.3) | old_hair).astype(np.uint8), ellipse(7))


def filled(light):
    return cv2.inpaint(to8(light), behind * 255, 9, cv2.INPAINT_TELEA).astype(np.float32) / 255


aura = filled(aura)
awake = filled(awake)

# ---- The cosmos graded to the painting: where nothing stands before it, the nebula and its aura (light added) are
# fitted to the painting (least squares), and what is left, its broad light only, is carried by the nebula, so that
# at rest the painting is what's seen (fine detail is ChatGPT's: it flows)

open_ = (still_a < 0.02) & (clouds[..., 3] < 0.02)
fixed = stars + galaxies
A = np.stack([sky[open_].ravel(), aura[open_].ravel()], 1)
b = (painting - fixed)[open_].ravel()
(k_sky, k_aura), *_ = np.linalg.lstsq(A, b, rcond=None)
print(f"graded: nebula ×{k_sky:.3f}, aura ×{k_aura:.3f}")
sky *= k_sky
aura = np.clip(aura * k_aura, 0, 1)
cosmos = np.clip(sky + fixed + aura, 0, 1)


def broad(x, where, sigma):
    """`x`'s broad light where `where`, spread smoothly beyond it (a normalised blur), fading out away from it."""
    w = where.astype(np.float32)
    num = cv2.GaussianBlur(x * w[..., None], (0, 0), sigma).reshape(x.shape)
    den = cv2.GaussianBlur(w, (0, 0), sigma)[..., None]
    return num / np.maximum(den, 1e-3) * smoothstep(0.02, 0.3, den)


# The clouds: the painting's own where they're seen, ChatGPT's behind the rock. Their outline at the top follows the
# clouds themselves, not ChatGPT's cut through the open sky above them (which carried a strip of sky): within its top
# band, a cloud is where the painting stands apart from the cosmos behind, smoothed. Found twice: the cosmos is
# corrected by the painting where it's open, which the outline decides.

top_d = cv2.distanceTransform((clouds[..., 3] > 0.5).astype(np.uint8), cv2.DIST_L2, 5)
inside = smoothstep(55, 95, top_d)                      # deep within the clouds, ChatGPT's outline holds
# Where the aura's light is much of what's seen, its share of the correction goes to the aura (it is the aura's light
# that's off), so that as the aura dims and brightens through a session its colour holds (left with the nebula, the
# correction turned the dimmed aura olive).
# The rest of the correction doesn't turn with the sky: it is the painting's light about him, held still (its own
# texture, signed, `meditation-light.png`), and broader (σ 18 px), so that as the sky turns no imprint of the
# painting's finer shapes stays behind. (Turning with the sky, it carried pale blobs of the painting's figure's hands
# out into the open; kept off them, it left dark ones.)
graded_sky, graded_aura = sky, aura
auras = smoothstep(0.03, 0.15, lum(cv2.GaussianBlur(aura, (0, 0), 4)))[..., None]
held_light = np.zeros_like(sky)
for _ in range(2):
    aura = np.clip(graded_aura + broad(painting - cosmos, open_, 7) * auras, 0, 1)
    held_light = broad(painting - np.clip(graded_sky + fixed + aura, 0, 1), open_, 18) * (1 - auras)
    corrected = np.clip(graded_sky + held_light + fixed + aura, 0, 1)
    apart = np.sqrt(((cv2.GaussianBlur(painting, (0, 0), 1.2) - cv2.GaussianBlur(corrected, (0, 0), 1.2)) ** 2).sum(2))
    key = cv2.GaussianBlur(smoothstep(0.035, 0.11, apart), (0, 0), 2.0)
    clouds_a = clouds[..., 3] * np.maximum(key, inside)
    clouds_a = np.where(still_a > 0.98, clouds[..., 3], clouds_a)   # beneath the rock, as ChatGPT cut it
    open_ = (still_a < 0.02) & (clouds_a < 0.05)
cosmos = corrected
sky = graded_sky

# ---- The stars apart, each with its own moment to twinkle (alpha): every star's pixels share it. Only points are
# stars: ChatGPT's stars layer also holds the nebula's fine threads of light, which stay with the nebula (in the sky
# texture; turned away from it they wriggled across the dark like worms), and so does the faint light belonging to no
# star.

starlum = lum(stars)
n, labels, stats, centres = cv2.connectedComponentsWithStats((starlum > 0.05).astype(np.uint8), connectivity=8)
# a thread comes as a chain of dots a few px apart, each like a star; a star stands apart (in the densest sky a few
# stars have a neighbour that near too, and stay: some stars still, some turning, reads as depth)
near = cKDTree(centres[1:]).query_ball_point(centres[1:], r=9)
alone = np.array([len(x) <= 2 for x in near])
point = np.concatenate([[False], alone & (stats[1:, cv2.CC_STAT_WIDTH] <= 7) & (stats[1:, cv2.CC_STAT_HEIGHT] <= 7)])
spots = np.zeros((H, W), np.float32)
spots[centres[1:, 1].astype(int), centres[1:, 0].astype(int)] = 1
labels = np.where(point[labels], labels, 0)
labels = cv2.dilate(labels.astype(np.float32), np.ones((5, 5), np.uint8)).astype(np.int32)   # with their glow
threads = stars * (labels == 0)[..., None]
stars = stars * (labels > 0)[..., None]
rng = np.random.default_rng(3)
ids = np.concatenate([[0], rng.uniform(1 / 255, 1, n - 1)]).astype(np.float32)
star_id = np.where(labels > 0, ids[labels], 0)
print(f"  {int(point.sum())} stars turn; {int((~point[1:]).sum())} dots of the nebula's threads stay with it")


# ---- The heavens turn about him (Meditation.metal's SKY_TURN), the nebula and the starry space below the rock as one
# sky: there the painting's own (less its stars, which turn apart in their own field), and the clouds keep only their
# banks beside him. The nebula's threads of light turn with it.

below = smoothstep(1290, 1410, yy)[..., None]
seen_below = below * (1 - still_a[..., None])
sky = np.clip((sky + threads) * (1 - seen_below) + np.clip(painting - stars, 0, 1) * seen_below, 0, 1)
held_light = held_light * (1 - seen_below)
clouds_a = clouds_a * (1 - below[..., 0])
cosmos = np.clip(sky + held_light + stars + galaxies + aura, 0, 1)


def unmixed(over_what, a):
    """Where a layer is only partly there (soft edges, fine hair), its own colour: the painting there less the light
    behind showing through. Else, dimmed with the layer, the light behind would be held in it (as a pale lace about
    his hair, the aura being dimmer in the dark)."""
    k = np.clip(a, 0.15, 1)[..., None]
    own = np.clip((painting - (1 - k) * over_what) / k, 0, 1)
    return np.where(((a > 0.02) & (a < 0.98))[..., None], own, painting)


clouds_rgb = np.where((still_a < 0.98)[..., None], unmixed(cosmos, clouds_a), clouds[..., :3])
# where the painting's figure was, the clouds and their outline about it carried in (what ChatGPT left behind him
# showed beside the new figure's knees as a dark ghost of the old ones)
gone = (cv2.dilate((painted_a > 0.2).astype(np.uint8), ellipse(11)) > 0).astype(np.uint8) * 255
clouds_rgb = cv2.inpaint(to8(clouds_rgb), gone, 9, cv2.INPAINT_TELEA).astype(np.float32) / 255
carried = cv2.inpaint(to8(clouds_a), gone, 9, cv2.INPAINT_TELEA).astype(np.float32) / 255
clouds_a = np.where(gone > 0, smoothstep(0.5, 0.9, carried), clouds_a)   # where mostly sky about it, sky
rock_rgb = unmixed(cosmos * (1 - clouds_a[..., None]) + clouds_rgb * clouds_a[..., None], still_a)
# where the painting's figure sat on the rock, the rock about it carried in (its lap's corners show beside the new one)
under = (cv2.dilate((painted_a > 0.2).astype(np.uint8), ellipse(7)) > 0) & (rock[..., 3] > 0.5)
rock_rgb = cv2.inpaint(to8(rock_rgb), under.astype(np.uint8) * 255, 7, cv2.INPAINT_TELEA).astype(np.float32) / 255

# ---- What never moves now: the new figure on the rock
rock_a = rock[..., 3]
still_a = shiva_a + rock_a * (1 - shiva_a)
still_rgb = (figure * shiva_a[..., None] + rock_rgb * (rock_a * (1 - shiva_a))[..., None]) / np.maximum(still_a, 1e-4)[..., None]
seen_still = still_a > 0.004
err = np.abs(cosmos - painting).mean(2)[open_] * 255
print(f"the cosmos at rest against the painting, where nothing stands before it: {err.mean():.1f}/255 on average")

# ---- The light the chant brings. The awakened aura is lavender-blue to white, as the aura's own light (ChatGPT
# painted its heart yellow-green, like a heat map); the small dark marks it left where the star and the rings' lights
# are (it took them away rather than adding) are closed over.

y = cv2.morphologyEx(lum(awake), cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (11, 11)))
y = cv2.GaussianBlur(y, (0, 0), 1.0)
tint = lambda lo, hi, s: lo + (hi - lo) * s[..., None]
awake = y[..., None] * tint(np.float32([0.46, 0.52, 1.0]), np.float32([0.93, 0.91, 1.0]), smoothstep(0.25, 0.8, y))

# The light on his edges: ChatGPT's lay well inside his outline, a smudged band. Instead, the light behind him (the
# aura, awakened) caught along his outline, thin, brightest where the light behind is. (Not on his loose hair: lit,
# its finest strands broke up into glitter. They stay dark against the light.)

inward = cv2.distanceTransform((shiva_a > 0.5).astype(np.uint8), cv2.DIST_L2, 5)
edge = np.where(shiva_a > 0.5, np.exp(-np.maximum(inward - 0.5, 0) / 1.6), smoothstep(0.1, 0.5, shiva_a))
backlight = broad((lum(aura) + lum(awake))[..., None], shiva_a < 0.3, 6)[..., 0]
rim = (edge * backlight)[..., None] * np.float32([0.84, 0.86, 1.0])
rim /= max(float(np.percentile(rim[rim > 0.01], 99.5)), 1e-6)
rim[yy > 1100] = 0                                      # not on the rock

# His outline, for his living aura (Meditation.metal's livingAura): how far each px lies outside his figure (red, up to
# FIG_OUT px) and inside it (green, up to FIG_IN px), about him with room for the aura to rise. Only his figure, not
# the rock (the shader fades the aura out below his seat).
FIG_OUT, FIG_IN, FIG_ROOM = 127.0, 31.0, 150
solid = shiva_a > 0.5
outside = cv2.distanceTransform((~solid).astype(np.uint8), cv2.DIST_L2, cv2.DIST_MASK_PRECISE)
inside = cv2.distanceTransform(solid.astype(np.uint8), cv2.DIST_L2, cv2.DIST_MASK_PRECISE)
# to the outline itself (between the last px in and the first out), smoothed a little so the light follows it softly
outside = cv2.GaussianBlur(np.maximum(outside - 0.5, 0), (0, 0), 0.7)
inside = cv2.GaussianBlur(np.maximum(inside - 0.5, 0), (0, 0), 0.7)
fys, fxs = np.nonzero(solid)
fx0, fy0 = max(int(fxs.min()) - FIG_ROOM, 0), max(int(fys.min()) - FIG_ROOM, 0)
fx1, fy1 = min(int(fxs.max()) + FIG_ROOM, W), min(int(fys.max()) + 40, H)
outline = np.dstack([np.clip(outside / FIG_OUT, 0, 1), np.clip(inside / FIG_IN, 0, 1), np.zeros_like(inside)])

# The stars as a field that turns slowly about his head (Meditation.metal's TURN and FIELD_R): where the clock starts
# they are the painting's, and beyond the picture, and where his figure and the rock hid them, more of the same, copied
# from the painting's own stars further along (each copy its own moments to twinkle), so the field never runs out or
# shows an empty patch as it turns.

TURN, FIELD_R = (476, 700), 1100
# hidden: behind his figure and the rock, and the starless discs ChatGPT left about the galaxies and the aura's star
density = cv2.GaussianBlur(spots, (0, 0), 18)
starless = (density < 0.15 * np.median(density[open_])) & ~(clouds_a > 0.5)
hidden = cv2.dilate(((painted_a > 0.5) | (rock[..., 3] > 0.5) | starless).astype(np.uint8), ellipse(13)) > 0
print(f"  starless discs filled: {int(starless.sum())} px")
fy, fx = np.mgrid[0:2 * FIELD_R, 0:2 * FIELD_R]
px, py = fx - FIELD_R + TURN[0], fy - FIELD_R + TURN[1]                  # picture px of each field px
inside = (px >= 0) & (px < W) & (py >= 0) & (py < H)
field = np.zeros((2 * FIELD_R, 2 * FIELD_R, 4), np.float32)
todo = np.ones(px.shape, bool)
OFFSETS = [(0, 0), (471, 557), (-313, 836), (612, -401), (-540, -611), (250, 1100), (-700, 300), (130, -930)]
for k, (dx, dy) in enumerate(OFFSETS):
    sx, sy = (px + dx) % W, (py + dy) % H
    ok = todo & ~hidden[sy, sx] & (inside if k == 0 else True)
    field[ok, :3] = stars[sy[ok], sx[ok]]
    field[ok, 3] = (star_id[sy[ok], sx[ok]] + 0.37 * k) % 1 if k else star_id[sy[ok], sx[ok]]
    todo &= ~ok
print(f"  the starfield: {2 * FIELD_R}×{2 * FIELD_R}, {todo.mean() * 100:.2f}% left empty")

# ---- Where the clouds billow (the masks' red): all of them, but not right against the rock, where
# what lies behind them would show

off_still = cv2.distanceTransform((still_a < 0.5).astype(np.uint8), cv2.DIST_L2, 5)
billow = smoothstep(8, 40, off_still) * smoothstep(0.2, 0.6, cv2.GaussianBlur(clouds_a, (0, 0), 6))

# ---- The sky as a field like the stars' (TURN, FIELD_R), so it can turn: the picture's sky where the picture is, and
# beyond its edges its mirror image, continuing it without a seam; further out, where a turned copy of the picture's
# own sky can reach, that copy (half turned: its spiral keeps its winding) takes over gently, so the mirror's symmetry
# doesn't show. (Copies chosen px by px, at many angles, met in hard-edged patches.)

def remap(img, mx, my):
    return cv2.remap(img, mx.astype(np.float32), my.astype(np.float32), cv2.INTER_LINEAR, borderMode=cv2.BORDER_REFLECT_101)


def depth_in(x, y):
    return np.minimum(np.minimum(x, W - 1 - x), np.minimum(y, H - 1 - y))


mirrored = remap(sky, px, py)
out_d = np.hypot(np.maximum(np.maximum(-px, px - (W - 1)), 0), np.maximum(np.maximum(-py, py - (H - 1)), 0))
hx, hy = 2 * TURN[0] - px, 2 * TURN[1] - py                              # half turned about his head
half = remap(sky, hx, hy)
take = (smoothstep(60, 260, out_d) * smoothstep(30, 140, depth_in(hx, hy)) * 0.8)[..., None]
sky_field = (mirrored * (1 - take) + half * take).astype(np.float32)
print(f"  the sky's field: {2 * FIELD_R}×{2 * FIELD_R}")

# ---- The sky's flow (in its field): along its filaments, turning anticlockwise round the halo as its arms wind (they
# trail it, as the galaxies' do), so the light spirals in along them toward him

g = cv2.GaussianBlur(lum(sky_field), (0, 0), 2)
gx, gy = cv2.Sobel(g, cv2.CV_32F, 1, 0), cv2.Sobel(g, cv2.CV_32F, 0, 1)
blur = lambda x: cv2.GaussianBlur(x, (0, 0), 14)
jxx, jyy, jxy = blur(gx * gx), blur(gy * gy), blur(gx * gy)
theta = 0.5 * np.arctan2(2 * jxy, jxx - jyy) + np.pi / 2           # along the filaments, not across them
along = np.dstack([np.cos(theta), np.sin(theta)])
coherence = np.sqrt((jxx - jyy) ** 2 + 4 * jxy ** 2) / (jxx + jyy + 1e-9)
CENTRE = (472, 700)                                                 # the halo, about Shiva's head
dx, dy = px - CENTRE[0], py - CENTRE[1]
rr = np.sqrt(dx * dx + dy * dy) + 1e-6
turning = np.dstack([dy / rr, -dx / rr])                            # anticlockwise on screen
inward = np.dstack([-dx / rr, -dy / rr])
along *= np.sign((along * turning).sum(2, keepdims=True) + 1e-6)
c = np.clip(coherence, 0, 1)[..., None]
flow = c * along + (1 - c) * turning + 0.25 * inward
flow /= np.linalg.norm(flow, axis=2, keepdims=True) + 1e-6
flow = cv2.resize(flow.astype(np.float32), (FIELD_R, FIELD_R), interpolation=cv2.INTER_AREA)
flow /= np.linalg.norm(flow, axis=2, keepdims=True) + 1e-6

# ---- Masks over the picture (half its size): where the clouds billow (red) and how freely his aura sways (green: held
# where his hair leaves him)

half_billow = cv2.resize(billow, (W // 2, H // 2), interpolation=cv2.INTER_AREA)
off_him = cv2.distanceTransform((shiva_a < 0.5).astype(np.uint8), cv2.DIST_L2, 5)
half_sway = cv2.resize(smoothstep(3, 45, off_him), (W // 2, H // 2), interpolation=cv2.INTER_AREA)

# ---- Elements painted to move (artwork/reference/shiva_shiva/version_02/moving, ChatGPT, in the painting's style)

MOVING = SRC + "moving/"


def load_moving(name):
    files = glob.glob(MOVING + name)
    assert len(files) == 1, f"expected one {MOVING}{name}, found {files}"
    return np.asarray(Image.open(files[0]).convert("RGBA")).astype(np.float32) / 255


# A band of cloud banks drifting slowly behind the side clouds (Meditation.metal: rightward, at the outer sides only),
# seen where it rises a little above them: further off, so smaller (×0.75). Made seamless by blending its end into its start.
band = load_moving("ChatGPT Image Nov 30, 2026, 05_55_58 PM-1.png")
band[..., 3] /= max(float(band[..., 3].max()), 1e-6)
OVERLAP = 150
wrap = band.shape[1] - OVERLAP
w = np.linspace(0, 1, OVERLAP, dtype=np.float32)[None, :, None]
band = np.concatenate([band[:, wrap:] * (1 - w) + band[:, :OVERLAP] * w, band[:, OVERLAP:wrap]], 1)
rows = np.nonzero(band[..., 3].max(1) > 0.02)[0]
band = band[max(rows[0] - 4, 0):]
band = cv2.resize(band, None, fx=0.75, fy=0.75, interpolation=cv2.INTER_AREA)
band[..., :3] = bleed(band[..., :3], band[..., 3])
crest = float(np.median(np.argmax(band[..., 3] > 0.5, axis=0)))      # its tops, from its own top
cloud_top = np.argmax(clouds_a > 0.5, axis=0).astype(np.float32)        # the painting's clouds' tops
sides = np.r_[86:230, 711:855]                                           # the outer sides, on screen
band_y = float(np.median(cloud_top[sides])) - 28 - crest                 # its tops ~28 px above theirs
placement["band"] = [0, round(band_y, 1)]

# A nebula swirl, a nearer layer of the vortex about him, turning slowly (Meditation.metal's VORTEX): its ring is the
# painting's vortex's size; its light centre on the vortex's; faded to nothing before its edges, so it can turn.
swirl = load_moving("ChatGPT Image Nov 30, 2026, 05_56_00 PM-3.png")[..., :3]
sl = lum(swirl)
sy_, sx_ = np.mgrid[0:swirl.shape[0], 0:swirl.shape[1]]
lit_ = sl > 0.05
scx, scy = float((sl * sx_)[lit_].sum() / sl[lit_].sum()), float((sl * sy_)[lit_].sum() / sl[lit_].sum())
reach = min(scx, scy, swirl.shape[1] - scx, swirl.shape[0] - scy)
swirl *= (1 - smoothstep(reach - 90, reach - 5, np.hypot(sx_ - scx, sy_ - scy)))[..., None]
SWIRL_SCALE, VORTEX = 1.05, (472, 690)
swirl = cv2.resize(swirl, None, fx=SWIRL_SCALE, fy=SWIRL_SCALE, interpolation=cv2.INTER_AREA)
placement["swirl"] = [round(VORTEX[0] - scx * SWIRL_SCALE, 1), round(VORTEX[1] - scy * SWIRL_SCALE, 1)]

# Veils of mist drifting slowly in front of the rock's foot and over the starry space below it, nearer than the band
# and a little quicker (Meditation.metal), added as light. The softest of the five ChatGPT painted (the 2nd); seamless
# as the band is.
mist = load_moving("Ethereal Indigo Nebula Mist-2.png")[..., :3]
wrap = mist.shape[1] - OVERLAP
w = np.linspace(0, 1, OVERLAP, dtype=np.float32)[None, :, None]
mist = np.concatenate([mist[:, wrap:] * (1 - w) + mist[:, :OVERLAP] * w, mist[:, OVERLAP:wrap]], 1)
rows = np.nonzero(mist.max(2).max(1) > 8 / 255)[0]
mist = mist[max(rows[0] - 8, 0):rows[-1] + 8]
mist = cv2.resize(mist, None, fx=0.8, fy=0.8, interpolation=cv2.INTER_AREA)
placement["mist"] = [0, 1230]                           # from just below his seat to the picture's foot

# ---- Writing

for old in ("galaxy", "ground", "shiva"):                           # the first picture's layers
    if os.path.exists(f"{OUT}meditation-{old}.png"):
        os.remove(f"{OUT}meditation-{old}.png")
write("sky", sky_field, crop=False)
Image.fromarray(to8(np.dstack([0.5 + 0.5 * flow, np.zeros(flow.shape[:2])]))).save(OUT + "meditation-flow.png",
                                                                                  optimize=True)
Image.fromarray(to8(np.dstack([half_billow, half_sway, np.zeros_like(half_sway)]))).save(OUT + "meditation-masks.png",
                                                                                     optimize=True)
half_light = cv2.resize(held_light, (W // 2, H // 2), interpolation=cv2.INTER_AREA)
Image.fromarray(to8(0.5 + half_light)).save(OUT + "meditation-light.png", optimize=True)
print(f"  meditation-light.png: the painting's light held still, within ±{np.abs(half_light).max() * 255:.0f}/255")
write("stars", field, crop=False)
write("galaxies", galaxies)
write("aura", aura)
# The awakened light shines in front of his loose hair (in the painting's pixels, which hold still) but not in front
# of him, the rock or the clouds: where it passes, its alpha
passes = cv2.GaussianBlur((1 - shiva_a) * (1 - rock[..., 3]) * (1 - clouds_a), (0, 0), 0.7)
# (the awakened light and the light on his outline are no longer drawn: his living aura, made in the shader from his
# outline, took their place; they remain in the --check composite below)
Image.fromarray(to8(outline[fy0:fy1, fx0:fx1])).save(OUT + "meditation-figure.png", optimize=True)
# his prana's light layers (display-encoded linear light), on the same crop as his outline: the faint veins, the four
# points, all of it painted fuller
for nm, lt in (("veins", veins_light), ("points", points_light), ("full", full_light)):
    Image.fromarray(to8(_srgb(lt)[fy0:fy1, fx0:fx1])).save(OUT + f"meditation-{nm}.png", optimize=True)

# ---- His prana's streams: the lines of the fullest painting as paths, each flowing up (tools/prana_paths.py), on the
# same crop. Lines only on his skin: not his outline's rim light, nor the locks of hair beside his face and neck. Each
# network of lines is given its own head start up the paths, so neighbouring ones never flow in step.
# meditation-prana.png: R, G how far up the paths (1/8 px, 16 bits), B how far from the line (1/32 px), A how strongly
# the line is painted.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import prana_paths
Lp = np.sqrt(full_light[fy0:fy1, fx0:fx1].max(-1))
cy_, cx_ = np.mgrid[fy0:fy1, fx0:fx1]
hair = (cy_ > 640) & (cy_ < 815) & (np.abs(cx_ - FIG_CX) > 40)
keep = (outline[fy0:fy1, fx0:fx1, 1] * FIG_IN > 3.5) & ~hair
lines, segments, up = prana_paths.trace(Lp, keep)
nets, _ = ndimage.label(lines, np.ones((3, 3)))
start = np.random.default_rng(7).uniform(0, 3000, nets.max() + 1)
up = np.where(lines, up + start[nets], np.nan)
far, dist, weight = prana_paths.field(lines, up, Lp)
dist = cv2.GaussianBlur(dist, (0, 0), 0.8)                             # the lines' px steps smoothed
face = (cy_ > 712) & (cy_ < 790) & (np.abs(cx_ - FIG_CX) < 45)           # over his face, a trace
weight = weight * np.where(face, 0.5, 1.0)
q = np.clip(np.round(far * 8), 0, 65535).astype(np.uint32)
prana = np.dstack([q >> 8, q & 255, np.clip(np.round(dist * 32), 0, 255),
                   np.clip(np.round(np.sqrt(np.clip(weight, 0, 1)) * 255), 0, 255)]).astype(np.uint8)
Image.fromarray(prana, "RGBA").save(OUT + "meditation-prana.png", optimize=True)
print(f"  his prana's streams: {int(lines.sum())} px of painted lines in {len(segments)} segments, "
      f"{sum(1 for a, b, p in segments if p[0][0] > p[-1][0])} flowing up")
placement["figure"] = [fx0, fy0]
print(f"  meditation-figure.png {fx1 - fx0}×{fy1 - fy0} at {[fx0, fy0]} (his outline: px outside / {FIG_OUT:.0f}, "
      f"inside / {FIG_IN:.0f})")
write("clouds", np.dstack([bleed(clouds_rgb, clouds_a), clouds_a]))
write("still", np.dstack([bleed(still_rgb, still_a), still_a * seen_still]))
Image.fromarray(to8(band), "RGBA").save(OUT + "meditation-band.png", optimize=True)
print(f"  meditation-band.png {band.shape[1]}×{band.shape[0]} at {placement['band']} (wraps)")
Image.fromarray(to8(swirl)).save(OUT + "meditation-swirl.png", optimize=True)
Image.fromarray(to8(mist)).save(OUT + "meditation-mist.png", optimize=True)
print(f"  meditation-mist.png {mist.shape[1]}×{mist.shape[0]} at {placement['mist']} (wraps)")
print(f"  meditation-swirl.png {swirl.shape[1]}×{swirl.shape[0]} at {placement['swirl']}")
with open(OUT + "meditation.json", "w") as f:
    json.dump({"size": [W, H], "origins": placement}, f, indent=2)
print("wrote", OUT + "meditation.json")

# ---- A still of the composition beside the painting: at rest, and awakened (as Meditation.metal composes them, with
# no motion)

if "--check" in sys.argv:
    def over(base, rgb, a):
        return base * (1 - a[..., None]) + rgb * a[..., None]

    def screen(base, add):
        return 1 - (1 - base) * (1 - np.clip(add, 0, 1))

    def compose(awakened):
        k = 1.3 if awakened else 1.0
        out = np.clip((sky + held_light) * (1.06 if awakened else 1) + stars + galaxies + aura * k, 0, 1)
        out = over(out, clouds_rgb, clouds_a)
        out = over(out, still_rgb, still_a)
        if awakened:
            out = screen(out, 0.85 * awake * passes[..., None])
            out = screen(out, 0.9 * rim)
        return out

    rest = compose(False)
    print(f"at rest against the painting: {np.abs(rest - painting).mean() * 255:.2f}/255 on average")
    both = np.concatenate([painting, rest, compose(True)], 1)
    Path("build/artwork").mkdir(parents=True, exist_ok=True)
    Image.fromarray(to8(both)).save("build/artwork/meditation-check.png")
    print("wrote build/artwork/meditation-check.png")
