"""python3 build.py [id ...] - writes shared/assets/models/*.glb and index.json"""
import importlib, os, sys, time
from multiprocessing import Pool
import kit
SETS = [s for s in ('characters', 'animals', 'nature', 'food', 'home', 'tech', 'vehicles', 'city', 'space', 'things', 'signs') if os.path.exists(os.path.join(os.path.dirname(os.path.abspath(__file__)), s + '.py'))]
for s in SETS: importlib.import_module(s)
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../shared/assets/models')
def one(id):
    t = time.time()
    try: data, tris = kit.glb(kit.MODELS[id]['parts'])
    except Exception as e: return f'ERRO {id}: {e!r}'
    open(f'{OUT}/{id}.glb', 'wb').write(data); return f'{id} {len(data) // 1024}KB {tris} {time.time() - t:.0f}s'
if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True); want = sys.argv[1:] or list(kit.MODELS)
    with Pool(2) as p:
        for r in p.imap_unordered(one, want): print(r, flush=True)
    kit.json.dump([{k: v for k, v in m.items() if k != 'parts' and v is not None} for m in kit.MODELS.values()], open(f'{OUT}/index.json', 'w'), ensure_ascii=False, indent=0)
