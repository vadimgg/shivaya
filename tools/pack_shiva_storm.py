"""Pack Blender storm radiance and color in companion grayscale atlases.

The clip's frame count, grid and tile sizes come from shared/chant-assets/kailash.json ("storm"), which both apps
and the shader read too: change them there.
"""

import json
import os
from pathlib import Path

import cv2
import numpy as np
from PIL import Image


SOURCE = Path(os.environ.get("SHIVA_STORM_FRAMES", "build/artwork/shiva-continuous-storm/blender"))
OUTPUT = Path(os.environ.get("SHIVA_STORM_ATLAS", "shared/chant-assets/kailash-storm.png"))
STORM = json.loads(Path("shared/chant-assets/kailash.json").read_text())["storm"]
FRAMES = STORM["frames"]
COLUMNS, ROWS = STORM["columns"], STORM["rows"]
WIDTH, HEIGHT = STORM["tile"]
COLOR_WIDTH, COLOR_HEIGHT = STORM["chromaTile"]
SOURCE_WIDTH, SOURCE_HEIGHT = STORM["sourceTile"]


def pack_frame(path):
    png = cv2.imread(str(path), cv2.IMREAD_UNCHANGED)
    if png is None or png.dtype != np.uint16 or png.shape != (SOURCE_HEIGHT, SOURCE_WIDTH, 4):
        raise ValueError(f"Expected a {SOURCE_WIDTH} × {SOURCE_HEIGHT} RGBA16 Blender frame at {path}")
    bgr = png[:, :, :3].astype(np.float32) / 65535
    alpha = png[:, :, 3:4].astype(np.float32) / 65535
    linear = np.where(bgr <= 0.04045, bgr / 12.92, ((bgr + 0.055) / 1.055) ** 2.4) * alpha
    if path.name.endswith(".hdr.png"):
        linear *= 4  # Restore the two stops of headroom used by the Blender render.
    grains = cv2.resize(linear[:, :, 0], (WIDTH, HEIGHT), interpolation=cv2.INTER_AREA)
    # Scattered moonlight comes from the actual snow. Dense streams glow together and isolated specks stay crisp.
    density = cv2.GaussianBlur(grains, (0, 0), 2.25)
    scatter = -np.expm1(-0.74 * density) * density / (density + 0.022)
    fleck_detail = np.maximum(grains - cv2.GaussianBlur(grains, (0, 0), 0.63), 0)
    light = np.minimum(0.95 * grains + 0.48 * fleck_detail + scatter, 1)
    # Square-root encoding preserves dim flakes and distant stars in eight bits.
    radiance = np.rint(np.sqrt(light) * 255).astype(np.uint8)

    # Keep the shape of each flake in the full-resolution blue plane. The lower-resolution
    # color planes carry the red/blue and green/blue ratios of the light Blender rendered.
    color = cv2.resize(linear, (COLOR_WIDTH, COLOR_HEIGHT), interpolation=cv2.INTER_AREA)
    ratios = color[:, :, [2, 1]] / np.maximum(color[:, :, :1], 1e-6)
    red, green = np.rint(np.clip(ratios, 0, 1) * 255).astype(np.uint8).transpose(2, 0, 1)
    return radiance, red, green


if __name__ == "__main__":
    atlas = np.zeros((HEIGHT * ROWS, WIDTH * COLUMNS), dtype=np.uint8)
    plane_width = COLOR_WIDTH * COLUMNS
    chroma = np.zeros((COLOR_HEIGHT * ROWS, 2 * plane_width), dtype=np.uint8)
    for frame in range(FRAMES):
        path = SOURCE / f"{frame:03d}.hdr.png"
        tile, red, green = pack_frame(path if path.is_file() else SOURCE / f"{frame:03d}.png")
        row, column = divmod(frame, COLUMNS)
        x, y = column * WIDTH, row * HEIGHT
        atlas[y:y + HEIGHT, x:x + WIDTH] = tile
        x, y = column * COLOR_WIDTH, row * COLOR_HEIGHT
        chroma[y:y + COLOR_HEIGHT, x:x + COLOR_WIDTH] = red
        x += plane_width
        chroma[y:y + COLOR_HEIGHT, x:x + COLOR_WIDTH] = green

    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    Image.fromarray(atlas).save(OUTPUT, optimize=True)
    color_output = OUTPUT.with_stem(OUTPUT.stem + "-chroma")
    Image.fromarray(chroma).save(color_output, optimize=True)
    print(f"Packed {FRAMES} frames into {OUTPUT} and {color_output}")
