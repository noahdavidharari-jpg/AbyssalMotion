#!/usr/bin/env python3
"""Covers of the effect packs inside the app, drawn with the local engine (see tools/covers.py)."""
import json, os, re, subprocess, sys, time, zlib
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import numpy as np
from PIL import Image
sys.path.insert(0, str(Path(__file__).resolve().parent))
import covers as C
T = C.T; W = C.WORK / "packs"; W.mkdir(parents=True, exist_ok=True)
ALL = json.loads(Path(os.environ.get("PACK_EFFECTS", "/home/claude/packs/eff.json")).read_text()); OUT = T.PACK / "pack"; R = T.RENDER
FULL = {"color": ["portrait", "nightcity", "sunset", "meadow", "city", "cozy"], "blur": ["landscape", "city", "flower", "meadow"], "distort": ["colour", "balloon", "portrait", "city", "pepper"],
        "drawing": ["pepper", "portrait", "flower", "balloon"], "key": ["balloon", "landscape", "colour"], "opacity": ["colour", "flower", "meadow", "balloon"], "procedural": ["nightcity", "sunset", "landscape", "sea_bg"],
        "3d": ["colour", "portrait", "balloon", "city"], "move": ["balloon", "colour"], "repeat": ["flower", "colour", "pepper"], "other": ["city", "colour", "sunset", "portrait"]}
CUT = ["cat", "boy"]
PROGRESS = re.compile(r"progress|completion|complet|transition|reveal|wipe|dissolve|amount of|^time$", re.I)
SPECIAL = json.loads((Path(__file__).parent / "covers_packs.json").read_text()) if (Path(__file__).parent / "covers_packs.json").exists() else {}

def pick(key, names): return names[zlib.crc32(key.encode()) % len(names)]

def params(e, push, given):
    out = {}
    for p in e["params"]:
        v = p.get("default"); lo, hi = p.get("min"), p.get("max"); k = p.get("type")
        if k in ("float", "angle") and lo is not None and hi is not None:
            if PROGRESS.search(p["id"] + " " + p.get("label", "")) and abs(hi) <= 100 and hi > lo: v = lo + (hi - lo) * .45 if lo >= 0 else hi * .45
            elif push and abs(float(v or 0)) < 1e-6 and k == "float": v = hi * (.5 if push == 1 else .25)
            elif push == 2 and k == "float": v = float(v) + (hi - float(v)) * .4
        out[p["id"]] = v
    out.update(given)
    return out

