"""Splits a 2×2 grid of panels (as ChatGPT makes them, all four in one image) and upscales each panel.

Usage: .venv/bin/python tools/upscale_grid.py "<grid.png>" [out_dir] [--names a,b,c,d]
       (out_dir defaults to an `upscaled/<grid name>/` folder beside the grid; the names default to
       plain,veins,points,full, as the chakra grids are laid out)

Each panel is upscaled ×2 (`1-plain.png` … `4-full.png`: top left, top right, bottom left, bottom right), and written
as it is too, in `original/`. Upscaling: Real-ESRGAN (realesrgan-x4plus, run locally on the GPU) at ×4, brought down to ×2
with area averaging, which keeps its detail and drops its smallest invented texture. A panel with transparency keeps
it: its alpha is enlarged smoothly beside the upscaled colour (the colour first bled out under the transparent parts,
so no dark fringe comes in at the edges).

Needs .tools/realesrgan/ (realesrgan-ncnn-vulkan and its models), numpy, opencv, pillow.
Real-ESRGAN gives the same result for the same pixels, so where the panels are alike, their upscaled versions stay
alike: they still line up.
"""
import os, subprocess, sys, tempfile
import numpy as np, cv2
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TOOL = os.path.join(ROOT, ".tools", "realesrgan")
BIN, MODELS = os.path.join(TOOL, "realesrgan-ncnn-vulkan"), os.path.join(TOOL, "models")

args = sys.argv[1:]
names = ["plain", "veins", "points", "full"]
if "--names" in args:
    k = args.index("--names")
    names = args[k + 1].split(",")
    del args[k:k + 2]
grid_path = args[0]
name = os.path.splitext(os.path.basename(grid_path))[0]
out = args[1] if len(args) > 1 else os.path.join(os.path.dirname(grid_path), "upscaled", name)
os.makedirs(os.path.join(out, "original"), exist_ok=True)
for f in os.listdir(out):                                   # the old layout's files
    if f.startswith("panel-") and f.endswith(".png"):
        os.remove(os.path.join(out, f))
if not os.path.exists(BIN):
    sys.exit(f"missing {BIN}: download realesrgan-ncnn-vulkan (macOS) into .tools/realesrgan/")

grid = np.asarray(Image.open(grid_path).convert("RGBA")).astype(np.float32) / 255
alpha = grid[..., 3].min() < 0.999
h, w = grid.shape[0] // 2, grid.shape[1] // 2
panels = [grid[:h, :w], grid[:h, w:2 * w], grid[h:2 * h, :w], grid[h:2 * h, w:2 * w]]


def bleed(rgb, a):
    """The colour carried out under the transparent parts from the nearest seen, so resampling brings no dark in."""
    seen = a > 0.02
    if seen.all() or not seen.any():
        return rgb
    filled = rgb.copy()
    _, labels = cv2.distanceTransformWithLabels((~seen).astype(np.uint8), cv2.DIST_L2, 5,
                                                labelType=cv2.DIST_LABEL_PIXEL)
    ys, xs = np.nonzero(seen)
    lut = np.zeros((labels.max() + 1, 3), np.float32)
    lut[labels[ys, xs]] = rgb[ys, xs]
    filled[~seen] = lut[labels[~seen]]
    return filled


with tempfile.TemporaryDirectory() as tmp:
    for i, p in enumerate(panels, 1):
        a = p[..., 3]
        Image.fromarray((p * 255 + 0.5).astype(np.uint8), "RGBA" if alpha else None).convert(
            "RGBA" if alpha else "RGB").save(os.path.join(out, "original", f"{i}-{names[i - 1]}.png"))
        rgb = bleed(p[..., :3], a) if alpha else p[..., :3]
        src, dst = os.path.join(tmp, f"{i}.png"), os.path.join(tmp, f"{i}-x4.png")
        Image.fromarray((rgb * 255 + 0.5).astype(np.uint8), "RGB").save(src)
        subprocess.run([BIN, "-i", src, "-o", dst, "-n", "realesrgan-x4plus", "-s", "4", "-m", MODELS],
                       check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        x4 = np.asarray(Image.open(dst).convert("RGB")).astype(np.float32) / 255
        x2 = cv2.resize(x4, (2 * w, 2 * h), interpolation=cv2.INTER_AREA)
        if alpha:
            a2 = cv2.resize(a, (2 * w, 2 * h), interpolation=cv2.INTER_CUBIC).clip(0, 1)
            img = Image.fromarray((np.dstack([x2, a2]) * 255 + 0.5).clip(0, 255).astype(np.uint8), "RGBA")
        else:
            img = Image.fromarray((x2 * 255 + 0.5).clip(0, 255).astype(np.uint8), "RGB")
        img.save(os.path.join(out, f"{i}-{names[i - 1]}.png"))
        print(f"{i}-{names[i - 1]}: {w}×{h} → {2 * w}×{2 * h}")
print("wrote", out)
