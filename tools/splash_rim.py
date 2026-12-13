"""Writes Android's splash picture, shared/icons/drawable-nodpi/splash_rim.png, from a screenshot of Aum's start screen
with its golden rim at rest (no drop, its light fully risen: ~9 s after the screen appears). The splash shows the
square of the painting that aum.json's `splashRim` names (image px). When the app opens, that square glides and grows
onto the same square of the live start screen (Opening.kt), so the picture has to be the rim exactly as the start
screen draws it.

The picture is 288 dp on 1152 px (the splash's icon without a background), with the square in the middle 192 dp, the
circle that every splash shows. Its edges fall softly into black, so the circle never shows.

Run: .venv/bin/python tools/splash_rim.py shot.png
(shot.png: `adb exec-out screencap -p > shot.png` of a full-screen start screen, any size)
"""
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image

from shared_numbers import aum

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "shared/icons/drawable-nodpi/splash_rim.png"
SIZE = 1152                     # the icon's 288 dp at xxxhdpi
CIRCLE = SIZE * 2 // 3          # its middle 192 dp: the square's side
FILL = 1.15                     # the painting's height in screen heights (KindleRenderer.fill)


def main(shot_path):
    a = aum()
    kindle_y = json.loads((ROOT / "shared/theme/tokens.json").read_text())["layout"]["stage"]["kindleY"]
    shot = Image.open(shot_path).convert("RGB")
    w, h = shot.size
    # screen px = the linga's foot (`base`) at kindleY of the height, centred, + image px × scale (KindleRenderer)
    scale = h / a["canvas"][1] * FILL
    (cx, cy), side = a["splashRim"]["center"], a["splashRim"]["side"]
    x = w / 2 + (cx - a["base"][0]) * scale
    y = h * kindle_y + (cy - a["base"][1]) * scale
    half = side * scale / 2
    square = shot.resize((CIRCLE, CIRCLE), Image.LANCZOS, box=(x - half, y - half, x + half, y + half))

    # soft into black toward the circle's edge: the rim's long base lines fade out before it
    px = np.asarray(square).astype(np.float32)
    r = np.hypot(*np.meshgrid(np.arange(CIRCLE) - (CIRCLE - 1) / 2, np.arange(CIRCLE) - (CIRCLE - 1) / 2)) / (CIRCLE / 2)
    t = np.clip((r - 0.8) / 0.2, 0, 1)
    px *= (1 - t * t * (3 - 2 * t))[..., None]

    out = np.zeros((SIZE, SIZE, 3), np.uint8)
    o = (SIZE - CIRCLE) // 2
    out[o:o + CIRCLE, o:o + CIRCLE] = np.round(px).astype(np.uint8)
    Image.fromarray(out).save(OUT, optimize=True)
    print(f"{OUT.relative_to(ROOT)}: the square {side} image px at ({cx}, {cy}), {2 * half:.0f} px on this {w}×{h} shot")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])
