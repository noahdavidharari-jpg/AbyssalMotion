#!/usr/bin/env python3
"""Puts the effect packs inside the app.

python3 tools/embed_packs.py COMMUNITY_CHECKOUT

Toji Motion (GPL-3.0), AE and Gold Motion (CC BY 4.0) are written to shared/assets/effects/packs.json.
Ultra Motion gives no licence, so only its covers and translated names are ours to ship; the app fetches the pack itself."""
import base64, json, re, sys, zipfile
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]; OUT = ROOT / "shared/assets/effects"
INSIDE = {"toji-motion": "toji-motion", "studio-fx": "studio-fx", "compositor-fx": "compositor-fx", "classic-fx": "classic-fx", "gold-motion-looks": "gold-motion-looks"}
OLD = {"stylize": "drawing", "noise": "procedural", "beat": "move"}
KEEP = ("id", "name", "category", "description", "params", "sksl", "passes", "images", "repeat", "when", "version")

def moves():
    text = (ROOT / "shared/kotlin/app/absentmotion/effects/AddedEffects.kt").read_text(); out = {}
    block = text[text.index("private val MovedEffects"):text.index("private fun movedCategory")]
    for old, body in re.findall(r'"([\w0-9]+)" to mapOf\((.*?)\n    \)', block, re.S): out.update({(old, k): v for k, v in re.findall(r'"([\w.-]+)" to "(\w+)"', body)})
    for old, body in re.findall(r'^    "([\w0-9]+)" to mapOf\(([^\n]*)\),$', block, re.M): out.update({(old, k): v for k, v in re.findall(r'"([\w.-]+)" to "(\w+)"', body)})
    return out

def slug(author): return re.sub(r"[^a-z0-9]+", "-", author.lower()).strip("-")[:32]

def read(checkout, pack):
    moved = moves()
    with zipfile.ZipFile(Path(checkout) / f"effects/{pack}/{pack}.abmfx") as z:
        for name in sorted(z.namelist()):
            j = json.loads(z.read(name)); key = f"{slug(j['author'])}.{j['id']}"; c = j["category"]
            j["category"] = moved.get((c, key)) or OLD.get(c, c)
            yield key, j, c

if __name__ == "__main__":
    packs = []
    for old in OUT.glob("pack_*.png"): old.unlink()
    for pack in INSIDE:
        effects = []
        for key, j, c in read(sys.argv[1], pack):
            e = {k: j[k] for k in KEEP if k in j}
            e["moves"] = c == "move"
            if not e["moves"]: del e["moves"]
            if e.get("images"):
                made = {}
                for n, data in e["images"].items():
                    f = "pack_" + re.sub(r"[^a-z0-9_-]", "_", f"{key}_{n}".lower()) + ".png"; (OUT / f).write_bytes(base64.b64decode(data)); made[n] = f
                e["images"] = made
            effects.append(e); author = j["author"]; licence = j["licence"]
        packs.append({"pack": pack, "creator": slug(author), "author": author, "licence": licence, "effects": effects}); print(pack, len(effects))
    (OUT / "packs.json").write_text(json.dumps(packs, ensure_ascii=False, separators=(",", ":")))
