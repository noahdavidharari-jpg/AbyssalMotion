#!/usr/bin/env python3
"""Draws the covers of the tools on the home screen with the app's own 3D models and the local engine."""
import os, sys
from pathlib import Path
from PIL import Image
ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools")); os.chdir(os.environ.get("HOST_DIR", "/home/claude/sk")); sys.path.insert(0, os.getcwd())
import covers_art as A
SIDE, HIGH = 480, 300
OUT = ROOT / "shared/assets/tools"

def solid(items, zoom=1.32):
    items = [(i[0], .5 + (i[1] - .5) * zoom, .5 + (i[2] - .5) * zoom, i[3] * zoom, *i[4:]) for i in items]
    return A.models(items, S_=SIDE * 2)

def grad(*stops):
    return A.grad(*stops).resize((SIDE * 2, SIDE * 2), Image.LANCZOS)

COVERS = {
    "studio": (("0E6E7E", "0A2A4A"), [("castle", .6, .47, .12, -28, 14), ("rocket", .8, .46, .115, 20, 4, -40, 18), ("dino", .42, .5, .07, 30, 8), ("tree", .93, .52, .07, 0, 8, 60)]),
    "compress": (("2FA7A0", "0D4A66"), [("suitcase", .5, .52, .17, -28, 14), ("clapper", .76, .42, .09, 22, 8, 60), ("camera", .24, .42, .08, -30, 8, 60)]),
    "trim": (("FF9B7B", "A83A5E"), [("film-reel", .4, .52, .17, -25, 8), ("scissors", .66, .5, .16, 14, 8, -60, -24)]),
    "extract": (("6C7BF0", "2A2468"), [("clapper", .33, .55, .14, -28, 10), ("music-note", .58, .47, .16, 24, 4, -40), ("headphones", .81, .57, .075, -20, 8)]),
    "gif": (("F6B94A", "C2562F"), [("dino", .27, .53, .12, 35, 6, 90), ("dino", .47, .51, .135, 30, 6), ("dino", .68, .49, .15, 25, 6, -90)]),
    "merge": (("49B7DF", "1B4C93"), [("clapper", .36, .5, .145, -32, 10), ("clapper", .64, .54, .145, 28, 10, -30)]),
    "downloader": (("7FCBF5", "2C6FC0"), [("cloud", .5, .4, .17, 0, 4), ("phone", .5, .58, .1, -18, 8, -90), ("cloud", .79, .55, .08, 10, 4, 60), ("cloud", .2, .6, .07, -10, 4, 60)]),
    "enhance": (("9ADB7B", "1F7F6B"), [("butterfly", .4, .5, .16, 20, 18), ("magnifier", .66, .53, .15, -22, 6, -80)]),
    "split": (("2B3E8C", "0B1338"), [("moon", .32, .43, .11, 0, 4, 120), ("astronaut", .5, .52, .18, -18, 4), ("saturn", .76, .45, .12, 14, 12, 100)]),
    "slowmo": (("A7DC6F", "2F8F5B"), [("snail", .47, .53, .19, 32, 8), ("hourglass", .8, .5, .11, -16, 6, 60)]),
    "convert": (("F28FC0", "7B3FA8"), [("camera", .37, .53, .15, -24, 10), ("palette", .67, .49, .15, 24, 16, -40)]),
    "importer": (("56C7B4", "1A5E82"), [("gift", .42, .53, .15, -28, 14), ("floppy", .69, .48, .12, 24, 8, -40)]),
    "framegrab": (("FFC46B", "B4583C"), [("camera", .5, .52, .18, -24, 10)]),
    "send": (("7A8CF5", "2A3A8F"), [("phone", .35, .52, .13, -24, 6), ("plane", .67, .46, .17, 38, 14, -60)]),
}

def cover(name):
    (top, low), items = COVERS[name]
    im = A.over(grad((.2, top), (.85, low)), A.rays(34).resize((SIDE * 2,) * 2), solid(items, 1 if name == "studio" else 1.32))
    side, high = (SIDE * 2, 436) if name == "studio" else (SIDE, HIGH)
    return im.resize((side, side), Image.LANCZOS).convert("RGB").crop((0, (side - high) // 2, side, (side + high) // 2))

if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    for name in sys.argv[1:] or COVERS: cover(name).save(OUT / f"{name}.webp", quality=84, method=6)
