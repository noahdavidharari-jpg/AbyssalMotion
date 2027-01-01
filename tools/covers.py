#!/usr/bin/env python3
"""Draws the effect covers of Abyssal Motion with the local engine instead of an emulator.
The pictures come from tools/covers_art.py, drawn with the app's own 3D models."""
import json, os, re, subprocess, sys, types
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw
sys.path.insert(0, str(Path(__file__).resolve().parent))
fake = types.ModuleType("sdk"); fake.PACKAGE = "app"; fake.adb_command = lambda: ["true"]; sys.modules["sdk"] = fake
import effect_thumbs as T
WORK = Path(os.environ.get("COVERS", "/home/claude/cov/work")); ART = WORK.parent; HOST = os.environ.get("HOST_BIN", "/home/claude/sk/host")
FONTS = T.ROOT / "shared/assets/fonts"
T.adb = lambda *a: ""
T.push = lambda local, name: None
T.APP_PATH = str(WORK); T.MOVIE = 432; T.BACKDROP = (0x0C, 0x24, 0x36, 255); T.WORKERS = 2; T.CHUNK = 900
T.PKG = "app"; T.BEAT = "beat.wav"
FONT = {"Montserrat": "Fredoka/Fredoka-Bold.ttf", "Raleway": "Raleway/Raleway-Variable.ttf"}

def photo(name, work, made, side=T.RENDER, width=960):
    if name in made and made[name].width == side: return made[name]
    flat = {"stage": ("#1B5A74", "#0C2C42", .6), "wall": ("#12394F", "#12394F", 2), "studio": ("#8CCBD6", "#8CCBD6", 2), "sand": ("#F0D9A8", "#F0D9A8", 2)}
    if name == "grid":
        im = Image.new("RGB", (side * 2, side * 2), (10, 32, 48)); d = ImageDraw.Draw(im)
        for y in range(0, side * 2 + 1, 48):
            for x in range(0, side * 2 + 1, 48): d.ellipse([x - 4, y - 4, x + 4, y + 4], fill=(36, 88, 110))
        im = im.resize((side, side), Image.LANCZOS)
    elif name in flat:
        from PIL import ImageColor
        a, b, line = flat[name]; y = np.linspace(0, 1, side)[:, None, None]; tone = np.where(y < line, np.array(ImageColor.getrgb(a)) * (.8 + .3 * y / line), np.array(ImageColor.getrgb(b)) * (.7 + .5 * (y - line) / max(1 - line, 1e-3)))
        im = Image.fromarray(np.broadcast_to(tone, (side, side, 3)).clip(0, 255).round().astype(np.uint8), "RGB")
    elif name in ("heart", "heartedge"):
        rows = ["................", "..#.....####....", "..##...######...", "..###.########..", "..############..", "...##########.#.", "..############..", "..###.########..", "..##...######...", "..#.....####....", "................"]
        rows = ["." * 16] * 2 + rows + ["." * 16] * 3; small = Image.new("RGBA", (16, 16))
        for y, r in enumerate(rows):
            for x, c in enumerate(r):
                if c == "#": small.putpixel((x, y), (255, 138, 43, 255) if x not in (7, 11) else (255, 255, 255, 255))
        small.putpixel((11, 6), (20, 30, 40, 255)); im = small.resize((side, side), Image.NEAREST)
        if name == "heartedge": im = Image.alpha_composite(Image.new("RGBA", (16, 16), (255, 255, 255, 255)), small).convert("RGB").resize((side, side), Image.NEAREST, box=(7, 3, 15, 11))
    else: im = Image.open(ART / f"{name}.png").resize((side, side), Image.LANCZOS)
    made[name] = im
    return im
T.photo = photo

