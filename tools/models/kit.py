"""Small signed-distance kit that draws the ready 3D models of Abyssal Motion and writes them as GLB."""
import json, math, struct
import numpy as np
from skimage.measure import marching_cubes
import fast_simplification

D = math.pi / 180


class S:
    def __init__(s, f): s.f = f
    def __or__(s, o): return S(lambda x, y, z: np.minimum(s.f(x, y, z), o.f(x, y, z)))
    def __and__(s, o): return S(lambda x, y, z: np.maximum(s.f(x, y, z), o.f(x, y, z)))
    def __sub__(s, o): return S(lambda x, y, z: np.maximum(s.f(x, y, z), -o.f(x, y, z)))
    def mv(s, a, b=0, c=0): return S(lambda x, y, z: s.f(x - a, y - b, z - c))
    def rx(s, d): k, n = math.cos(d * D), math.sin(d * D); return S(lambda x, y, z: s.f(x, k * y + n * z, k * z - n * y))
    def ry(s, d): k, n = math.cos(d * D), math.sin(d * D); return S(lambda x, y, z: s.f(k * x - n * z, y, k * z + n * x))
    def rz(s, d): k, n = math.cos(d * D), math.sin(d * D); return S(lambda x, y, z: s.f(k * x + n * y, k * y - n * x, z))
    def sc(s, a, b=None, c=None):
        b = a if b is None else b; c = a if c is None else c; m = min(a, b, c)
        return S(lambda x, y, z: s.f(x / a, y / b, z / c) * m)
    def mx(s): return S(lambda x, y, z: s.f(np.abs(x), y, z))
    def mz(s): return S(lambda x, y, z: s.f(x, y, np.abs(z)))
    def rnd(s, r): return S(lambda x, y, z: s.f(x, y, z) - r)
    def shell(s, t): return S(lambda x, y, z: np.abs(s.f(x, y, z)) - t)
    def warp(s, g): return S(lambda x, y, z: s.f(*g(x, y, z)))
    def add(s, g): return S(lambda x, y, z: s.f(x, y, z) + g(x, y, z))
    def rep(s, n, off=0.):
        def f(x, y, z):
            a = np.arctan2(z, x) - off; w = 2 * math.pi / n; a = (a + w / 2) % w - w / 2; r = np.hypot(x, z)
            return s.f(r * np.cos(a), y, r * np.sin(a))
        return S(f)
    def arr(s, *at): return U(*[s.mv(*p) for p in at])
    def up(s, c): return s & S(lambda x, y, z: c - y)
    def down(s, c): return s & S(lambda x, y, z: y - c)


def U(*p): return S(lambda x, y, z: np.minimum.reduce([q.f(x, y, z) for q in p]))
def smin(a, b, k): h = np.maximum(k - np.abs(a - b), 0) / k; return np.minimum(a, b) - h * h * k / 4
def su(k, *p):
    def f(x, y, z):
        d = p[0].f(x, y, z)
        for q in p[1:]: d = smin(d, q.f(x, y, z), k)
        return d
    return S(f)
def ss(k, a, b): return S(lambda x, y, z: -smin(-a.f(x, y, z), b.f(x, y, z), k))
def si(k, a, b): return S(lambda x, y, z: -smin(-a.f(x, y, z), -b.f(x, y, z), k))
def half(nx, ny, nz, d=0.): return S(lambda x, y, z: nx * x + ny * y + nz * z - d)


def ball(r, x=0, y=0, z=0): return S(lambda a, b, c: np.sqrt((a - x) ** 2 + (b - y) ** 2 + (c - z) ** 2) - r)
def ell(a, b, c, X=0, Y=0, Z=0):
    def f(x, y, z):
        x = x - X; y = y - Y; z = z - Z
        k = np.sqrt((x / a) ** 2 + (y / b) ** 2 + (z / c) ** 2); g = np.sqrt((x / a / a) ** 2 + (y / b / b) ** 2 + (z / c / c) ** 2)
        return k * (k - 1) / np.maximum(g, 1e-6)
    return S(f)
def _rounded(d, r):
    return np.minimum(np.maximum.reduce(d), 0) + np.sqrt(sum(np.maximum(v, 0) ** 2 for v in d)) - r
def box(w, h, d, r=.03, x=0, y=0, z=0):
    return S(lambda a, b, c: _rounded([np.abs(a - x) - w / 2 + r, np.abs(b - y) - h / 2 + r, np.abs(c - z) - d / 2 + r], r))
