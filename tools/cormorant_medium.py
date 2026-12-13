"""Cuts the app's Cormorant Garamond Medium and Medium Italic from Google Fonts' variable fonts (OFL), with lining
figures as the default digits, so "30 min" never reads "3o min" and the fonts can still be used with Font.custom
(which follows Dynamic Type, unlike a Core Text font with feature settings).

    curl -L -o /tmp/up.ttf 'https://raw.githubusercontent.com/google/fonts/main/ofl/cormorantgaramond/CormorantGaramond%5Bwght%5D.ttf'
    curl -L -o /tmp/it.ttf 'https://raw.githubusercontent.com/google/fonts/main/ofl/cormorantgaramond/CormorantGaramond-Italic%5Bwght%5D.ttf'
    .venv/bin/python tools/cormorant_medium.py /tmp/up.ttf /tmp/it.ttf shared/fonts
"""
import sys
from pathlib import Path

from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

WEIGHT = 500


def lining_map(font: TTFont) -> dict[str, str]:
    """The glyphs the font's `lnum` feature puts in place of each glyph."""
    gsub = font["GSUB"].table
    lookups = set()
    for fr in gsub.FeatureList.FeatureRecord:
        if fr.FeatureTag == "lnum":
            lookups.update(fr.Feature.LookupListIndex)
    mapping = {}
    for i in sorted(lookups):
        for sub in gsub.LookupList.Lookup[i].SubTable:
            if sub.LookupType == 7:                       # extension
                sub = sub.ExtSubTable
            mapping.update(getattr(sub, "mapping", {}) or {})
    return mapping


def cut(src: str, dst: Path, style: str, ps: str) -> None:
    font = instancer.instantiateVariableFont(TTFont(src), {"wght": WEIGHT}, updateFontNames=False)
    lining = lining_map(font)
    for table in font["cmap"].tables:
        if table.isUnicode():
            for code in range(ord("0"), ord("9") + 1):
                glyph = table.cmap.get(code)
                if glyph in lining:
                    table.cmap[code] = lining[glyph]
    name = font["name"]
    for rec in list(name.names):
        if rec.nameID in (1, 2, 3, 4, 6, 16, 17, 25):
            name.removeNames(nameID=rec.nameID)
    family = "Cormorant Garamond Medium"
    for nid, value in ((1, family), (2, style), (3, f"{ps};lining"), (4, f"{family} {style}"), (6, ps)):
        name.setName(value, nid, 3, 1, 0x409)
    font["OS/2"].usWeightClass = WEIGHT
    if "STAT" in font:
        del font["STAT"]
    font.save(dst)
    print(dst, f"({len(lining)} lining substitutions)")


if __name__ == "__main__":
    upright, italic, out = sys.argv[1], sys.argv[2], Path(sys.argv[3])
    cut(upright, out / "CormorantGaramond-Medium.ttf", "Regular", "CormorantGaramond-Medium")
    cut(italic, out / "CormorantGaramond-MediumItalic.ttf", "Italic", "CormorantGaramond-MediumItalic")