SAY = {"Text&#10;Progress": "Texto", "Typewriter": "Digitando", "Text&#10;Transform": "Texto&#10;vivo", "Random&#10;Text": "Sorteio", "Scramble": "Mistura", "Font Weight": "Peso", "Text&#10;Spacing": "Espaço", "Text&#10;Shake": "Treme!", "ABSENT MOTION": "ABYSSAL MOTION", "DROP": "CAIU", "3D": "3D",
       "Nervous": "Nervoso", "Scared": "Medo", "Floaty": "Leve", "Wavy": "Onda", "Dizzy": "Tonto", "Wobbly": "Mole", "Wave": "Onda", "Spin&#10;Cascade": "Giro", "Monster": "Monstro", "Robot": "Robô", "Hero": "Herói", "Fade In&#10;by Word": "Uma&#10;a uma", "Slide Up&#10;by Letter": "Letra&#10;por letra", "Pop In": "Pop!", "Uneasy,&#10;so uneasy": "Inquieto,&#10;tão inquieto", "Fast&#10;Talker": "Fala&#10;rápido", "Text&#10;Blips": "Bip&#10;bip"}
old_words = T.words
def words(id, content, *a, **k): return old_words(id, SAY.get(content, content), *a, **k)
T.words = words

class Batch(T.Batch):
    def run(self):
        jobs = []
        for j in self.jobs:
            x, f, out, *size = j.split(); p = self.stage / Path(x).name
            s = p.read_text(); s = re.sub(r'font="googlefonts\?name=(\w+)&amp;weight=(\d+)"', lambda m: f'font="x" _fontPath="{FONTS / FONT[m[1]]}" _fontWeight="{m[2]}"', s); p.write_text(s)
            jobs.append(f"{p} {f} {self.raw / (out + '.png')} {size[0] if size else ''}")
        order = {}
        for j in jobs: order.setdefault(j.split()[0], []).append(j)
        parts = [[], []]
        for k, g in enumerate(sorted(order.values(), key=len, reverse=True)): parts[k % 2] += g
        runs = []
        for k, p in enumerate(parts):
            f = self.work / f"jobs{k}.txt"; f.write_text("\n".join(p) + "\n"); runs.append(subprocess.Popen([HOST, "--list", str(f)], env=dict(os.environ, AUDIO=str(WORK / "levels.bin"))))
        for r in runs:
            if r.wait(): print("motor parou", r.returncode, flush=True)
        late = {}
        for j in jobs:
            if not Path(j.split()[2]).exists(): late.setdefault(j.split()[0], []).append(j)
        for g in late.values():
            f = self.work / "late.txt"; f.write_text("\n".join(g) + "\n"); subprocess.run([HOST, "--list", str(f)], env=dict(os.environ, AUDIO=str(WORK / "levels.bin")))
        for j in jobs:
            p = Path(j.split()[2])
            if not p.exists(): print("faltou", p.name, flush=True); Image.new("RGBA", (T.THUMB, T.THUMB)).save(p)
T.Batch = Batch
T.SLOW = WORK / "slow"; T.SLOW.mkdir(parents=True, exist_ok=True)

def levels(path):
    """a 120 bpm beat as the 36 numbers per 10 ms that the engine reads: level, bass, mid, treble and 32 bands"""
    t = np.arange(500) / 100; kick = np.exp(-7 * (t % .5)); hat = np.exp(-16 * ((t + .25) % .5)) ; step = np.exp(-9 * (t % .125)); r = np.random.RandomState(4)
    bands = np.stack([np.clip((kick * np.exp(-k / 5) + step * .7 * r.uniform(.3, 1, 40)[(t / .125).astype(int) % 40] * np.exp(-((k - 14) / 9) ** 2) + hat * .6 * np.exp(-((k - 27) / 6) ** 2)) * .95, 0, 1) for k in range(32)], 1)
    Path(path).write_bytes((np.column_stack([bands.mean(1) * 1.6, kick * .95, step * .7, hat * .7, bands]).clip(0, 1) * 255).astype(np.uint8).tobytes())
WORK.mkdir(parents=True, exist_ok=True); levels(WORK / "levels.bin")

