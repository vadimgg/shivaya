"""Write iOS's images from the shared ones in shared/icons, which Android uses as they are (a resource directory):
the template icons from the monochrome vector drawables, and the app icon and the Live Activity's artwork copied byte
for byte from the PNGs. Also Android's launcher art: the app icon at the 288 pixels its adaptive icon draws it at
(72 dp at 4x), so the launcher doesn't decode the 1024-pixel original (resized by macOS's sips; --check reads its size)."""

import argparse
import json
from pathlib import Path
import struct
import subprocess
import tempfile
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[1]
SHARED = ROOT / "shared/icons"
ANDROID = "{http://schemas.android.com/apk/res/android}"
# Android's alone: the small notification icon (iOS shows the app icon)
ANDROID_ONLY = {"ic_notification"}
INFO = {"author": "xcode", "version": 1}
# The PNGs (Android's resource names) and where iOS keeps each: its catalog, its set and its file name there
APP_ICON = ("app_icon", ROOT / "ios/Chant/Assets.xcassets", "AppIcon.appiconset", "icon.png")
ARTWORK = [
    ("aum_art", ROOT / "ios/Shared/ActivityArt.xcassets", "aum-art.imageset", "aum-art.png"),
    ("shiva_art", ROOT / "ios/Shared/ActivityArt.xcassets", "shiva-art.imageset", "shiva-art.png"),
]


def svg(node):
    if node.tag == "path":
        return f'<path d="{node.attrib[ANDROID + "pathData"]}"/>'
    if node.tag == "group":
        y = node.get(ANDROID + "translateY", "0")
        return f'<g transform="translate(0 {y})">' + "".join(map(svg, node)) + "</g>"
    raise ValueError(f"Unsupported icon element: {node.tag}")


def template_icons(files):
    """The template images (Icons.xcassets) from the vector drawables, as SVG."""
    catalog = ROOT / "ios/Shared/Icons.xcassets"
    files[catalog / "Contents.json"] = {"info": INFO}
    for path in sorted((SHARED / "drawable").glob("ic_*.xml")):
        if path.stem in ANDROID_ONLY:
            continue
        icon = ET.parse(path).getroot()
        width, height = (icon.attrib[ANDROID + key] for key in ("viewportWidth", "viewportHeight"))
        folder = catalog / f"{path.stem}.imageset"
        files[folder / "Contents.json"] = {
            "images": [{"filename": "icon.svg", "idiom": "universal"}],
            "info": INFO,
            "properties": {"preserves-vector-representation": True, "template-rendering-intent": "template"},
        }
        files[folder / "icon.svg"] = (
            f'<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 {width} {height}">'
            + "".join(map(svg, icon)) + "</svg>\n"
        )


def pictures(files):
    """The app icon (one 1024-pixel image, iOS making the rest) and the Live Activity's artwork, the same bytes."""
    name, catalog, folder, filename = APP_ICON
    files[catalog / folder / "Contents.json"] = {
        "images": [{"filename": filename, "idiom": "universal", "platform": "ios", "size": "1024x1024"}],
        "info": INFO,
    }
    files[catalog / folder / filename] = (SHARED / "drawable-nodpi" / f"{name}.png").read_bytes()
    for name, catalog, folder, filename in ARTWORK:
        files[catalog / "Contents.json"] = {"info": INFO}
        files[catalog / folder / "Contents.json"] = {
            "images": [{"filename": filename, "idiom": "universal"}],
            "info": INFO,
        }
        files[catalog / folder / filename] = (SHARED / "drawable-nodpi" / f"{name}.png").read_bytes()


# Android's launcher art (res/mipmap-anydpi/ic_launcher.xml's foreground), from the app icon
LAUNCHER_ART = ROOT / "android/app/src/main/res/drawable-nodpi/ic_launcher_art.png"
LAUNCHER_PIXELS = 288


def png_size(path):
    """A PNG's width and height, from its header."""
    header = path.read_bytes()[:24]
    if header[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError(f"{path} isn't a PNG")
    return struct.unpack(">II", header[16:24])


def launcher_art(check):
    """Writes the app icon at LAUNCHER_PIXELS, or (checking) says whether it is there at that size."""
    if check:
        return LAUNCHER_ART.exists() and png_size(LAUNCHER_ART) == (LAUNCHER_PIXELS, LAUNCHER_PIXELS)
    LAUNCHER_ART.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as folder:
        resized = Path(folder) / "art.png"
        subprocess.run(
            ["sips", "-z", str(LAUNCHER_PIXELS), str(LAUNCHER_PIXELS), str(SHARED / "drawable-nodpi/app_icon.png"),
             "--out", str(resized)],
            check=True, stdout=subprocess.DEVNULL,
        )
        LAUNCHER_ART.write_bytes(resized.read_bytes())
    return True


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    files = {}
    template_icons(files)
    pictures(files)
    for path, contents in files.items():
        if isinstance(contents, dict):
            output = (json.dumps(contents, indent=2) + "\n").encode()
        elif isinstance(contents, str):
            output = contents.encode()
        else:
            output = contents
        if args.check:
            if not path.exists() or path.read_bytes() != output:
                parser.exit(1, f"{path.relative_to(ROOT)} is out of date. Run make icons.\n")
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(output)
    if not launcher_art(args.check):
        parser.exit(1, f"{LAUNCHER_ART.relative_to(ROOT)} is missing or not {LAUNCHER_PIXELS} pixels. Run make icons.\n")


if __name__ == "__main__":
    main()