def cyl(R, h, r=.03, x=0, y=0, z=0):
    return S(lambda a, b, c: _rounded([np.hypot(a - x, c - z) - R + r, np.abs(b - y) - h / 2 + r], r))
def cz(R, h, r=.03, x=0, y=0, z=0): return cyl(R, h, r).rx(90).mv(x, y, z)
def cx(R, h, r=.03, x=0, y=0, z=0): return cyl(R, h, r).rz(90).mv(x, y, z)
def tor(R, r, x=0, y=0, z=0): return S(lambda a, b, c: np.hypot(np.hypot(a - x, c - z) - R, b - y) - r)
def tz(R, r, x=0, y=0, z=0): return tor(R, r).rx(90).mv(x, y, z)
def cap(a, b, ra, rb=None):
    rb = ra if rb is None else rb; d = np.subtract(b, a).astype(float); l = float(d @ d) or 1e-9
    def f(x, y, z):
        t = np.clip(((x - a[0]) * d[0] + (y - a[1]) * d[1] + (z - a[2]) * d[2]) / l, 0, 1)
        return np.sqrt((x - a[0] - d[0] * t) ** 2 + (y - a[1] - d[1] * t) ** 2 + (z - a[2] - d[2] * t) ** 2) - (ra + (rb - ra) * t)
    return S(f)


def spline(pts, n=6, closed=False):
    p = np.array(pts, float); m = len(p); out = []
    for i in range(m if closed else m - 1):
        q = [p[(i + k) % m] if closed else p[min(max(i + k, 0), m - 1)] for k in (-1, 0, 1, 2)]
        for t in np.arange(n) / n: out.append(.5 * (2 * q[1] + (q[2] - q[0]) * t + (2 * q[0] - 5 * q[1] + 4 * q[2] - q[3]) * t * t + (3 * q[1] - q[0] - 3 * q[2] + q[3]) * t ** 3))
    if not closed: out.append(p[-1])
    return np.array(out)
def tube(pts, r, n=6, closed=False):
    """pts: (x,y,z) or (x,y,z,radius factor)"""
    q = spline([tuple(p) + (1.,) if len(p) == 3 else p for p in pts], n, closed)
    if closed: q = np.vstack([q, q[:1]])
    def f(x, y, z):
        best = None
        for a, b in zip(q, q[1:]):
            d = b - a; l = d[:3] @ d[:3] or 1e-9; t = np.clip(((x - a[0]) * d[0] + (y - a[1]) * d[1] + (z - a[2]) * d[2]) / l, 0, 1)
            v = np.sqrt((x - a[0] - d[0] * t) ** 2 + (y - a[1] - d[1] * t) ** 2 + (z - a[2] - d[2] * t) ** 2) - r * (a[3] + d[3] * t)
            best = v if best is None else np.minimum(best, v)
        return best
    return S(f)


def sd2(poly):
    P = np.array(poly, float)
    def f(x, y):
        best = np.full(x.shape, 1e9); sign = np.ones(x.shape)
        for a, b in zip(P, np.roll(P, -1, 0)):
            ex, ey = b - a; wx = x - a[0]; wy = y - a[1]; t = np.clip((wx * ex + wy * ey) / max(ex * ex + ey * ey, 1e-12), 0, 1)
            best = np.minimum(best, (wx - ex * t) ** 2 + (wy - ey * t) ** 2)
            c1 = y >= a[1]; c2 = y < b[1]; c3 = ex * wy > ey * wx
            sign = np.where((c1 & c2 & c3) | (~c1 & ~c2 & ~c3), -sign, sign)
        return sign * np.sqrt(best)
    return f
def ext(poly, depth, r=.03, grow=0.):
    g = sd2(poly)
    return S(lambda x, y, z: _rounded([g(x, y) + r - grow, np.abs(z) - depth / 2 + r], r))
def lathe(profile, r=0., n=0):
    """profile: (radius, y) from the bottom to the top"""
    p = spline(profile, n) if n else np.array(profile, float)
    g = sd2(np.vstack([p, p[::-1] * (-1, 1)]))
    return S(lambda x, y, z: g(np.hypot(x, z), y) - r)
def star(n, R, r, turn=90): return [((R if k % 2 == 0 else r) * math.cos((turn + 180 * k / n) * D), (R if k % 2 == 0 else r) * math.sin((turn + 180 * k / n) * D)) for k in range(2 * n)]
def ngon(n, R, turn=90): return [(R * math.cos((turn + 360 * k / n) * D), R * math.sin((turn + 360 * k / n) * D)) for k in range(n)]
def heart(k=1.): return [(k * math.sin(a) ** 3, k * (13 * math.cos(a) - 5 * math.cos(2 * a) - 2 * math.cos(3 * a) - math.cos(4 * a)) / 16) for a in np.arange(48) * math.pi / 24]
def rect(w, h, x=0, y=0): return [(x - w / 2, y - h / 2), (x + w / 2, y - h / 2), (x + w / 2, y + h / 2), (x - w / 2, y + h / 2)]