sw = lambda a, b, h=.25: {"swing": [a, b], "hold": h}
OWN = {
    "vignetteblur": dict(photo="landscape", params=dict(kind=1, blur=130, radius=.4, feather=.4, center=[.5, .5])),
    "clarity": dict(photo="city", split=.5, params=dict(amount=1.2, dehaze=.5, detail=1, saturation=.25)),
    "colorlooks": dict(photo="meadow", split=.5, params=dict(look=1, strength=1.2)),
    "skinsmooth": dict(photo="portrait", split=.5, params=dict(amount=1, reach=18, texture=0, edges=.3, glow=.4)),
    "filmlook": dict(photo="sunset", animate=16, params=dict(halation=1.4, grain=.55, dust=.4, corners=.6, fade=.4)),
    "impact": dict(photo="cat", under="wall", animate=16),
    "floorreflection": dict(photo="cat", under="sea_bg", half=120, animate=20, params=dict(strength=.75, water=.9, reach=.8)),
    "cinemabars": dict(photo="city", frame=20), "speedlines": dict(photo="colour", animate=10, params=dict(clear=.35, density=.75)),
    "lightleak": dict(photo="portrait", animate=36, params=dict(strength=1.5)),
    "bokehlights": dict(photo="nightcity", animate=36, params=dict(colors=2, discSize=.55, amount=.75, brightness=.9)),
    "papercutout": dict(photo="cat", under="grid", half=170, params=dict(border=26, rough=.8, shadow=.6, drop=20)),
    "rainglass": dict(photo="nightcity", animate=36, params=dict(dropSize=.9, amount=.9, blur=34)),
    "organicreveal": dict(photo="colour", animate=30, params=dict(progress=sw(1, 0))), "burnreveal": dict(photo="landscape", animate=30, params=dict(progress=sw(0, .8))),
    "shapereveal": dict(photo="balloon", animate=28, params=dict(progress=sw(0, 1), shape=1)), "stripsreveal": dict(photo="colour", animate=28, params=dict(progress=sw(0, 1))),
    "tilesreveal": dict(photo="city", animate=28, params=dict(progress=sw(0, 1), kind=1, tiles=7)), "sliceshift": dict(photo="colour", animate=16, params=dict(amount=sw(0, .35), split=.6)),
    "pixelstretch": dict(photo="balloon", animate=20, params=dict(reach=sw(.1, .9))), "thermalvision": dict(photo="cozy"), "starglints": dict(photo="nightcity", animate=20, params=dict(intensity=1.4)),
    "prismlens": dict(photo="colour", params=dict(clear=.15, spread=.25)), "heathaze": dict(photo="sunset", animate=24, params=dict(strength=2.5)), "infinitezoom": dict(photo="balloon", animate=30, params=dict(twist=1, inner=.3)),
    "rimlight": dict(photo="cat", under="wall", half=170, params=dict(blur=40, strength=2, second=1.4)), "innershadow": dict(photo="cat", under="studio", half=170, params=dict(offset_=18, blur=34)),
    "neonsign": dict(layout="text", text="Abyss", size=34, under="grid", animate=24, params=dict(tube=7)), "metaltext": dict(layout="text", text="Abyss", size=34, under="grid"),
    "glitter": dict(layout="text", text="Abyss", size=34, under="grid", animate=20, params=dict(grain=5)), "fireedges": dict(photo="cat", under="wall", half=150, animate=24, params=dict(reach=120)),
    "frostedges": dict(photo="landscape"), "multistroke": dict(photo="cat", under="grid", half=165, params=dict(w1=12, w2=12, w3=0)), "tvoff": dict(photo="meadow", animate=24, params=dict(progress=sw(0, 1))),
    "pencilsketch": dict(photo="pepper"), "comicbook": dict(photo="pepper"), "oilpaint": dict(photo="meadow"), "crtscreen": dict(photo="nightcity", animate=16), "hologram": dict(photo="cat", under="sea_bg", half=170, animate=24),
    "reededglass": dict(photo="flower"), "synthgrid": dict(photo="sunset", animate=24), "videoblur": dict(photo="landscape", still=1),
}
import math
def net(half, moved):
    o = f'<property name="meshBox" type="vec4" value="{-half},{-half},{half},{half}"/>'
    return o + "".join(f'<property name="node{r}_{c}" type="vec2" value="{x:.1f},{y:.1f}"/>' for (r, c), (x, y) in moved.items())
