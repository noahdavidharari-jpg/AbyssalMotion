"""Pictures of the ready animations, the effect packs and the sample media, drawn with the app's own 3D models."""
import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent))
import covers_art as A
from PIL import Image
OUT = Path(__file__).resolve().parents[1] / "shared/assets"
L = Image.LANCZOS
def backdrop(a, b): return A.grad((0, a), (1, b))
def pose(a, b, *items, shade=(.5, .9, .3, .035)): return A.over(backdrop(a, b), A.blob([shade]), A.models(list(items)))
MOTION = dict(
    move=lambda: pose("7BD0F5", "2F86D8", ("sports-car", .5, .58, .4, -25, 12)), shake=lambda: pose("FFD98A", "F0793F", ("alarm-clock", .5, .52, .4, -18, 8)), flip=lambda: pose("FFC2D6", "E8558A", ("coffee", .5, .54, .38, -25, 18)),
    bounce=lambda: pose("C8F0B8", "4FAE62", ("basketball", .5, .5, .36, -30, 15)), blur=lambda: A.sunset(), motionblur=lambda: pose("2A3F7A", "101A3C", ("rocket", .5, .5, .42, -20, 5), shade=(.5, 1.4, .1, .01)),
    blurshake=lambda: pose("FFE3A0", "F2A93B", ("camera", .5, .53, .4, -28, 12)), glitch=lambda: pose("3A2A6E", "160E34", ("handheld", .5, .5, .42, -22, 8)), light=lambda: pose("2B3A5E", "0E1730", ("lantern", .5, .5, .42, -15, 8)),
    split=lambda: A.detail(), warp=lambda: pose("6FE0D0", "178A9A", ("octopus", .5, .52, .42, -15, 12)))
PACK = {"ae": lambda: pose("5B3FB8", "20124E", ("clapper", .5, .5, .42, -22, 8)), "classic-fx": lambda: pose("F58A5B", "B8384A", ("film-reel", .5, .5, .4, -35, 8)), "compositor-fx": lambda: pose("45B8D8", "174E86", ("palette", .5, .5, .42, -15, -30), shade=(.5, 1.4, .1, .01)),
    "gold-motion-looks": lambda: pose("FFE08A", "C98A1E", ("trophy", .5, .5, .42, -20, 8)), "studio-fx": lambda: pose("8FE3A8", "1E8A66", ("monitor", .5, .5, .42, -22, 14)), "toji-motion": lambda: pose("2A1B5A", "0A0620", ("galaxy", .5, .5, .44, 0, 50), shade=(.5, 1.4, .1, .01)),
    "ultra-motion": lambda: pose("30363F", "0D1015", ("wand", .5, .5, .44, -15, 4), shade=(.5, 1.4, .1, .01))}
for k, f in MOTION.items(): f().resize((256, 256), L).save(OUT / f"motions/{k}.webp", quality=84, method=6)
for k, f in PACK.items(): f().resize((225, 225), L).quantize(200).save(OUT / f"effect-packs/{k}.png", optimize=True)
for k, n in dict(city="city", hills="meadow", ocean="landscape").items(): Image.open(f"{A.OUT}{n}.png").convert("RGB").resize((1080, 1080), L).save(OUT / f"presets/placeholders/{k}.webp", quality=82, method=6)
pose("E9F7FB", "A9DCEB", ("ring", .28, .3, .17, -25, 6), ("dice", .72, .3, .2, -20, 18), ("gift", .3, .72, .2, -32, 20), ("soccer-ball", .72, .72, .18, -25, 12), shade=(.5, 1.4, .1, .01)).resize((1080, 1080), L).save(OUT / "presets/placeholders/shapes.webp", quality=84, method=6)
for k, n in dict(picture="colour", picture2="balloon").items():
    size = Image.open(OUT / f"tutorial/{k}.jpg").size; im = Image.open(f"{A.OUT}{n}.png").convert("RGB"); s = max(size) ; im = im.resize((s, s), L); x, y = (s - size[0]) // 2, (s - size[1]) // 2; im.crop((x, y, x + size[0], y + size[1])).save(OUT / f"tutorial/{k}.jpg", quality=86)
