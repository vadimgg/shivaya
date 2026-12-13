"""Prepares the quiet screens' resting linga from the user's "Golden Rim in Darkness" (artwork/source/aum_namah_shivaya/00_…): the same mound as
the session's first frame (03_00), drawn smaller and lower, so it is scaled and moved (one affine, fitted to the rim
of 03_00, which tools/awaken.py has aligned onto the session's stone) to sit exactly on the session's linga.

Writes shared/chant-assets/awaken-rest.png: linear light stored sRGB-encoded, like the awaken layers.

Run: .venv/bin/python tools/rest.py
"""
import cv2
import numpy as np
from PIL import Image

from shared_numbers import aum

W, H = aum()["canvas"]                  # as the app's (aum.json)
SRC = "artwork/source/aum_namah_shivaya/00_Golden Rim in Darkness.png"
REF = "artwork/source/aum_namah_shivaya/animation/03_00_Ethereal Golden Halo Over a Dark Mound.png"


def load(path):
    a = np.asarray(Image.open(path).convert("RGB")).astype(np.float32) / 255
    return cv2.resize(a, (W, H), interpolation=cv2.INTER_AREA) if a.shape[:2] != (H, W) else a


def luma(a):
    return a @ np.array([0.2126, 0.7152, 0.0722], dtype=np.float32)


def rim(L, top, bottom, xs):
    """The rim's height in each column: its brightest point between `top` and `bottom`."""
    return np.array([top + np.argmax(L[top:bottom, x]) for x in xs], dtype=np.float32)


src, ref = load(SRC), load(REF)
Ls, Lr = luma(src), luma(ref)
xs = np.arange(512 - 64, 512 + 65, 2)
target = rim(Lr, 640, 800, xs)                       # the session's mound (03_00), x → y

# fit x' = 512 + sx (x − 512), y' = ty + sy (y − 770): the source rim, carried, lying on the target rim
best = None
for sx in np.arange(0.95, 1.45, 0.01):
    for sy in np.arange(1.0, 1.6, 0.01):
        # where each target column comes from in the source, and its rim height there, carried over
        x_src = 512 + (xs - 512) / sx
        y_src = rim(Ls, 730, 900, np.clip(np.round(x_src).astype(int), 0, W - 1))
        for ty in np.arange(672, 690, 0.5):
            err = np.mean(np.abs(ty + sy * (y_src - 770) - target))
            if best is None or err < best[0]:
                best = (err, sx, sy, ty)
err, sx, sy, ty = best
print(f"fit: x scale {sx:.2f}, y scale {sy:.2f}, crown to y {ty:.1f}; mean rim error {err:.2f} px")

# the affine from destination to source (warpAffine with WARP_INVERSE_MAP)
M = np.array([[1 / sx, 0, 512 - 512 / sx], [0, 1 / sy, 770 - ty / sy]], dtype=np.float32)
out = cv2.warpAffine(src, M, (W, H), flags=cv2.INTER_CUBIC | cv2.WARP_INVERSE_MAP, borderValue=0)
out = np.clip(out, 0, 1)

lin = np.where(out <= 0.04045, out / 12.92, ((out + 0.055) / 1.055) ** 2.4)
enc = np.where(lin <= 0.0031308, lin * 12.92, 1.055 * lin ** (1 / 2.4) - 0.055)
Image.fromarray((np.clip(enc, 0, 1) * 255 + 0.5).astype(np.uint8)).save("shared/chant-assets/awaken-rest.png")
print("wrote shared/chant-assets/awaken-rest.png")