OWN["meshwarp"] = dict(photo="colour", under="grid", half=130, xml=net(130, {(r, c): (48 * math.sin(r * 1.4), 40 * math.sin(c * 1.5 + r * .6)) for r in range(4) for c in range(4)}))
OWN["objecttrack"] = dict(photo="city", params={}); OWN["spritecontroller"] = dict(photo="cat", under="grid", half=110); OWN["collider2d"] = dict(photo="cat", under="grid", half=110)
T.SHOWCASE["effects"].update(OWN)
_e = T.SHOWCASE["effects"]
def px(x, y): return [round(x * 177), round(-(y - .06) * 177)]
_e["bones"] = dict(photo="boy", under="grid", animate=24, params=dict(softness=.3), joints=[
    [0, *px(0, 0)], [1, *px(0, .3)], [2, *px(0, .55), [-9, 9, -9]], [3, *px(0, .95)],
    [2, *px(-.2, .38), [-55, -20, -55]], [5, *px(-.45, .36), [-40, 20, -40]], [6, *px(-.74, .33)], [2, *px(.2, .38), [60, 30, 60]], [8, *px(.45, .36)], [9, *px(.74, .33)],
    [1, *px(-.12, -.06)], [11, *px(-.14, -.42)], [12, *px(-.15, -.84)], [1, *px(.12, -.06), [-8, 10, -8]], [14, *px(.14, -.42)], [15, *px(.15, -.84)]])
_e["replacecolor"]["params"].update(source="#7a3fc4", target="#ff8a1f")
_e["innerblur"]["half"] = 170
for k in ("huesaturation", "polar"): _e[k]["limit"] = 260000
_e["denoise"]["photo"] = "noisy"
_e["skinsmooth"].update(photo="rough", params=dict(amount=1, reach=30, texture=0, edges=0, onlySkin=0))
_e["floorreflection"].update(photo="landscape", half=[170, 96])
_e["burnreveal"].update(photo="jellyfish", under="grid", half=130, animate=22, step=2)