def hit(seed, n, lo=-1., hi=1.): return np.random.RandomState(seed).uniform(lo, hi, n)
def spots(seed, n, r):
    v = np.random.RandomState(seed).normal(size=(n, 3)); return v / np.linalg.norm(v, axis=1)[:, None] * r


def grad(s, p, e):
    g = np.stack([s.f(*(p + np.eye(3)[k] * e).T) - s.f(*(p - np.eye(3)[k] * e).T) for k in range(3)], 1) / (2 * e)
    return g
def unit(v): return v / np.maximum(np.linalg.norm(v, axis=-1, keepdims=True), 1e-9)


class Part:
    def __init__(s, name, color, shape, m=0., r=.5, a=1., g=0., tol=1., fine=1.): s.__dict__.update(name=name, color=color, shape=shape, m=m, r=r, a=a, g=g, tol=tol, fine=fine)


def meshed(part, room=1.75):
    s = part.shape; n = 56; ax = np.linspace(-room, room, n); step = ax[1] - ax[0]
    X = np.meshgrid(ax, ax, ax, indexing='ij'); d = s.f(*[v.ravel() for v in X]).reshape(n, n, n)
    near = np.argwhere(d < step * 1.1)
    if len(near) == 0: raise ValueError('vazio ' + part.name)
    lo = ax[near.min(0)] - step * .6; hi = ax[near.max(0)] + step * .6
    for pas in range(2):
        cells = 30 if pas == 0 else 84 * part.fine
        size = hi - lo; h = max(size) / cells
        if pas: h = min(h, max(.028, max(size) / 110)) if part.fine <= 1 else h
        hs = np.minimum(h, size / (8 if pas == 0 else 11)); k = np.ceil(size / hs).astype(int) + 1
        g = [lo[i] + np.arange(k[i]) * hs[i] for i in range(3)]; X = np.meshgrid(*g, indexing='ij')
        d = s.f(*[v.ravel() for v in X]).reshape(*k)
        if pas == 0:
            near = np.argwhere(d < h * 1.1)
            if len(near) == 0: raise ValueError('vazio ' + part.name)
            a = lo.copy(); lo = a + near.min(0) * hs - hs * 1.2; hi = a + near.max(0) * hs + hs * 1.2
    v, f, _, _ = marching_cubes(d.astype(np.float32), 0); v = v * hs + lo; h = min(hs) * .5 + h * .5 if min(hs) > h * .5 else min(hs) * 1.2
    for _ in range(3):
        g = grad(s, v, h * .25); w = s.f(*v.T); q = (g * g).sum(1); move = (w / np.maximum(q, .2))[:, None] * g
        v = v - np.clip(move, -h * .5, h * .5)
    tol = .0035 * part.tol * (.6 if part.r < .3 else 1)
    def off(v, f):
        c = v[f].mean(1); g = np.linalg.norm(grad(s, c, h * .25), axis=1); return np.percentile(np.abs(s.f(*c.T)) / np.maximum(g, .3), 96)
    best = (v, f)
    most = int(3600 * part.fine)
    for keep in (.7, .45, .3, .2, .13, .085, .055, .035, .02, .012, .007):
        if len(f) * keep < 60: break
        a, b = fast_simplification.simplify(v.astype(np.float32), f.astype(np.int32), target_reduction=1 - keep, agg=5)
        a = a.astype(float)
        if off(a, b) > tol and len(best[1]) <= most: break
        best = (a, b)
    v, f = best
    c = np.cross(v[f[:, 1]] - v[f[:, 0]], v[f[:, 2]] - v[f[:, 0]]); area = np.linalg.norm(c, axis=1); f = f[area > 1e-9]; fn = unit(c[area > 1e-9])
    if (unit(grad(s, v[f].mean(1), h * .25)) * fn).sum(1).mean() < 0: f = f[:, ::-1]; fn = -fn
    vn = unit(grad(s, v, h * .5))
    flat = np.ones(len(f), bool)
    for w in ((.6, .2, .2), (.2, .6, .2), (.2, .2, .6)):
        flat &= (unit(grad(s, (v[f] * np.array(w)[None, :, None]).sum(1), h * .3)) * fn).sum(1) > .9999
    corner = vn[f].copy(); corner[flat] = fn[flat][:, None]
    by = {}
    for t in np.nonzero(flat)[0]:
        for i in f[t]: by.setdefault(i, []).append(fn[t])
    for t in np.nonzero(~flat)[0]:
        for k in range(3):
            near = by.get(f[t, k])
            if near is None:
                if corner[t, k] @ fn[t] < .35: corner[t, k] = fn[t]
                continue
            near = np.array(near); q = near @ fn[t]; b = q.argmax()
            corner[t, k] = near[b] if q[b] > .62 else unit(corner[t, k] + fn[t])
    return v, f, corner, fn