def scene(key, e, v):
    """v: photo, cut (half size over the backdrop), push, params"""
    chosen = {**{p["id"]: p.get("default") for p in e["params"]}, **v.get("params", {})} if v.get("raw") else params(e, v.get("push", 0), v.get("params", {}))
    fx = f'<effect id="user.{key}" hidden="false">' + "".join(T.prop(p, chosen[p["id"]]) for p in e["params"] if chosen[p["id"]] is not None and p.get("type") != "wheel") + "</effect>"
    layers = [T.layer(1, v["under"])] if v.get("under") else []
    if v.get("text"): layers.append(T.words(2, v["text"], fx, 9999, size=v.get("size", 34)))
    else: layers.append(T.layer(2, v["photo"], fx, v.get("half") or R // 2, end=9999))
    return f'<scene title="thumb" width="{R}" height="{R}" fps="30" totalTime="10000" bgcolor="#00000000">' + "".join(layers) + "</scene>"

def run(tasks, seconds=25):
    """tasks: [(key, tag, variant)] -> W/key.tag.png"""
    def one(t):
        key, tag, v = t; f = W / f"{key}.{tag}.xml"; out = W / f"{key}.{tag}.png"
        out.unlink(missing_ok=True); f.write_text(scene(key, ALL[key], v)); jobs = W / f"{key}.{tag}.txt"
        jobs.write_text(f"{f} {v.get('frame', 36)} {out} \n")
        try: subprocess.run([C.HOST, "--list", str(jobs)], env=dict(os.environ, AUDIO=str(C.WORK / "levels.bin")), timeout=seconds, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        except subprocess.TimeoutExpired: pass
        jobs.unlink(); f.unlink(); return out.exists()
    with ThreadPoolExecutor(os.cpu_count()) as pool: return list(pool.map(one, tasks))

GROUND = (0x0C, 0x24, 0x36)
def flat(path):
    im = Image.open(path).convert("RGBA"); b = Image.new("RGBA", im.size, GROUND + (255,)); b.alpha_composite(im); return b.convert("RGB")
_src = {}
def source(v):
    k = (v.get("photo"), v.get("half"), v.get("under"))
    if k not in _src:
        b = C.photo(v["under"], C.WORK, {}, R).convert("RGBA") if v.get("under") else Image.new("RGBA", (R, R), GROUND + (255,))
        h = v.get("half") or R // 2; im = Image.open(C.WORK / f"{v['photo']}.png").convert("RGBA").resize((2 * h, 2 * h)); full = Image.new("RGBA", (R, R)); full.paste(im, (R // 2 - h, R // 2 - h)); b.alpha_composite(full); _src[k] = np.asarray(b.convert("RGB").resize((96, 96))).astype(float)
    return _src[k]
def score(path, v):
    """how much the picture shows: away from the plain photo, and not a flat colour"""
    try: a = np.asarray(flat(path).resize((96, 96))).astype(float)
    except Exception: return 0, 0
    return (np.abs(a - source(v)).mean() if v.get("photo") else 50), a.std((0, 1)).mean()

def variants(key, e):
    c = e["category"]; full = dict(photo=pick(key, FULL[c])); cut = dict(photo=pick(key + "c", CUT), under="grid", half=150)
    words = (e["name"] + " " + e.get("description", "")[:160]).lower()
    edge = re.search(r"\bedge|outline|stroke|border|bevel|extru|shadow|aura|contour|silhouette|matte|alpha|rim|emboss|transparent|floating|cutout|sticker", words)
    first, second = (cut, full) if edge and c != "blur" else (full, cut)
    return [first, dict(first, push=1), second, dict(second, push=1), dict(first, push=2, frame=75), dict(first, frame=12)]

def make(keys):
    chosen, todo = {}, {k: variants(k, ALL[k]) if k not in SPECIAL else [SPECIAL[k]] for k in keys}
    for n in range(6):
        tasks = [(k, str(n), vs[n]) for k, vs in todo.items() if n < len(vs)]
        if not tasks: break
        t = time.time(); run(tasks); print("volta", n, len(tasks), round(time.time() - t), "s", flush=True)
        for k, tag, v in tasks:
            d, s = score(W / f"{k}.{tag}.png", v); good = (d > 7 and s > 14) or k in SPECIAL; val = min(d, 40) * min(s, 30)
            if k not in chosen or val > chosen[k][0] or good: chosen[k] = (val, tag, good)
            if good: todo.pop(k)
    OUT.mkdir(exist_ok=True); weak = []
    for k, (val, tag, good) in chosen.items():
        p = W / f"{k}.{tag}.png"
        if not p.exists(): weak.append(k + " VAZIO"); continue
        if not good: weak.append(k)
        flat(p).resize((320, 320), Image.LANCZOS).save(OUT / f"{k}.webp", quality=74, method=6)
    return weak

def quiet(a):
    """share of the picture that is one plain tone"""
    q = (a // 20).astype(int); c = q[..., 0] * 400 + q[..., 1] * 20 + q[..., 2]; return np.bincount(c.ravel()).max() / c.size

def better(keys):
    """more tries for the effects whose first pictures said little; small corrections get a before and after"""
    from PIL import ImageDraw
    tasks = {}
    for k in keys:
        c = ALL[k]["category"]; names = (FULL[c] + ["nightcity", "portrait", "colour", "sunset"])[:6]; n = zlib.crc32(k.encode())
        tasks[k] = [dict(photo=names[(n + i) % len(names)], push=i % 3, frame=f) for i, f in enumerate((36, 75, 20, 120, 54, 200, 9, 150))]
    run([(k, f"b{i}", v) for k, vs in tasks.items() for i, v in enumerate(vs)])
    for k, vs in tasks.items():
        found = []
        for i, v in enumerate(vs):
            p = W / f"{k}.b{i}.png"
            if p.exists():
                d, s = score(p, v); a = np.asarray(flat(p).resize((96, 96))).astype(float); found.append((min(d, 30) * min(s, 50) * (1 - quiet(a)) ** 1.5, d, i))
        if not found: print("nada", k); continue
        _, d, i = max(found); im = flat(W / f"{k}.b{i}.png").resize((320, 320), Image.LANCZOS); v = vs[i]
        if d < 14:
            old = Image.open(C.WORK / f"{v['photo']}.png").convert("RGB").resize((320, 320), Image.LANCZOS); im.paste(old.crop((0, 0, 160, 320)), (0, 0)); ImageDraw.Draw(im).line([(160, 0), (160, 320)], fill=(255, 255, 255), width=4)
        im.save(OUT / f"{k}.webp", quality=74, method=6)

def sheet(keys, path, side=150, across=12):
    from PIL import ImageDraw
    rows = (len(keys) + across - 1) // across; im = Image.new("RGB", (across * side, rows * (side + 13)), (8, 16, 24)); d = ImageDraw.Draw(im)
    for n, k in enumerate(keys):
        x, y = n % across * side, n // across * (side + 13); f = OUT / f"{k}.webp"
        if f.exists(): im.paste(Image.open(f).convert("RGB").resize((side - 4, side - 4)), (x + 2, y))
        d.text((x + 3, y + side - 4), f"{n} {k.split('.', 1)[1][:22]}", fill=(210, 235, 240))
    im.save(path, quality=80)

def by_hand():
    """effects that read the picture behind the layer, which the local engine does not draw, and a few that want their own settings"""
    from PIL import ImageDraw, ImageFilter, ImageEnhance, ImageChops
    S = 320; get = lambda n: Image.open(C.WORK / f"{n}.png").convert("RGB").resize((S, S), Image.LANCZOS)
    line = lambda im: ImageDraw.Draw(im).line([(S // 2, 0), (S // 2, S)], fill=(255, 255, 255), width=4)
    def toned(im, a, b):
        g = np.asarray(im.convert("L")).astype(float)[..., None] / 255; return Image.fromarray((np.asarray(im) * .45 + .55 * (np.array(a) * (1 - g) + np.array(b) * g)).clip(0, 255).astype(np.uint8))
    out = {}
    base = get("landscape"); m = Image.new("L", (S, S)); ImageDraw.Draw(m).rounded_rectangle([60, 60, 260, 260], 26, fill=255); im = base.copy(); im.paste(ImageEnhance.Color(toned(base, (60, 10, 90), (255, 190, 90))).enhance(1.4), (0, 0), m); ImageDraw.Draw(im).rounded_rectangle([60, 60, 260, 260], 26, outline=(69, 240, 220), width=4); out["ultra-motion.adjustment-layer"] = im
    im = toned(get("city"), (70, 10, 90), (255, 200, 120)); im.paste(get("city").crop((0, 0, S // 2, S)), (0, 0)); line(im); out["toji-motion.lut-stealer"] = im
    im = toned(get("landscape"), (60, 20, 100), (255, 170, 110)); im.paste(get("sunset").resize((112, 112), Image.LANCZOS), (14, 14)); ImageDraw.Draw(im).rectangle([12, 12, 127, 127], outline=(255, 255, 255), width=4); out["ultra-motion.color-transfer"] = im
    duck = Image.open(C.WORK / "cat.png").convert("RGBA").resize((S, S)).split()[3].filter(ImageFilter.GaussianBlur(7)); h = np.asarray(duck).astype(float); gy, gx = np.gradient(h); y, x = np.mgrid[0:S, 0:S]; a = np.asarray(get("city")); out["toji-motion.gradient-displace"] = Image.fromarray(a[(y + gy * 5).clip(0, S - 1).astype(int), (x + gx * 5).clip(0, S - 1).astype(int)])
    a = np.asarray(get("nightcity")).astype(float); hot = np.where(a.mean(2, keepdims=True) > 150, a, 0); r = np.zeros_like(a)
    for k in range(70): r += np.roll(np.roll(hot, -int(k * 1.6), 0), int(k * 1.1), 1) * (1 - k / 70)
    out["ultra-motion.rays-generate"] = Image.fromarray((a + r * .07).clip(0, 255).astype(np.uint8))
    k = "toji-motion.3d-cube"; run([(k, "sky", dict(photo="sunset", raw=1))]); cube = Image.open(W / f"{k}.sky.png").convert("RGBA").resize((210, 210), Image.LANCZOS); im = get("sunset").filter(ImageFilter.GaussianBlur(9)).convert("RGBA"); im.alpha_composite(cube, (55, 55)); out["ultra-motion.cube-skybox"] = im.convert("RGB")
    raw = {"toji-motion.2d-grass": ("sunset", dict(AMOUNT=20, SCALE=1.6)), "toji-motion.isoline": ("sunset", dict(SCALE=.6, BRIGHTNESS=3)), "toji-motion.cosmic-starfield": ("nightcity", dict(AMOUNT=7, SCALE=.8)), "toji-motion.fake-3d": ("sunset", {}), "toji-motion.new-lensflare": ("sunset", {}), "ultra-motion.particle-dissolve": ("sunset", {}), "toji-motion.glitch-rgb": ("sunset", {}), "toji-motion.3d-fold": ("sunset", {})}
    for k, (photo, more) in raw.items():
        names = {p["id"].upper(): p["id"] for p in ALL[k]["params"]}; run([(k, "raw", dict(photo=photo, raw=1, params={names[n]: v for n, v in more.items() if n in names}))]); out[k] = flat(W / f"{k}.raw.png").resize((S, S), Image.LANCZOS)
    for k, im in out.items(): im.save(OUT / f"{k}.webp", quality=76, method=6)
    return list(out)

if __name__ == "__main__":
    keys = [k for k in ALL if not sys.argv[1:] or any(re.fullmatch(a, k) for a in sys.argv[1:])]
    print("\n".join(make(keys)))