def made_by_hand():
    """covers that explain a tool instead of showing a filter"""
    side = T.THUMB * 2; get = lambda n: photo(n, WORK, {}, side).convert("RGBA"); out = {}
    im = get("city"); d = ImageDraw.Draw(im)
    for box in ((20, 300, 150, 384),): d.rectangle(box, outline=(69, 240, 220, 255), width=5); d.line([(box[0] - 8, (box[1] + box[3]) / 2), (box[0] + 20, (box[1] + box[3]) / 2)], fill=(69, 240, 220, 255), width=5); d.ellipse([78, 335, 92, 349], fill=(69, 240, 220, 255))
    out["objecttrack"] = im
    im = photo("grid", WORK, {}, side).convert("RGBA"); duck = get("cat").resize((128, 128), Image.LANCZOS); d = ImageDraw.Draw(im)
    for k in range(9):
        x, y = k % 3 * 128, k // 3 * 128; im.alpha_composite(duck.rotate((k - 4) * 7, Image.BICUBIC), (x, y - abs(k % 3 - 1) * 6 if y else y)); d.rectangle([x + 2, y + 2, x + 125, y + 125], outline=(69, 240, 220, 255) if k == 4 else (70, 110, 130, 255), width=5 if k == 4 else 2)
    out["spritecontroller"] = im
    im = photo("grid", WORK, {}, side).convert("RGBA"); duck = get("cat").resize((170, 170), Image.LANCZOS); d = ImageDraw.Draw(im)
    for x, y, a in ((18, 196, 0), (190, 186, -24), (96, 46, 18)):
        im.alpha_composite(duck.rotate(a, Image.BICUBIC), (x, y)); q = [(x + 85 + 78 * (c * math.cos(math.radians(a)) + s * math.sin(math.radians(a))), y + 85 + 74 * (s * math.cos(math.radians(a)) - c * math.sin(math.radians(a)))) for c, s in ((-1, -1), (1, -1), (1, 1), (-1, 1))]; d.line(q + q[:1], fill=(69, 240, 220, 255), width=4)
    d.rectangle([0, 356, side, 364], fill=(69, 240, 220, 255)); out["collider2d"] = im
    from PIL import ImageFont
    im = photo("grid", WORK, {}, side).convert("RGBA"); d = ImageDraw.Draw(im)
    for k, w in enumerate((150, 350, 550, 750, 900)):
        f = ImageFont.truetype(str(FONTS / "Raleway/Raleway-Variable.ttf"), 62); f.set_variation_by_axes([w]); d.text((side / 2, 62 + k * 66), "Abyssal", font=f, fill=(255, 255, 255, 255) if k != 2 else (69, 240, 220, 255), anchor="mm")
    out["fontweight"] = im
    im = photo("grid", WORK, {}, side).convert("RGBA"); d = ImageDraw.Draw(im); f = ImageFont.truetype(str(FONTS / "Fredoka/Fredoka-Bold.ttf"), 50)
    for k, gap in enumerate((-4, 4, 14, 26)):
        word = "ESPAÇO"; total = sum(f.getlength(c) for c in word) + gap * (len(word) - 1); x = (side - total) / 2
        for c in word: d.text((x, 66 + k * 84), c, font=f, fill=(255, 255, 255, 255) if k != 3 else (69, 240, 220, 255), anchor="lm"); x += f.getlength(c) + gap
    out["textspacing"] = im
    import covers_art as A
    bg = A.grad((0, "6FC4F2"), (.62, "D9F1FF"), (.62, "5C6678"), (1, "3E4656")); a = np.zeros((A.S, A.S, 4)); n = 28
    for k in range(n): a += np.asarray(A.models([("sports-car", .5 + .012 * (k - n / 2), .6, .3, -8, 8)]).convert("RGBA")).astype(float) * np.array([1, 1, 1, 1]) if 0 else 0
    car = A.models([("sports-car", .5, .6, .32, -8, 8)]); f = np.asarray(car).astype(float); f[..., :3] *= f[..., 3:] / 255; acc = sum(np.roll(f, int((k - n / 2) * 7), 1) for k in range(n)) / n; al = acc[..., 3:]; m = np.concatenate([acc[..., :3] / np.maximum(al / 255, 1e-3), al], 2).clip(0, 255).astype(np.uint8)
    im = A.over(bg, Image.fromarray(m, "RGBA")); im = im.resize((side, side), Image.LANCZOS); still = A.over(bg, car).resize((side, side), Image.LANCZOS); im.paste(still.crop((0, 0, side // 2, side)), (0, 0)); ImageDraw.Draw(im).line([(side // 2, 0), (side // 2, side)], fill=(255, 255, 255), width=5); out["videoblur"] = im
    for k, im in out.items():
        T.save_still(im.convert("RGB").resize((T.THUMB,) * 2, Image.LANCZOS), T.PACK / "thumb" / f"{k}.webp", 82, method=6); T.save_still(im.convert("RGB").resize((T.HERO,) * 2, Image.LANCZOS), T.PACK / "thumb" / f"{k}.hero.avif", T.HERO_QUALITY)
        (T.PACK / "thumb" / f"{k}.loop.mp4").unlink(missing_ok=True)

if __name__ == "__main__":
    if sys.argv[1:] == ["--hand"]: made_by_hand()
    else: T.main()