def glb(parts):
    made = [meshed(p) for p in parts]; pts = np.vstack([m[0][m[1]].reshape(-1, 3) for m in made]); mid = (pts.min(0) + pts.max(0)) / 2; size = np.abs(pts - mid).max()
    data = b''; views = []; acc = []; mats = []; prims = []; tris = 0
    def view(b):
        nonlocal data
        data += b'\0' * (-len(data) % 4); views.append(dict(buffer=0, byteOffset=len(data), byteLength=len(b))); data += b; return len(views) - 1
    def put(a, kind): acc.append(dict(bufferView=view(a.astype('<f4').tobytes()), componentType=5126, count=len(a), type=kind)); return len(acc) - 1
    for p, (v, f, n, fn) in zip(parts, made):
        q = np.round((v[f].reshape(-1, 3) - mid) / size * 2048) / 2048; m = np.round(n.reshape(-1, 3) * 64) / 64; k = np.repeat(np.abs(fn).argmax(1), 3); u = np.where(k == 0, q[:, 2], q[:, 0]); w = np.where(k == 1, q[:, 2], q[:, 1])
        side = np.repeat(np.sign(fn[np.arange(len(fn)), np.abs(fn).argmax(1)]), 3); uv = np.round(np.stack([u * np.where(k == 0, -side, np.where(k == 1, 1, side)) * .5 + .5, .5 - w * .5 * np.where(k == 1, -side, 1)], 1) * 512) / 512
        row, back = np.unique(np.hstack([q, m, uv]), axis=0, return_inverse=True); back = back.ravel(); first = {}; order = np.full(len(row), -1); seq = []
        for c in back:
            if order[c] < 0: order[c] = len(seq); seq.append(c)
        row = row[seq]; idx = order[back]; tris += len(f)
        nm = unit(row[:, 3:6]); c = [(int(p.color[i:i + 2], 16) / 255) for i in (0, 2, 4)]; c = [x / 12.92 if x <= .04045 else ((x + .055) / 1.055) ** 2.4 for x in c]
        mat = dict(name=p.name, pbrMetallicRoughness=dict(baseColorFactor=[round(x, 4) for x in c] + [p.a], metallicFactor=p.m, roughnessFactor=p.r))
        if p.a < 1: mat['alphaMode'] = 'BLEND'
        if p.g: mat['emissiveFactor'] = [round(x * p.g, 4) for x in c]
        prims.append(dict(attributes=dict(POSITION=put(row[:, :3], 'VEC3'), NORMAL=put(np.round(nm * 1024) / 1024, 'VEC3'), TEXCOORD_0=put(row[:, 6:8], 'VEC2')), indices=len(acc), material=len(mats)))
        acc.append(dict(bufferView=view(idx.astype('<u2' if len(row) < 65536 else '<u4').tobytes()), componentType=5123 if len(row) < 65536 else 5125, count=len(idx), type='SCALAR')); mats.append(mat)
    data += b'\0' * (-len(data) % 4)
    j = json.dumps(dict(asset=dict(version='2.0', generator='Abyssal Motion'), scene=0, scenes=[dict(nodes=[0])], nodes=[dict(mesh=0)], meshes=[dict(primitives=prims)], materials=mats, accessors=acc, bufferViews=views, buffers=[dict(byteLength=len(data))]), ensure_ascii=False, separators=(',', ':')).encode()
    j += b' ' * (-len(j) % 4)
    return struct.pack('<III', 0x46546C67, 2, 28 + len(j) + len(data)) + struct.pack('<II', len(j), 0x4E4F534A) + j + struct.pack('<II', len(data), 0x4E4942) + data, tris


MODELS = {}
def model(id, cat, pt, en, parts, rig=None, turn=-25, up=12, size=.3): MODELS[id] = dict(id=id, cat=cat, pt=pt, en=en, parts=parts, rig=rig, turn=turn, up=up, size=size)
P = Part
