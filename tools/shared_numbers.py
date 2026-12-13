"""The paintings' numbers the apps use too, read from shared/chant-assets (aum.json, kailash.json), so the tools, the
Blender bake and the apps can't drift apart: each canvas, and the places on it.

    from shared_numbers import aum, kailash
    W, H = kailash()["canvas"]
"""
import json
from pathlib import Path

ASSETS = Path(__file__).resolve().parent.parent / "shared/chant-assets"


def aum():
    """Aum Namah Shivaya's: canvas, heart, base, dropImpact (image px), timings, shader."""
    return json.loads((ASSETS / "aum.json").read_text())


def kailash():
    """Kailash's: canvas, summit (canvas px), awareness, storm, shader."""
    return json.loads((ASSETS / "kailash.json").read_text())
