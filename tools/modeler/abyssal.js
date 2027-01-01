// ======================================================================
// ABYSSAL — ligação entre o modelador e o editor de vídeo
// A cena vira camadas: um modelo por objeto, câmera, luzes, céu e animação.
// ======================================================================
const AB = { host: window.AbyssalHost || null, info: {}, busy: false, hidden: 0 };
try { if (AB.host) AB.info = JSON.parse(AB.host.info()) || {}; } catch (e) { console.warn('abyssal', e); }
const abNew = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 8);
const abInEditor = () => !!AB.info.project;
const abR = (x, n = 3) => { const k = 10 ** n, v = Math.round(x * k) / k; return Object.is(v, -0) || !isFinite(v) ? 0 : v; };

// ---------- arquivos que passam para o aplicativo ----------
function ab64(u8, a, b) { let s = ''; for (let i = a; i < b; i += 8190) s += String.fromCharCode.apply(null, u8.subarray(i, Math.min(b, i + 8190))); return btoa(s); }
async function abPut(name, data) {
  const u8 = data instanceof Uint8Array ? data : new Uint8Array(data instanceof Blob ? await data.arrayBuffer() : data), part = 786432;
  const id = AB.host.begin(name);
  for (let i = 0; i < u8.length; i += part) { if (!AB.host.chunk(id, ab64(u8, i, Math.min(u8.length, i + part)))) throw new Error('sem espaço para gravar'); if (i && i % (part * 6) === 0) await sleep(0); }
  if (!AB.host.done(id)) throw new Error('não consegui gravar ' + name);
  return id;
}
async function abDownload(blob, name) {
  const media = /\.(mp4|webm|png)$/i.test(name);
  let way = 'save';
  if (media && abInEditor()) way = await choiceDlg('Pronto!', [{ l: 'Colocar no projeto aberto', v: 'use', i: 'import', pri: true }, { l: 'Salvar no celular', v: 'save', i: 'export' }]);
  if (!way) return;
  try { toast('Salvando…', 1500); const id = await abPut(name, blob); if (way === 'use') { AB.host.use(id); toast('Já está no projeto: aparece quando você voltar', 3600); } else toast(AB.host.save(id) ? 'Salvo no celular: ' + name : 'Não consegui salvar', 3200); } catch (e) { console.warn(e); toast('Não consegui salvar: ' + e.message, 4000); }
}

// ---------- medidas: metros daqui → pontos do projeto ----------
function abSceneBox() {
  const box = new THREE.Box3();
  for (const o of S.objs) if (o.type === 'mesh' && isVisibleDeep(o) && o.o3 && o.mat.shade !== 'shadow') { o.o3.updateWorldMatrix(true, false); o.o3.geometry.computeBoundingBox(); box.union(o.o3.geometry.boundingBox.clone().applyMatrix4(o.o3.matrixWorld)); }
  if (box.isEmpty()) box.set(new THREE.Vector3(-1, 0, -1), new THREE.Vector3(1, 1, 1));
  return box;
}
function abLink(w, hh) {
  const old = S.link && S.link.mode !== 'model' ? S.link : null;
  if (old && old.k && old.c) return Object.assign(old, { w, h: hh });
  const mid = abSceneBox().getCenter(new THREE.Vector3()), cam = sceneCamera(), zoom = Math.max(w, hh) / Math.tan(30 * DEG) / 2;
  let far = CAM.dist, look = mid;
  if (cam) {
    cam.o3.updateWorldMatrix(true, false);
    const at = new THREE.Vector3().setFromMatrixPosition(cam.o3.matrixWorld), way = new THREE.Vector3(0, 0, -1).transformDirection(cam.o3.matrixWorld);
    far = Math.max(0.05, mid.clone().sub(at).dot(way)); look = at.addScaledVector(way, far);
  } else look = CAM.target.clone();
  const k = clamp(zoom / far, 0.5, 20000);
  S.link = { scene: (old && old.scene) || abNew(), k, c: [w / 2 - k * look.x, hh / 2 + k * look.y, k * look.z], w, h: hh };
  S.dirty = true;
  return S.link;
}
const abAt = (L, v) => [v.x * L.k + L.c[0], -v.y * L.k + L.c[1], -v.z * L.k + L.c[2]];
// giro do three (y para cima) → rotação e inclinação do editor (y para baixo)
function abTurn(q, prev) {
  const e = new THREE.Matrix4().makeRotationFromQuaternion(q).elements, s = [1, -1, -1], m = (r, c) => s[r] * s[c] * e[c * 4 + r];
  const sb = clamp(-m(2, 0), -1, 1), cb = Math.hypot(m(0, 0), m(1, 0));
  let a, b = Math.atan2(sb, cb), c;
  if (cb > 1e-5) { a = Math.atan2(m(1, 0), m(0, 0)); c = Math.atan2(m(2, 1), m(2, 2)); } else { c = 0; a = Math.atan2(-m(0, 1), m(1, 1)); }
  const near = (v) => { const o = [a / DEG, -c / DEG, -b / DEG]; const t = v ? [o[0] + 180, o[1] + 180, 180 - o[2] - 0] : o; if (v) t[2] = -(180 - b / DEG); return prev ? t.map((x, i) => x + 360 * Math.round((prev[i] - x) / 360)) : t; };
  const one = near(false); if (!prev) return one;
  const two = near(true), d = (t) => t.reduce((n, x, i) => n + Math.abs(x - prev[i]), 0);
  return d(two) < d(one) - 1e-3 ? two : one;
}
function abTurnBack(rot, tx, ty) {
  const z = new THREE.Matrix4().makeRotationZ(rot * DEG), y = new THREE.Matrix4().makeRotationY(-ty * DEG), x = new THREE.Matrix4().makeRotationX(-tx * DEG);
  return z.multiply(y).multiply(x);
}

// ---------- quadros-chave: só os que fazem falta ----------
function abTrack(list, tol, digits = 3) {
  const n = list.length, at = (i) => list[i].v;
  const off = (v, a, b, u) => { let m = 0; for (let c = 0; c < v.length; c++) m = Math.max(m, Math.abs(v[c] - (a[c] + (b[c] - a[c]) * u))); return m; };
  if (n < 2 || list.every((x) => off(x.v, at(0), at(0), 0) <= tol)) return { v: at(0).map((x) => abR(x, digits)) };
  const keep = new Uint8Array(n); keep[0] = keep[n - 1] = 1;
  const go = [[0, n - 1]];
  while (go.length) {
    const [a, b] = go.pop(); let w = tol, at2 = -1;
    for (let i = a + 1; i < b; i++) { const d = off(at(i), at(a), at(b), (list[i].t - list[a].t) / (list[b].t - list[a].t)); if (d > w) { w = d; at2 = i; } }
    if (at2 > 0) { keep[at2] = 1; go.push([a, at2], [at2, b]); }
  }
  return { k: list.filter((_, i) => keep[i]).map((x) => [Math.round(x.t), ...x.v.map((y) => abR(y, digits))]) };
}

// ---------- onde está cada coisa em cada quadro ----------
function abFrames() {
  const frames = [], world = new Map(), fov = new Map(), power = new Map(), keep = S.frame;
  const moves = S.objs.some((o) => hasAnyKeys(o) || o.track || o.bill || o._scr || hasDrivers(o) || (o.ik && o.ik.on) || (isVisibleDeep(o) && (o.ps || (o.cloth && o._clothC) || (o._gnTime && o.mods && o.mods.gnOn) || (o.mat && o.mat.uvSpd && (o.mat.uvSpd[0] || o.mat.uvSpd[1]))))) || _frameFns.size > 0;
  for (const o of S.objs) { world.set(o.id, []); if (o.type === 'light') power.set(o.id, []); if (o.type === 'camera') fov.set(o.id, []); }
  const look = (f) => {
    applyAnim(f); frames.push(f);
    for (const o of S.objs) {
      o.o3.updateWorldMatrix(true, false);
      let m = o.o3.matrixWorld.clone();
      if (o.bill) { const q = billQuatAt(o, f); if (q) { const par = o.parent && byId(o.parent), l = new THREE.Matrix4().compose(new THREE.Vector3(...o.p), q, new THREE.Vector3(...o.s)); m = par ? par.o3.matrixWorld.clone().multiply(l) : l; } }
      world.get(o.id).push(m);
      if (o.type === 'light') power.get(o.id).push(o._light && !o._flick ? o._light.intensity : o.light.power * (o.light.kind === 'sun' ? 1 : 10));
      if (o.type === 'camera') fov.get(o.id).push(o.cam.fov);
    }
  };
  if (moves) { AB.quick = true; try { for (let f = S.fStart; f <= S.fEnd; f++) look(f); } finally { AB.quick = false; } applyAnim(keep); } else look(S.frame);
  return { frames, world, fov, power, moves, time: (i) => ((frames[i] - frames[0]) / S.fps) * 1000, now: moves ? clamp(keep - S.fStart, 0, frames.length - 1) : 0 };
}
const abSame = (list) => list.every((m) => m.elements.every((x, i) => Math.abs(x - list[0].elements[i]) < 1e-6));

// ---------- uma parte: junta as malhas de um nó, já no tamanho certo ----------
function abBake(root, meshes, base) {
  const inv = base.clone().invert();
  const P = new THREE.Vector3(), Q = new THREE.Quaternion(), Z = new THREE.Vector3(); base.decompose(P, Q, Z);
  const rigid = new THREE.Matrix4().makeRotationFromQuaternion(Q), lin = base.clone().setPosition(0, 0, 0), B = rigid.clone().invert().multiply(lin);
  const out = new THREE.Scene(), box = new THREE.Box3(), list = [], v = new THREE.Vector3();
  for (const m of meshes) {
    const g = m.geometry.clone(), M = B.clone().multiply(inv.clone().multiply(m.matrixWorld)), flip = M.determinant() < 0;
    for (const k of Object.keys(g.attributes)) if (k.startsWith('skin')) g.deleteAttribute(k);
    g.morphAttributes = {}; g.applyMatrix4(M);
    if (flip) { if (!g.index) g.setIndex([...Array(g.attributes.position.count).keys()]); const ix = g.index.array; for (let i = 0; i < ix.length; i += 3) { const t = ix[i + 1]; ix[i + 1] = ix[i + 2]; ix[i + 2] = t; } }
    const pos = g.attributes.position, n = g.index ? g.index.count : pos.count;
    for (let i = 0; i < n; i++) box.expandByPoint(v.fromBufferAttribute(pos, g.index ? g.index.getX(i) : i));
    if (!n) continue;
    const mesh = new THREE.Mesh(g, m.material); mesh.name = m.name; out.add(mesh); list.push(mesh);
  }
  if (!list.length) return null;
  const mid = box.getCenter(new THREE.Vector3()); let r = 0, faces = 0;
  for (const m of list) { const pos = m.geometry.attributes.position, ix = m.geometry.index, n = ix ? ix.count : pos.count; faces += n / 3; for (let i = 0; i < n; i++) r = Math.max(r, v.fromBufferAttribute(pos, ix ? ix.getX(i) : i).distanceToSquared(mid)); }
  return { root: out, mid, r: Math.sqrt(r) || 1, B, faces };
}
// movimento de uma parte ao longo do tempo
function abMotion(L, F, list, bake) {
  const P = new THREE.Vector3(), Q = new THREE.Quaternion(), Z = new THREE.Vector3(), bInv = bake.B.clone().invert(), loc = [], turn = [], size = [];
  let prev = null, last = null;
  list.forEach((w, i) => {
    const t = F.time(i), lin = w.clone().setPosition(0, 0, 0), now = lin.multiply(bInv);
    now.decompose(P, Q, Z);
    if (Math.abs(w.determinant()) < 1e-12) { Z.set(0, 0, 0); if (last) Q.copy(last); } else last = Q.clone();
    const at = bake.mid.clone().applyMatrix4(now).add(new THREE.Vector3().setFromMatrixPosition(w));
    prev = abTurn(Q, prev);
    loc.push({ t, v: abAt(L, at) }); turn.push({ t, v: prev });
    size.push({ t, v: [Z.x, Z.y] });
  });
  return { loc: abTrack(loc, 0.35, 2), rot: abTrack(turn.map((x) => ({ t: x.t, v: [x.v[0]] })), 0.12), tilt: abTrack(turn.map((x) => ({ t: x.t, v: [x.v[1], x.v[2]] })), 0.12), scale: abTrack(size, 0.003, 4) };
}
const abMeshesOf = (n, own) => { const out = []; const go = (x) => { if (x !== n && own.has(x)) return; if (x.isMesh && x.visible) out.push(x); x.children.forEach(go); }; go(n); return out; };
async function abGlb(root) { return new Uint8Array(await new V.GLTFExporter().parseAsync(root, { binary: true, onlyVisible: false, includeCustomExtensions: false, maxTextureSize: 2048 })); }

// personagem com ossos: o modelo vai parado e os ossos viram controles no editor
async function abSkinned(L, F, o, build) {
  const ids = new Set(o.skin.bones), list = [o], ups = new Set([o.id]);
  for (const id of ids) { let b = byId(id); while (b && !ups.has(b.id)) { ups.add(b.id); list.push(b); b = b.parent ? byId(b.parent) : null; } }
  { let b = o.parent ? byId(o.parent) : null; while (b && !ups.has(b.id)) { ups.add(b.id); list.push(b); b = b.parent ? byId(b.parent) : null; } }
  const sub = build(S.objs.filter((x) => ups.has(x.id))), at = sub.nodes;
  for (const [id, { n }] of at) if (id !== o.id && (n.isMesh || n.isLight || n.isCamera)) { const e = new THREE.Object3D(); e.name = n.name; n.matrix.decompose(e.position, e.quaternion, e.scale); n.parent.add(e); for (const c of [...n.children]) if ([...at.values()].some((x) => x.n === c)) e.add(c); n.parent.remove(n); at.get(id).n = e; }
  sub.root.updateMatrixWorld(true);
  const me = at.get(o.id).n, box = new THREE.Box3(), v = new THREE.Vector3(), pos = me.geometry.attributes.position, ix = me.geometry.index, n = ix ? ix.count : pos.count, pts = [];
  me.skeleton.update();
  for (let i = 0; i < pos.count; i++) pts.push(me.getVertexPosition(i, new THREE.Vector3()).applyMatrix4(me.matrixWorld));
  for (let i = 0; i < n; i++) box.expandByPoint(pts[ix ? ix.getX(i) : i]);
  const mid = box.getCenter(new THREE.Vector3()); let r = 0; for (let i = 0; i < n; i++) r = Math.max(r, pts[ix ? ix.getX(i) : i].distanceToSquared(mid)); void v;
  const glb = await abGlb(sub.root), head = new DataView(glb.buffer, glb.byteOffset), json = JSON.parse(new TextDecoder().decode(glb.subarray(20, 20 + head.getUint32(12, true))));
  const index = new Map(json.nodes.map((x, i) => [x.name, i]));
  // osso de cima: o passeio dele leva o personagem inteiro
  const weight = new Map(), nb = o.skin.bones.length; for (let i = 0; i < o.skin.W.length; i++) weight.set(o.skin.bones[i % nb], (weight.get(o.skin.bones[i % nb]) || 0) + o.skin.W[i]);
  const topOf = (id) => { let b = byId(id), t = b; while (b) { if (ids.has(b.id)) t = b; b = b.parent ? byId(b.parent) : null; } return t.id; };
  const tops = new Map(); for (const id of ids) tops.set(topOf(id), (tops.get(topOf(id)) || 0) + (weight.get(id) || 0));
  const lead = [...tops].sort((a, b) => b[1] - a[1])[0][0], rest = new Map([...at].map(([id, x]) => [id, x.n.matrixWorld.clone()]));
  const P = new THREE.Vector3(), Q = new THREE.Quaternion(), Z = new THREE.Vector3(), E = new THREE.Euler(), loc = [], turn = [], size = [], bones = {};
  let prev = null, moved = 0; const order = [...ids].filter((id) => index.has(at.get(id).n.name)), was = new Map();
  F.frames.forEach((_, i) => {
    const t = F.time(i), M = F.world.get(lead)[i].clone().multiply(rest.get(lead).clone().invert()), back = M.clone().invert();
    M.decompose(P, Q, Z); prev = abTurn(Q, prev);
    loc.push({ t, v: abAt(L, mid.clone().applyMatrix4(M)) }); turn.push({ t, v: prev }); size.push({ t, v: [Z.x, Z.y] });
    for (const id of order) {
      if (id === lead) continue;
      let up = byId(id).parent; while (up && !ids.has(up)) up = byId(up).parent;
      const now = up ? F.world.get(up)[i].clone().invert().multiply(F.world.get(id)[i]) : back.clone().multiply(F.world.get(id)[i]);
      const calm = up ? rest.get(up).clone().invert().multiply(rest.get(id)) : rest.get(id);
      const d = calm.clone().invert().multiply(now); d.decompose(P, Q, Z); moved = Math.max(moved, P.length());
      E.setFromQuaternion(Q, 'ZYX'); const w = was.get(id), one = [E.x / DEG, E.y / DEG, E.z / DEG], fit = (t2) => (w ? t2.map((x, c) => x + 360 * Math.round((w[c] - x) / 360)) : t2), a = fit(one), b = fit([one[0] + 180, 180 - one[1], one[2] + 180]);
      const gap = (t2) => t2.reduce((s, x, c) => s + Math.abs(x - w[c]), 0), v3 = w && gap(b) < gap(a) - 1e-3 ? b : a; was.set(id, v3);
      (bones[index.get(at.get(id).n.name)] ||= []).push({ t, v: v3 });
    }
  });
  const pose = {}; for (const k in bones) ['x', 'y', 'z'].forEach((ax, c) => { const tr = abTrack(bones[k].map((x) => ({ t: x.t, v: [x.v[c]] })), 0.25, 2); if (tr.k || Math.abs(tr.v[0]) > 0.02) pose[k + '.' + ax] = tr; });
  return { glb, r: Math.sqrt(r) || 1, bones: pose, slid: moved > 0.02, faces: n / 3, motion: { loc: abTrack(loc, 0.35, 2), rot: abTrack(turn.map((x) => ({ t: x.t, v: [x.v[0]] })), 0.12), tilt: abTrack(turn.map((x) => ({ t: x.t, v: [x.v[1], x.v[2]] })), 0.12), scale: abTrack(size, 0.003, 4) } };
}

// ---------- luz do ambiente (reflexos e claridade) em foto 360 ----------
async function abAround() {
  const W = S.world, sky = W.sky.kind !== 'none', env = sky && W.sky.light && !(W.sky.kind === 'img' && !W.sky.T) ? skyEnvTex() : envFor(W.env);
  if (!env || !(W.envI > 0)) return null;
  const r = G.renderer, sc = new THREE.Scene(), rt = new THREE.WebGLCubeRenderTarget(256, { type: THREE.HalfFloatType }), cc = new THREE.CubeCamera(0.1, 100, rt), tm = r.toneMapping, prev = r.getRenderTarget();
  sc.background = env; sc.backgroundBlurriness = 0.04;
  r.toneMapping = THREE.NoToneMapping; cc.update(r, sc);
  const w = 512, hh = 256, out = new THREE.WebGLRenderTarget(w, hh, { type: THREE.HalfFloatType });
  const mat = new THREE.RawShaderMaterial({ uniforms: { cube: { value: rt.texture } },
    vertexShader: 'precision highp float; attribute vec3 position; attribute vec2 uv; varying vec2 vUv; void main(){ vUv = uv; gl_Position = vec4(position.xy, 0., 1.); }',
    fragmentShader: 'precision highp float; uniform samplerCube cube; varying vec2 vUv; void main(){ float ph = (vUv.x - .5) * 6.2831853, th = vUv.y * 3.14159265; gl_FragColor = vec4(textureCube(cube, vec3(sin(th) * sin(ph), cos(th), -sin(th) * cos(ph))).rgb, 1.); }' });
  const q = new THREE.Mesh(new THREE.PlaneGeometry(2, 2), mat), qs = new THREE.Scene(); qs.add(q);
  r.setRenderTarget(out); r.render(qs, new THREE.OrthographicCamera(-1, 1, 1, -1, 0, 1)); 
  const px = new Uint16Array(w * hh * 4); r.readRenderTargetPixels(out, 0, 0, w, hh, px); r.setRenderTarget(prev); r.toneMapping = tm;
  const cv = document.createElement('canvas'); cv.width = w; cv.height = hh; const x = cv.getContext('2d'), id = x.createImageData(w, hh), gain = 2, k = (W.envI * W.exposure * AB_ROOM) / gain;
  // o motor do editor acende o que passa de 0,7: aqui vai a conta ao contrário
  const lift = (c) => { const t = clamp((c - 0.7) / 0.3, 0, 1), b = t * t * (3 - 2 * t); return c * (1 + 5 * b * b); }, table = []; for (let i = 0; i <= 600; i++) { const y = i / 100; let lo = 0, hi = 1; for (let n = 0; n < 18; n++) { const m = (lo + hi) / 2; if (lift(m) < y) lo = m; else hi = m; } table.push(hi); }
  for (let i = 0; i < px.length; i += 4) {
    const v = [0, 1, 2].map((c) => Math.max(0, THREE.DataUtils.fromHalfFloat(px[i + c]) * k)), top = Math.max(v[0], v[1], v[2], 1e-9), part = top > 0.7 ? table[Math.min(600, Math.round(top * 100))] / top : 1;
    for (let c = 0; c < 3; c++) id.data[i + c] = Math.round(255 * clamp(v[c] * part, 0, 1) ** (1 / 2.2)); id.data[i + 3] = 255;
  }
  x.putImageData(id, 0, 0); rt.dispose(); out.dispose(); q.geometry.dispose(); mat.dispose();
  const turn = sky ? W.sky.rot || 0 : 0;
  return { png: await canvasPNG(cv), gain, turn };
}
const AB_ROOM = 1, AB_LAMP = 1;

// malha de um objeto do jeito que aparece agora (modificadores, tecido, formas)
function abShape(o, entry, own, notes, catcher) {
  const M = o._evalM && !catcher ? o._evalM : exportMeshOf(o);
  if (catcher) {
    const g = buildGeo(M, true, 0).geo; g.deleteAttribute('snor'); g.deleteAttribute('color');
    const m = new THREE.Mesh(g, new THREE.MeshStandardMaterial({ color: '#000000', side: THREE.DoubleSide })); m.matrixWorld.copy(entry.n.matrixWorld); return [m];
  }
  if (AB.still && (o.cloth && o._clothC || o._gnTime)) notes.add('tecido');
  if (AB.still && o.keys.m && o.keys.m.length) notes.add('formas');
  if (M !== o.mesh || o.shapes || o.cloth) {
    const g = buildGeo(M, o.mat.flat, o.mat.autoSmooth || 0).geo.clone(), now = o.o3.geometry;
    if (M === o._evalM && now && now.attributes.position && now.attributes.position.count === g.attributes.position.count) { g.attributes.position = now.attributes.position.clone(); g.attributes.normal = now.attributes.normal.clone(); }
    g.deleteAttribute('snor'); if (!M.col) g.deleteAttribute('color');
    entry.n.geometry = g; entry.n.material = matForExport(o, { col: g.attributes.color ? 1 : null });
  }
  entry.n.morphTargetInfluences = undefined;
  return abMeshesOf(entry.n, own).filter((m) => m === entry.n);
}
async function abBakeNodes() {
  _expBake = new Map();
  for (const o of S.objs) if (o.type === 'mesh' && o.mat.useNodes && o.mat.nodes && isVisibleDeep(o)) { try { if (!o._nd) syncMat(o); const b = await nodeMatExportTextures(o); if (b) _expBake.set(o.id, b); } catch (e) { console.warn('bake', e); } }
}
// tudo o que aparece, num modelo só (para editar uma camada que já existe)
function abWhole(notes = new Set()) {
  const { nodes } = buildExportScene(S.objs.filter((o) => o.type !== 'light' && o.type !== 'camera' || S.objs.some((x) => x.parent === o.id)), S.frame, false), own = new Set([...nodes.values()].map((x) => x.n)), all = [];
  for (const o of S.objs) {
    if (!isVisibleDeep(o) || (o.type !== 'mesh' && o.type !== 'draw') || (o.mat && o.mat.shade === 'shadow')) continue;
    const entry = nodes.get(o.id);
    if (o.type === 'draw') { const fr = entry.n.userData.gpFrames || []; let a = 0; fr.forEach((x, i) => { if (x.f <= S.frame) a = i; }); if (fr[a]) all.push(...abMeshesOf(fr[a].node, own)); continue; }
    const list = abShape(o, entry, own, notes, false);
    for (const m of list) if (m.isSkinnedMesh) {
      notes.add('esqueleto'); m.skeleton.update(); const g = m.geometry.clone(), p = g.attributes.position, v = new THREE.Vector3(); for (let i = 0; i < p.count; i++) { m.getVertexPosition(i, v); p.setXYZ(i, v.x, v.y, v.z); } g.computeVertexNormals();
      const c = new THREE.Mesh(g, m.material); c.name = m.name; c.matrixWorld.copy(m.matrixWorld); all.push(c);
    } else all.push(m);
  }
  return all.length ? abBake(null, all, new THREE.Matrix4()) : null;
}
async function abPackModel() {
  const notes = new Set(), L = S.link; await abBakeNodes();
  AB.still = true; let b; try { b = abWhole(notes); } finally { AB.still = false; } _expBake = new Map();
  if (!b) throw new Error('não tem nenhum objeto aparecendo');
  const data = await abGlb(b.root), was = new THREE.Vector3(...L.mid0), d = b.mid.clone().sub(was).divideScalar(L.r0);
  const manifest = { v: 1, app: 'abyssal-3d', mode: 'model', scene: L.scene, name: S.projName || 'Modelo', layer: AB.info.layer, file: 0, ratio: b.r / L.r0, shift: [abR(d.x, 5), abR(-d.y, 5), abR(-d.z, 5)], parts: [] };
  L.r0 = b.r; L.mid0 = b.mid.toArray();
  return { files: [{ name: S.projName || 'Modelo', data }], heavy: b.faces, notes: [...notes], manifest };
}

// ---------- malha filmada: cada ponto, quadro a quadro ----------
// tecido, ondas, formas, ossos que esticam e partículas viajam assim dentro do arquivo do modelo
const AB_FILM = 13 * 1048576;
function abFilmBytes({ frames, points, fps, smooth, facing, place, normal, color, off }) {
  const low = [Infinity, Infinity, Infinity], high = [-Infinity, -Infinity, -Infinity];
  for (const a of place) for (let i = 0; i < a.length; i++) { const c = i % 3; if (a[i] < low[c]) low[c] = a[i]; if (a[i] > high[c]) high[c] = a[i]; }
  const span = low.map((v, c) => Math.max(high[c] - v, 1e-6)), pad = (n) => Math.ceil(n / 4) * 4, all = frames * points;
  const total = 48 + pad(all * 6) + (normal ? pad(all * 3) : 0) + (color ? all * 4 : 0) + (off ? all * 8 : 0), buf = new ArrayBuffer(total), d = new DataView(buf);
  d.setUint32(0, 0x4d464241, true); d.setUint32(4, frames, true); d.setUint32(8, points, true); d.setFloat32(12, fps, true);
  d.setUint32(16, (smooth ? 1 : 0) | (normal ? 2 : 0) | (color ? 4 : 0) | (off ? 8 : 0) | (facing ? 16 : 0), true);
  for (let c = 0; c < 3; c++) { d.setFloat32(20 + c * 4, low[c], true); d.setFloat32(32 + c * 4, span[c], true); }
  let at = 48; const P = new Uint16Array(buf, at, all * 3); at += pad(all * 6);
  place.forEach((a, f) => { const o = f * points * 3; for (let i = 0; i < a.length; i++) P[o + i] = Math.round(((a[i] - low[i % 3]) / span[i % 3]) * 65535); });
  if (normal) { const N = new Int8Array(buf, at, all * 3); at += pad(all * 3); normal.forEach((a, f) => N.set(a, f * points * 3)); }
  if (color) { const C = new Uint32Array(buf, at, all); at += all * 4; color.forEach((a, f) => C.set(a, f * points)); }
  if (off) { const U = new Float32Array(buf, at, all * 2); off.forEach((a, f) => U.set(a, f * points * 2)); }
  return new Uint8Array(buf);
}
function abWithFilm(glb, film) {
  const out = new Uint8Array(glb.length + 8 + film.length), d = new DataView(out.buffer);
  out.set(glb); d.setUint32(glb.length, film.length, true); d.setUint32(glb.length + 4, 0x4d464241, true); out.set(film, glb.length + 8); d.setUint32(8, out.length, true); return out;
}
const abFilmSteps = (F, step) => { const out = []; for (let i = 0; i < F.frames.length; i += step) out.push(i); return out; };
// fotografa a malha de alguns objetos em todos os quadros, do jeito que aparece na tela
function abWatch(F, list, say) {
  const keep = S.frame, shots = new Map(list.map((o) => [o.id, []])), byte = (v) => Math.round(clamp(v, -1, 1) * 127);
  const weight = list.reduce((n, o) => Math.max(n, (o.o3.geometry.attributes.position ? o.o3.geometry.attributes.position.count : 0) * 9), 0), step = Math.max(1, Math.ceil((weight * F.frames.length) / AB_FILM));
  const steps = abFilmSteps(F, step);
  try {
    steps.forEach((i, n) => {
      S.frame = F.frames[i]; applyAnim(S.frame); G.scene.updateMatrixWorld(true); updateSkins(true); if (n % 20 === 0) say(n, steps.length);
      for (const o of list) {
        const g = o.o3.geometry, N = new Int8Array(g.attributes.position.count * 3), src = g.attributes.normal.array; for (let k = 0; k < N.length; k++) N[k] = byte(src[k]);
        const was = shots.get(o.id), last = was[was.length - 1], ix = g.index ? g.index.array : null;
        const same = last && last.pos.length === g.attributes.position.array.length && last.n === (ix ? ix.length : 0) && (last.src === ix || !ix || last.index.every((v, k) => v === ix[k]));
        was.push({ i, pos: g.attributes.position.array.slice(0), nor: N, n: ix ? ix.length : 0, src: ix, index: same ? last.index : ix ? ix.slice(0) : null, uv: same ? last.uv : g.attributes.uv ? g.attributes.uv.array.slice(0) : null, groups: same ? last.groups : g.groups.map((x) => ({ ...x })), same: !!same || !last });
      }
    });
  } finally { S.frame = keep; applyAnim(keep); G.scene.updateMatrixWorld(true); updateSkins(true); }
  return { shots, step, steps };
}
// malha filmada → modelo + filme. Quando a malha muda de forma de verdade, cada triângulo vira uma vaga
function abFilmed(F, W, o, shots, base, material, baseAt) {
  const steady = shots.every((x) => x.same), now = shots.reduce((a, x) => (Math.abs(x.i - baseAt) < Math.abs(a.i - baseAt) ? x : a)), g = new THREE.BufferGeometry();
  if (steady) {
    const calm = shots.every((x) => { for (let k = 0; k < x.pos.length; k++) if (Math.abs(x.pos[k] - shots[0].pos[k]) > 1e-5) return false; return true; });
    g.setAttribute('position', new THREE.BufferAttribute(now.pos.slice(0), 3)); g.setAttribute('normal', new THREE.BufferAttribute(new Float32Array(now.nor).map((v) => v / 127), 3));
    if (now.uv) g.setAttribute('uv', new THREE.BufferAttribute(now.uv, 2));
    const col = o.o3.geometry.attributes.color; if (col && (o._evalM || o.mesh).col && col.count * 3 === now.pos.length) g.setAttribute('color', col.clone());
    if (now.index) g.setIndex(new THREE.BufferAttribute(now.index.slice(0), 1)); now.groups.forEach((x) => g.addGroup(x.start, x.count, x.materialIndex));
    const m = new THREE.Mesh(g, material); m.name = o.name; m.matrixWorld.copy(base);
    const b = abBake(null, [m], base); if (!b || calm) return b && { b, still: true };
    return { b, film: abFilmTurn(b, { frames: shots.length, points: now.pos.length / 3, smooth: true, place: shots.map((x) => x.pos), normal: shots.map((x) => x.nor) }, F, W) };
  }
  const parts = new Map(), tris = (x) => { const out = new Map(), n = x.index ? x.index.length : x.pos.length / 3; for (const q of x.groups.length ? x.groups : [{ start: 0, count: n, materialIndex: 0 }]) { const l = out.get(q.materialIndex || 0) || []; const to = Math.min(n, q.start + q.count); for (let k = q.start; k + 2 < to; k += 3) l.push(k); out.set(q.materialIndex || 0, l); } return out; };
  const cut = shots.map(tris); for (const c of cut) for (const [k, l] of c) parts.set(k, Math.max(parts.get(k) || 0, l.length));
  const points = [...parts.values()].reduce((a, n) => a + n, 0) * 3, place = [], normal = [], off = [], every = Math.max(1, Math.ceil((points * 17 * shots.length) / AB_FILM)), list = shots.filter((_, i) => i % every === 0);
  for (const x of list) {
    const P = new Float32Array(points * 3), N = new Int8Array(points * 3), U = new Float32Array(points * 2), c = cut[shots.indexOf(x)]; let v = 0;
    for (const [k, most] of parts) { const l = c.get(k) || []; for (let t = 0; t < most; t++) for (let e = 0; e < 3; e++, v++) { const a = t < l.length ? (x.index ? x.index[l[t] + e] : l[t] + e) : 0; for (let q = 0; q < 3; q++) { P[v * 3 + q] = x.pos[a * 3 + q] || 0; if (t < l.length) N[v * 3 + q] = x.nor[a * 3 + q]; } if (x.uv) { U[v * 2] = x.uv[a * 2] || 0; U[v * 2 + 1] = x.uv[a * 2 + 1] || 0; } } }
    place.push(P); normal.push(N); off.push(U);
  }
  const at = Math.max(0, list.reduce((a, x, i) => (Math.abs(x.i - baseAt) < Math.abs(list[a].i - baseAt) ? i : a), 0));
  g.setAttribute('position', new THREE.BufferAttribute(place[at].slice(0), 3)); g.setAttribute('normal', new THREE.BufferAttribute(new Float32Array(normal[at]).map((v) => v / 127), 3)); g.setAttribute('uv', new THREE.BufferAttribute(off[at].slice(0), 2));
  let start = 0; if (Array.isArray(material)) for (const [k, most] of parts) { g.addGroup(start, most * 3, k); start += most * 3; }
  const m = new THREE.Mesh(g, material); m.name = o.name; m.matrixWorld.copy(base); const b = abBake(null, [m], base); if (!b) return null;
  return { b, film: abFilmTurn(b, { frames: list.length, points, smooth: false, place, normal, off: abUvPut(off, Array.isArray(material) ? material[0] : material) }, F, { step: W.step * every }) };
}
// a repetição da textura já vai na conta (no filme não passa mais pela ficha do material)
function abUvPut(list, mat) {
  const t = mat && (mat.map || mat.normalMap || mat.roughnessMap); if (!t) return list; t.updateMatrix(); const e = t.matrix.elements;
  for (const U of list) for (let i = 0; i < U.length; i += 2) { const x = U[i], y = U[i + 1]; U[i] = e[0] * x + e[3] * y + e[6]; U[i + 1] = e[1] * x + e[4] * y + e[7]; }
  return list;
}
// pontos do objeto → pontos do arquivo
function abFilmTurn(b, film, F, W) {
  const B = b.B.elements, N = new THREE.Matrix3().getNormalMatrix(b.B).elements;
  for (const a of film.place) for (let i = 0; i < a.length; i += 3) { const x = a[i], y = a[i + 1], z = a[i + 2]; a[i] = B[0] * x + B[4] * y + B[8] * z; a[i + 1] = B[1] * x + B[5] * y + B[9] * z; a[i + 2] = B[2] * x + B[6] * y + B[10] * z; }
  for (const a of film.normal || []) for (let i = 0; i < a.length; i += 3) { const x = a[i], y = a[i + 1], z = a[i + 2], p = N[0] * x + N[3] * y + N[6] * z, q = N[1] * x + N[4] * y + N[7] * z, r = N[2] * x + N[5] * y + N[8] * z, l = Math.hypot(p, q, r) || 1; a[i] = Math.round((p / l) * 127); a[i + 1] = Math.round((q / l) * 127); a[i + 2] = Math.round((r / l) * 127); }
  const fps = S.fps / W.step; return { data: abFilmBytes({ ...film, fps }), ms: Math.round(((film.frames - 1) / fps) * 1000) };
}
// partículas: cada uma ocupa uma vaga enquanto vive; a imagem vira sozinha para a câmera do editor
function abParticles(F, o) {
  const P = o.ps, src = P.render === 'obj' ? byId(P.obj) : null, solid = !!(src && src.type === 'mesh'); let shape = null, mat;
  if (solid) { const gi = buildGeo(exportMeshOf(src), src.mat.flat); gi.geo.deleteAttribute('snor'); gi.geo.deleteAttribute('color'); shape = gi.geo; mat = matForExport(src); }
  else { const t = new THREE.CanvasTexture(psSprite(P.sprite).image); t.flipY = false; t.colorSpace = THREE.SRGBColorSpace; t.name = 'particula'; mat = new THREE.MeshBasicMaterial({ map: t, vertexColors: true, transparent: true, depthWrite: false, side: THREE.DoubleSide, alphaTest: 0.004 }); }
  const per = solid ? shape.attributes.position.count : 4, each = per * (solid ? 9 : 18), lives = new Map(), seen = [], was = o._psS;
  o._psS = null; let most = 0; for (const f of F.frames) { const st = psSim(o, f), one = { n: st.n, pos: st.pos.slice(0, st.n * 3), vel: st.vel.slice(0, st.n * 3), age: st.age.slice(0, st.n), life: st.life.slice(0, st.n), rnd: st.rnd.slice(0, st.n) }; most = Math.max(most, st.n); seen.push(one); }
  o._psS = was ? null : null; if (!most) return null;
  const step = clamp(Math.ceil((most * each * F.frames.length) / AB_FILM), 1, 3), share = Math.min(1, (AB_FILM * step) / (most * each * F.frames.length)), steps = abFilmSteps(F, step);
  steps.forEach((i, n) => { const q = seen[i]; for (let k = 0; k < q.n; k++) { if (share < 1 && (q.rnd[k] * 7919) % 1 > share) continue; const id = q.rnd[k] * 4096 + q.life[k] * 1e-3 + '', L = lives.get(id); if (L) { L.b = n; L.at.push(k); } else lives.set(id, { a: n, b: n, at: [k] }); } });
  const all = [...lives.values()].sort((x, y) => x.a - y.a), slots = [];
  for (const L of all) { let s = -1; for (let k = 0; k < slots.length; k++) if (slots[k].free <= L.a) { s = k; break; } if (s < 0) { s = slots.length; slots.push({ free: 0, list: [] }); } slots[s].list.push(L); slots[s].free = L.b + 3; }
  const n = slots.length, points = n * per, N = steps.length, place = [], normal = solid ? [] : null, color = solid ? null : [], off = solid ? null : [];
  for (let f = 0; f < N; f++) { place.push(new Float32Array(points * 3)); if (solid) normal.push(new Int8Array(points * 3)); else { color.push(new Uint32Array(points)); off.push(new Float32Array(points * 2)); } }
  const c0 = new THREE.Color(P.c0), c1 = new THREE.Color(P.c1), c = new THREE.Color(), M4 = new THREE.Matrix4(), N3 = new THREE.Matrix3(), q = new THREE.Quaternion(), e = new THREE.Euler(), v = new THREE.Vector3(), R = new THREE.Vector3(), Up = new THREE.Vector3();
  const corner = [[-0.5, -0.5, 0, 1], [0.5, -0.5, 1, 1], [0.5, 0.5, 1, 0], [-0.5, 0.5, 0, 0]], co = sceneCamera(), cams = steps.map((i) => (co ? camWorldAt(co, F.frames[i]) : G.camP.matrixWorld));
  const put = (s, n2, L, size) => { // vaga s no quadro n2
    const i = steps[clamp(n2, L.a, L.b)], k = L.at[clamp(n2, L.a, L.b) - L.a], st = seen[i], t = clamp(st.age[k] / st.life[k], 0, 1), px = st.pos[k * 3], py = st.pos[k * 3 + 1], pz = st.pos[k * 3 + 2], out = place[n2], o3 = s * per;
    if (solid) {
      const sz = lerp(P.s0, P.s1, t) * 4 * size, a = st.rnd[k] * 6.28 + st.age[k] * (P.spin || 90) * DEG; e.set(a, a * 1.3, a * 0.7); q.setFromEuler(e); M4.compose(v.set(px, py, pz), q, new THREE.Vector3(sz, sz, sz)); N3.setFromMatrix4(new THREE.Matrix4().makeRotationFromQuaternion(q));
      const sp = shape.attributes.position.array, sn = shape.attributes.normal.array; for (let j = 0; j < per; j++) { v.fromArray(sp, j * 3).applyMatrix4(M4).toArray(out, (o3 + j) * 3); v.fromArray(sn, j * 3).applyMatrix3(N3); normal[n2][(o3 + j) * 3] = Math.round(v.x * 127); normal[n2][(o3 + j) * 3 + 1] = Math.round(v.y * 127); normal[n2][(o3 + j) * 3 + 2] = Math.round(v.z * 127); }
      return;
    }
    if (P.rainbow) c.setHSL(st.rnd[k], 0.85, 0.6); else c.copy(c0).lerp(c1, t);
    const a = size ? clamp((P.a0 ?? 1) * Math.min(1, t * 10) * (1 - Math.max(0, (t - 0.6) / 0.4)) * (P.add ? 0.72 : 1), 0, 1) : 0, sz = Math.max(0, lerp(P.s0, P.s1, t)) * size, rot = st.rnd[k] * 6.28 + st.age[k] * (P.spin || 0) * DEG, cs = Math.cos(rot), sn = Math.sin(rot), argb = ((Math.round(a * 255) << 24) | c.getHex(THREE.SRGBColorSpace)) >>> 0;
    let dx = 0, dy = 0, l = 0; if (P.stretch > 0) { R.setFromMatrixColumn(cams[n2], 0).normalize(); Up.setFromMatrixColumn(cams[n2], 1).normalize(); v.set(st.vel[k * 3], st.vel[k * 3 + 1], st.vel[k * 3 + 2]); dx = v.dot(R); dy = v.dot(Up); l = Math.hypot(dx, dy); if (l > 1e-4) { dx /= l; dy /= l; } }
    for (let j = 0; j < 4; j++) {
      const [x0, y0] = corner[j], w = o3 + j; let qx, qy;
      if (P.stretch > 0 && l > 1e-4) { const a1 = y0 * sz * (1 + l * P.stretch * 0.12), b1 = x0 * sz * 0.5; qx = dx * a1 - dy * b1; qy = dy * a1 + dx * b1; } else { qx = cs * x0 * sz - sn * y0 * sz; qy = sn * x0 * sz + cs * y0 * sz; }
      out[w * 3] = px; out[w * 3 + 1] = py; out[w * 3 + 2] = pz; off[n2][w * 2] = qx; off[n2][w * 2 + 1] = qy; color[n2][w] = argb;
    }
  };
  slots.forEach((slot, s) => { let f = 0; slot.list.forEach((L, i) => { const next = slot.list[i + 1], end = next ? next.a - 2 : N - 1; for (; f < L.a; f++) put(s, f, L, 0); for (; f <= L.b; f++) put(s, f, L, 1); for (; f <= end; f++) put(s, f, L, 0); }); });
  // a malha parada mostra cada vaga no meio da vida: serve para medir o tamanho do conjunto
  const pos = new Float32Array(points * 3), nor = new Float32Array(points * 3), uv = new Float32Array(points * 2), idx = new Uint32Array(n * (solid ? shape.index.count : 6)), ni = solid ? shape.index.array : [0, 1, 2, 0, 2, 3];
  slots.forEach((slot, s) => { const L = slot.list[s % slot.list.length], f = Math.round(L.a + (L.b - L.a) * ((s % 7) / 7)); for (let j = 0; j < per; j++) { const w = s * per + j; for (let a = 0; a < 3; a++) pos[w * 3 + a] = place[f][w * 3 + a]; if (solid) { for (let a = 0; a < 3; a++) nor[w * 3 + a] = normal[f][w * 3 + a] / 127; uv[w * 2] = shape.attributes.uv.array[j * 2]; uv[w * 2 + 1] = shape.attributes.uv.array[j * 2 + 1]; } else { pos[w * 3] += off[f][w * 2]; pos[w * 3 + 1] += off[f][w * 2 + 1]; nor[w * 3 + 2] = 1; uv[w * 2] = corner[j][2]; uv[w * 2 + 1] = corner[j][3]; } } for (let j = 0; j < ni.length; j++) idx[s * ni.length + j] = ni[j] + s * per; });
  const g = new THREE.BufferGeometry(); g.setAttribute('position', new THREE.BufferAttribute(pos, 3)); g.setAttribute('normal', new THREE.BufferAttribute(nor, 3)); g.setAttribute('uv', new THREE.BufferAttribute(uv, 2)); g.setIndex(new THREE.BufferAttribute(idx, 1));
  if (!solid) g.setAttribute('color', new THREE.BufferAttribute(new Float32Array(points * 4).fill(1), 4));
  const m = new THREE.Mesh(g, mat); m.name = o.name; m.updateMatrixWorld(true); const b = abBake(null, [m], new THREE.Matrix4()); if (!b) return null;
  return { b, film: abFilmTurn(b, { frames: N, points, smooth: true, facing: !solid, place, normal, color, off }, F, { step }), sprites: solid ? null : P.add ? 'add' : 'mix', thin: share < 1 };
}
// textura que anda sozinha vira quadros-chave do material
function abSlide(F, o, mesh) {
  const sp = o.mat && o.mat.uvSpd; if (!sp || (!sp[0] && !sp[1]) || !F.moves) return null;
  const g = mesh.geometry, order = []; for (const q of Array.isArray(mesh.material) && g.groups.length ? g.groups : [{ materialIndex: 0 }]) if (!order.includes(q.materialIndex || 0)) order.push(q.materialIndex || 0);
  const at = order.indexOf(0), end = F.frames.length - 1, out = {}; if (at < 0) return null;
  ['moveX', 'moveY'].forEach((name, c) => { if (sp[c]) out[at + '.' + name] = { k: [0, end].map((i) => [Math.round(F.time(i)), abR((-sp[c] * F.frames[i]) / S.fps, 5)]) }; });
  return out;
}
// brilho, vinheta, grão e companhia: viram efeitos numa camada por cima da cena
function abLook(hh) {
  const f = S.fx, list = []; const add = (id, values) => list.push({ id: 'absent.' + id, values });
  if (f.bloom) add('deepglow', { style: 1, blur: abR(((100 + 340 * f.bloomRad) * hh) / 1080, 1), exposure: abR(clamp(3.2 + Math.log2(Math.max(f.bloomStr, 0.02) / 0.45), -4, 5), 2), intensity: 1, falloff: 0.9, threshold: abR(clamp(0.35 + f.bloomThr * 0.33, 0.2, 0.95), 3), knee: 0.1, opacity: 1, original: 1, outside: 1, saturation: 0.6 });
  if (f.chroma) add('rgbsplit', { style: 1, center: 1, strength: abR(f.chromaAmt * 0.06, 3) });
  if (f.pixel && f.pal === 'none') add('pixelate', { blockSize: abR(hh / Math.max(20, f.pixRows), 2) });
  if (f.pal === 'post') add('posterize', { levels: f.palLevels });
  else if (f.pal !== 'none') { const cols = f.pal === 'custom' ? f.palCustom : PALETTES[f.pal] && PALETTES[f.pal].c; if (cols) add('retrodither', { palette: cols.slice(0, 32).map((x) => x.replace('#', '')).join(' '), pattern: 5, alpha: 1, dither: abR(f.dither, 2), pixel: abR(Math.min(64, f.pixel ? hh / Math.max(20, f.pixRows) : Math.max(1, Math.round(hh / 360))), 2) }); }
  if (f.grain) add('filmgrain', { amount: abR(clamp(f.grainAmt * 0.35, 0, 1), 3), grainSize: 1.5, speed: 1 });
  if (f.vig) add('vignette', { style: 0, extent: 0.592, rounding: 2, feather: 0.624, strength: abR(f.vigAmt, 3), tint: 1 });
  if (f.crt) add('crtscreen', { curve: abR(0.3 * f.crtAmt, 3), dots: abR(0.7 * f.crtAmt, 3), dotSize: 3, bleed: 0.4, roll: 0.15, shine: 0.3, lines: abR(0.7 * f.crtAmt, 3), corners: abR(0.5 * f.crtAmt, 3) });
  return list;
}

// ---------- a cena inteira ----------
async function abPack(w, hh, say) {
  const L = abLink(w, hh), F = abFrames(), notes = new Set(), parts = [], files = [];
  const sky = [];
  const nodeFrame = S.frame;
  await abBakeNodes();
  const build = (list) => buildExportScene(list, nodeFrame, false);
  const { root, nodes } = build(S.objs.filter((o) => o.type !== 'light' && o.type !== 'camera' || S.objs.some((x) => x.parent === o.id)));
  const own = new Set([...nodes.values()].map((x) => x.n)); void root;
  const shown = S.objs.filter((o) => isVisibleDeep(o)), drawn = shown.filter((o) => o.type === 'mesh' || o.type === 'draw');
  const end = F.moves ? F.time(F.frames.length - 1) + 1000 / S.fps : 0;
  let count = 0; const films = [];
  const bends = (o) => F.moves && ((o.cloth && o._clothC) || (o._gnTime && o.mods && o.mods.gnOn) || (o.keys.m && o.keys.m.length) || (o.shapes && o.shapes.list.length && hasDrivers(o)));
  for (const o of drawn) {
    AB.step = o.name; say(`Preparando ${++count} de ${drawn.length}: ${o.name}`); await sleep(0);
    const entry = nodes.get(o.id); if (!entry) continue;
    const mats = F.world.get(o.id), flat = { id: o.id, name: o.name, kind: 'model', cast: o.cast !== false };
    if (o.type === 'mesh' && o.mat.shade === 'shadow') flat.catcher = true;
    if (o.type === 'mesh' && !flat.catcher && bends(o)) { films.push({ o, at: parts.push(null) - 1, flat, entry, mats }); continue; }
    if (o.type === 'mesh' && o.skin && o.skin.bones.length && o.skin.bones.every((b) => byId(b)) && !flat.catcher) {
      try {
        const s = await abSkinned(L, F, o, build);
        if (s.slid && F.moves) { films.push({ o, at: parts.push(null) - 1, flat, entry, mats }); continue; }
        parts.push({ ...flat, file: files.push({ name: o.name, data: s.glb }) - 1, size: abR(L.k * s.r, 2), ...s.motion, bones: s.bones, faces: s.faces, looks: abSlide(F, o, entry.n) }); continue;
      } catch (e) { console.warn('esqueleto', o.name, e); if (F.moves) { films.push({ o, at: parts.push(null) - 1, flat, entry, mats }); continue; } notes.add('ossos'); }
    }
    let meshes, slices = null;
    if (o.type === 'draw') {
      const fr = entry.n.userData.gpFrames || [], many = fr.length > 1 && fr.length <= 60 && F.moves;
      if (many) slices = fr.map((x, i) => ({ node: x.node, from: i ? Math.max(0, x.f - S.fStart) : 0, to: i + 1 < fr.length ? fr[i + 1].f - S.fStart : null }));
      else { let a = 0; fr.forEach((x, i) => { if (x.f <= S.frame) a = i; }); if (fr[a]) slices = [{ node: fr[a].node, from: 0, to: null }]; }
      if (!slices) continue;
    } else {
      meshes = abShape(o, entry, own, notes, flat.catcher);
    }
    if (!mats.some((m) => Math.abs(m.determinant()) > 1e-12)) continue;
    let bi = F.now; if (F.moves && !abSame(mats)) mats.forEach((m, i) => { if (Math.abs(m.determinant()) > Math.abs(mats[bi].determinant()) * 1.001) bi = i; });
    const base = mats[bi], still = entry.n.matrixWorld.clone(), fix = base.clone().multiply(still.clone().invert());
    for (const [i, sl] of (slices || [null]).entries()) {
      const list = sl ? abMeshesOf(sl.node, own) : meshes; if (!list.length) continue;
      const moved = list.map((m) => { const c = new THREE.Mesh(m.geometry, m.material); c.name = m.name; c.matrixWorld.copy(fix.clone().multiply(m.matrixWorld)); return c; });
      const b = abBake(entry.n, moved, base); if (!b) continue;
      const p = { ...flat, file: files.push({ name: o.name, data: await abGlb(b.root) }) - 1, size: abR(L.k * b.r, 2), faces: b.faces, ...abMotion(L, F, abSame(mats) ? [mats[0]] : mats, b) };
      b.root.traverse((x) => x.geometry && x.geometry.dispose());
      if (!sl && !flat.catcher) p.looks = abSlide(F, o, list[0]);
      if (sl && slices.length > 1) { p.id = o.id + '#' + i; p.name = o.name + ' ' + (i + 1); p.from = Math.round((sl.from / S.fps) * 1000); if (sl.to != null) p.to = Math.round((sl.to / S.fps) * 1000); }
      parts.push(p);
    }
  }
  if (films.length) {
    say('Gravando o movimento…'); await sleep(0);
    for (let n = 0; n < films.length; n += 4) {
      const some = films.slice(n, n + 4), W = abWatch(F, some.map((x) => x.o), (a, b) => void [a, b]);
      for (const x of some) {
        say('Gravando o movimento: ' + x.o.name); await sleep(0);
        let bi = F.now; x.mats.forEach((m, i) => { if (Math.abs(m.determinant()) > Math.abs(x.mats[bi].determinant()) * 1.001) bi = i; });
        const plain = x.entry.n.material, material = Array.isArray(plain) && !Array.isArray(x.o.o3.material) ? plain[0] : plain;
        const made = abFilmed(F, W, x.o, W.shots.get(x.o.id), x.mats[bi], material, bi); if (!made) continue;
        const glb = await abGlb(made.b.root); parts[x.at] = { ...x.flat, file: files.push({ name: x.o.name, data: made.film ? abWithFilm(glb, made.film.data) : glb }) - 1, size: abR(L.k * made.b.r, 2), faces: made.b.faces, looks: abSlide(F, x.o, made.b.root.children[0]), ...(made.film ? { film: made.film.ms } : {}), ...abMotion(L, F, abSame(x.mats) ? [x.mats[0]] : x.mats, made.b) };
      }
    }
    for (let i = parts.length - 1; i >= 0; i--) if (!parts[i]) parts.splice(i, 1);
  }
  for (const o of shown) if (o.ps) {
    say('Gravando as partículas: ' + o.name); await sleep(0);
    try { const made = abParticles(F, o); if (!made) continue; if (made.thin) notes.add('poucas');
      parts.push({ id: o.id, name: o.name, kind: 'model', cast: !made.sprites && o.cast !== false, ...(made.sprites ? { sprites: made.sprites } : {}), film: made.film.ms, file: files.push({ name: o.name, data: abWithFilm(await abGlb(made.b.root), made.film.data) }) - 1, size: abR(L.k * made.b.r, 2), faces: made.b.faces, ...abMotion(L, { time: () => 0 }, [new THREE.Matrix4()], made.b) });
    } catch (e) { console.warn('partículas', o.name, e); notes.add('particulas'); }
  }
  _expBake = new Map();
  // céu: uma bola pintada por dentro, bem longe
  try { const n = skyExportNode(); if (n) { n.updateMatrixWorld(true); const b = abBake(n, [n], n.matrixWorld); sky.push({ id: 'sky', name: 'Céu', kind: 'model', sky: true, clear: true, cast: false, faces: b.faces, file: files.push({ name: 'Ceu', data: await abGlb(b.root) }) - 1, size: abR(L.k * b.r, 2), ...abMotion(L, { time: () => 0 }, [n.matrixWorld], b) }); } } catch (e) { console.warn('céu', e); }
  // câmera: a que está ativa, ou a vista de agora
  const P = new THREE.Vector3(), Q = new THREE.Quaternion(), Z = new THREE.Vector3(), aim = S.render.w / S.render.h, side = Math.max(w, hh);
  const lens = (fov) => { const t = Math.tan((fov * DEG) / 2), f = Math.min(hh / 2 / t, w / 2 / (t * aim)); return (2 * Math.atan(side / 2 / f)) / DEG; };
  const co = sceneCamera(); let cam;
  const camera = (list, fovs) => { const loc = [], turn = []; let prev = null; list.forEach((m, i) => { m.decompose(P, Q, Z); prev = abTurn(Q, prev); loc.push({ t: F.time(i), v: abAt(L, P) }); turn.push({ t: F.time(i), v: prev }); });
    return { kind: 'camera', loc: abTrack(loc, 0.35, 2), rot: abTrack(turn.map((x) => ({ t: x.t, v: [x.v[0]] })), 0.03), tilt: abTrack(turn.map((x) => ({ t: x.t, v: [x.v[1], x.v[2]] })), 0.03), fov: abTrack(fovs.map((x, i) => ({ t: F.time(i), v: [lens(x)] })), 0.02) }; };
  if (co) { const list = F.world.get(co.id); cam = { id: co.id, name: co.name, ...camera(abSame(list) ? [list[0]] : list, abSame(list) ? [co.cam.fov] : F.fov.get(co.id)) }; }
  else { G.camP.updateMatrixWorld(true); cam = { id: 'view', name: 'Câmera', ...camera([G.camP.matrixWorld], [G.camP.fov * (G.camP.aspect < aim ? 1 : 1)]) }; }
  const fog = S.world.fog; if (fog && fog.on && fog.dens > 0) { cam.fog = { on: true, color: '#' + ((fog.auto && S.world.sky.kind !== 'none' && skyHorizonColor()) || new THREE.Color(fog.color)).getHexString(), near: abR((0.25 / fog.dens) * L.k, 1), far: abR((1.6 / fog.dens) * L.k, 1) }; }
  // luzes: as quatro mais fortes
  const mid = abSceneBox().getCenter(new THREE.Vector3()), lamps = shown.filter((o) => o.type === 'light' && o.light.power > 0).map((o) => {
    const list = F.world.get(o.id), K = o.light, pow = F.power.get(o.id), at = new THREE.Vector3().setFromMatrixPosition(list[F.now]);
    const loc = [], turn = []; let prev = null; (abSame(list) ? [list[0]] : list).forEach((m, i) => { m.decompose(P, Q, Z); prev = abTurn(Q, prev); loc.push({ t: F.time(i), v: abAt(L, P) }); turn.push({ t: F.time(i), v: prev }); });
    const top = Math.max(...pow), e = (top * S.world.exposure * AB_LAMP) / Math.PI, sun = K.kind === 'sun';
    const near = sun ? 0 : Math.min(4, Math.max(1, e)), fall = sun ? 0 : Math.min(100, (near * 1e6) / (L.k * L.k * Math.max(e, 1e-4)));
    const p = { id: o.id, name: o.name, kind: 'light', type: K.kind === 'sun' ? 'directional' : K.kind === 'spot' ? 'spot' : 'point', color: K.color, shadows: !!K.shadow, intensity: abTrack(pow.map((x, i) => ({ t: F.time(i), v: [sun ? Math.min(4, (x * S.world.exposure * AB_LAMP) / Math.PI) : near * (x / top)] })), 0.01), falloff: abR(fall, 4), loc: abTrack(loc, 0.35, 2), rot: abTrack(turn.map((x) => ({ t: x.t, v: [x.v[0]] })), 0.12), tilt: abTrack(turn.map((x) => ({ t: x.t, v: [x.v[1], x.v[2]] })), 0.12) };
    if (K.kind === 'spot') { p.cone = abR(K.angle * 2, 2); p.soft = abR(K.blend * 100, 1); }
    return { p, worth: sun ? e : e / Math.max(0.2, at.distanceToSquared(mid)) };
  }).sort((a, b) => b.worth - a.worth);
  if (lamps.length > 12) notes.add('luzes');
  lamps.filter((x) => x.p.shadows).slice(4).forEach((x) => { x.p.shadows = false; });
  const around = await abAround();
  if (around) around.file = files.push({ name: 'Ambiente', data: around.png, ext: 'png' }) - 1;
  // o chão invisível que só recebe a sombra
  if (S.world.ground && !sky.length && parts.some((p) => p.cast) && lamps.slice(0, 12).some((x) => x.p.shadows)) {
    const box = abSceneBox(), wide = box.getSize(new THREE.Vector3()).length() * 4 + 2, at = box.getCenter(new THREE.Vector3()).setY(box.min.y - wide * 0.0004);
    const m = new THREE.Mesh(new THREE.PlaneGeometry(wide, wide, 8, 8).rotateX(-Math.PI / 2), new THREE.MeshStandardMaterial({ color: '#000000', side: THREE.DoubleSide })); m.name = 'Sombra'; m.position.copy(at); m.updateMatrixWorld(true);
    const b = abBake(m, [m], m.matrixWorld);
    parts.unshift({ id: 'ground', name: 'Sombra no chão', kind: 'model', catcher: true, clear: true, cast: false, faces: b.faces, file: files.push({ name: 'Sombra', data: await abGlb(b.root) }) - 1, size: abR(L.k * b.r, 2), ...abMotion(L, { time: () => 0 }, [m.matrixWorld], b) });
  }
  const mood = JSON.stringify([S.world.ground, S.world.env, S.world.envI, S.world.bg, { ...S.world.sky, T: S.world.sky.T ? S.world.sky.T.id : 0 }]);
  if (L.mood !== mood) { L.mood = mood; L.off = []; }
  if (F.moves && drawn.some((o) => o.mat && o.mat.useNodes && o.mat.nodes && o.mat.nodes.nodes && o.mat.nodes.nodes.some((n) => n.t === 'time' && !n.mute))) notes.add('nos');
  const look = abLook(hh); if (S.fx.dof) notes.add('foco'); if (S.fx.outline) notes.add('contorno');
  const heavy = parts.reduce((n, p) => n + (p.faces || 0), 0);
  return { files, heavy, notes: [...notes], manifest: { v: 1, app: 'abyssal-3d', scene: L.scene, name: S.projName || 'Cena 3D', w, h: hh, fps: S.fps, duration: Math.round(end), bg: sky.length ? '#' + (skyHorizonColor() || new THREE.Color(S.world.bg)).getHexString() : S.world.bg, synced: !!AB.info.synced,
    parts: [...sky, ...parts, ...lamps.slice(0, 12).map((x) => x.p).reverse(), ...(around ? [{ id: 'room', name: 'Luz do ambiente', kind: 'light', type: 'photo', file: around.file, intensity: { v: [around.gain] }, turn: around.turn, loc: { v: [w / 2, hh / 2, 0] }, rot: { v: [0] }, tilt: { v: [0, 0] } }] : []), ...(look.length ? [{ id: 'look', name: 'Acabamento da cena', kind: 'look', effects: look }] : []), cam].filter((p) => !(L.off || []).includes(p.id)) } };
}
const AB_NOTES = {
  ossos: 'um personagem com ossos não pôde ser levado com movimento',
  tecido: 'como você está editando um modelo só, tecido e ondas ficam na forma de agora',
  formas: 'como você está editando um modelo só, a animação de formas fica na forma de agora',
  particulas: 'um emissor de partículas deu erro e não foi',
  poucas: 'são partículas demais para o celular: vai uma parte delas',
  foco: 'o desfoque de câmera (foco) fica só aqui: no editor, ligue o foco na camada da câmera',
  contorno: 'o contorno de desenho fica só aqui',
  nos: 'material em nós que muda com o tempo vai com a cara deste quadro',
  esqueleto: 'o esqueleto não vai: o personagem fica na pose de agora',
  luzes: 'só as 12 luzes mais fortes vão para o editor',
};

function abCover(text) {
  let el = $('abcover'); if (!text) { if (el) el.remove(); return; }
  if (!el) { el = h('div', { id: 'abcover' }, h('div', { class: 'abspin' }), h('div', { class: 'abtext' })); document.body.append(el); }
  el.lastChild.textContent = text;
}
async function abKeep(z) {
  if (!S.projId) return;
  await DB.putData(S.projId, z); const m = (await DB.getMeta(S.projId)) || { id: S.projId, created: Date.now() };
  Object.assign(m, { name: S.projName || m.name || 'Cena 3D', updated: Date.now(), objs: S.objs.length, faces: S.objs.filter((o) => o.type === 'mesh').reduce((a, o) => a + o.mesh.f.length, 0), size: z.length });
  m.thumb = makeThumb() || m.thumb; await DB.putMeta(m); S.dirty = false;
}
async function abSend() {
  if (AB.busy) return;
  if (!S.objs.some((o) => (o.type === 'mesh' || o.type === 'draw') && isVisibleDeep(o))) return toast('Coloque algum objeto na cena primeiro');
  if (!AB.host) return toast('Abra pelo Abyssal Motion para usar no projeto');
  AB.busy = true; closeMenus(); if (S.playing) togglePlay(false);
  try {
    if (S.mode !== 'object') enterMode('object');
    abCover('Preparando a cena…'); await nextFrame(); await nextFrame();
    const w = AB.info.w || (S.link && S.link.w) || S.render.w, hh = AB.info.h || (S.link && S.link.h) || S.render.h;
    const pack = S.link && S.link.mode === 'model' && AB.info.layer ? await abPackModel() : await abPack(w, hh, abCover);
    abCover('Guardando a cena…');
    if (pack.notes.length) {
      abCover(null);
      const go = await dialog('Antes de levar para o editor', h('div', null, h('div', { class: 'hint', style: 'font-size:13px;color:var(--tx2)' }, 'Quase tudo vai igual. Só isto muda:'), h('ul', { style: 'margin:8px 0 8px 18px;line-height:1.6;font-size:13px' }, ...pack.notes.map((n) => h('li', null, AB_NOTES[n]))), h('div', { class: 'hint' }, 'Para levar exatamente como está aqui, use o menu → Vídeo MP4 e escolha "Colocar no projeto aberto".')), [{ l: 'Cancelar', v: false }, { l: 'Levar assim', v: true, pri: true }]);
      if (!go) return;
      abCover('Guardando a cena…');
    }
    const ids = [];
    for (const [i, f] of pack.files.entries()) { abCover(`Guardando ${i + 1} de ${pack.files.length + 1}…`); ids.push(await abPut(exportName(f.name) + '.' + (f.ext || 'glb'), f.data)); f.data = null; }
    if (!abInEditor()) pack.manifest.home = S.link.home ||= AB.info.fresh;
    S.link.sent = pack.manifest.parts.map((p) => p.id);
    const z = await serializeProject(); await abKeep(z);
    pack.manifest.files = ids; pack.manifest.source = await abPut('cena.cena3d', z);
    AB.host.finish(JSON.stringify(pack.manifest));
    // the card's memory goes to the editor now, not when the page is collected
    try { G.renderer.forceContextLoss(); } catch (e) { void e; }
  } catch (e) { console.error(e); toast('Não consegui levar a cena: ' + (e && e.message || e), 5000); } finally { AB.busy = false; abCover(null); }
}

// ---------- volta: o que mudou no editor entra aqui ----------
function abApply(moves, have) {
  const L = S.link; if (!L || !L.k) return 0;
  const gone = have ? (L.sent || []).filter((id) => !have.includes(id)) : [];
  applyAnim(S.frame); relinkHierarchy(); for (const o of S.objs) o.o3.updateWorldMatrix(true, false);
  const X = new THREE.Matrix4().makeTranslation(...L.c).multiply(new THREE.Matrix4().makeScale(L.k, -L.k, -L.k)), Xi = X.clone().invert(), want = new Map(); let n = 0;
  const place = (a) => new THREE.Matrix4().makeTranslation(a[0], a[1], a[2]).multiply(abTurnBack(a[3], a[4], a[5])).multiply(new THREE.Matrix4().makeScale(a[6] * a[8], a[7] * a[8], Math.sqrt(Math.abs(a[6] * a[7])) * a[8]));
  for (const m of moves || []) {
    const o = byId(m.part); if (!o) continue;
    if (o.type === 'light') { if (m.color && m.color !== o.light.color) { o.light.color = m.color; n++; } if (m.bright && Math.abs(m.bright - 1) > 0.004) { o.light.power = clamp(o.light.power * m.bright, 0, 100); n++; } buildLight(o); }
    if (!m.now || !m.was || m.now.every((v, i) => Math.abs(v - m.was[i]) < (i < 3 ? 0.02 : 0.002))) continue;
    if (o.keys.p.length || o.keys.r.length || o.keys.s.length || o.track || o.bill) continue;
    want.set(o.id, Xi.clone().multiply(place(m.now)).multiply(place(m.was).invert()).multiply(X).multiply(o.o3.matrixWorld)); n++;
  }
  const first = new Map(S.objs.map((o) => [o.id, o.o3.matrixWorld.clone()])), goal = (o) => want.get(o.id) || (abModel(o) ? first.get(o.id) : null);
  const deep = (o) => { let d = 0, x = o; while (x.parent && (x = byId(x.parent))) d++; return d; };
  if (want.size) for (const o of [...S.objs].sort((a, b) => deep(a) - deep(b))) {
    const g = goal(o); let up = o.parent ? byId(o.parent) : null, touched = want.has(o.id); while (up && !touched) { touched = want.has(up.id); up = up.parent ? byId(up.parent) : null; }
    if (!g || !touched || o.keys.p.length + o.keys.r.length + o.keys.s.length) continue;
    const par = o.parent ? byId(o.parent) : null; if (par) par.o3.updateWorldMatrix(true, false);
    const l = par ? par.o3.matrixWorld.clone().invert().multiply(g) : g, P = new THREE.Vector3(), Q = new THREE.Quaternion(), Z = new THREE.Vector3(); l.decompose(P, Q, Z); const E = new THREE.Euler().setFromQuaternion(Q);
    o.p = P.toArray(); o.r = [E.x, E.y, E.z]; o.s = Z.toArray(); applyTransform(o); o.o3.updateWorldMatrix(true, false);
  }
  for (const m of moves || []) { const o = byId(m.part); if (o && o.cam && m.lens) { o.cam.fov = clamp((2 * Math.atan(Math.tan((o.cam.fov * DEG) / 2) * m.lens)) / DEG, 1, 170); if (o._cam) { o._cam.fov = o.cam.fov; o._cam.updateProjectionMatrix(); } updateCamHelper(o); n++; } }
  for (const id of gone) { const o = byId(id.split('#')[0]); if (!o) { (L.off ||= []).push(id); continue; } if (o && o.visible) { o.visible = false; o.o3.visible = false; AB.hidden++; } }
  if (n || AB.hidden) { applyAnim(); onSceneChanged(true); S.dirty = true; }
  return n;
}
const abModel = (o) => o.type !== 'empty';

// ---------- abrir, voltar e fechar ----------
async function abStart() {
  if (!AB.host) return false;
  const I = AB.info;
  if (I.model) return abOpenModel(I);
  if (!I.open) return false;
  abCover('Abrindo a cena…');
  try {
    const z = new Uint8Array(await (await fetch(I.open)).arrayBuffer()), id = 'ab_' + I.project + '_' + I.scene, old = await DB.getMeta(id);
    let use = z; if (old && old.updated > (I.saved || 0) + 1500) { const mine = await DB.getData(id); if (mine && await confirmDlg('Continuar de onde parou?', 'Você mexeu nesta cena depois da última vez que levou para o editor. Quer continuar com essas mudanças?', 'Continuar')) { use = new Uint8Array(mine); } }
    await DB.putData(id, use); await DB.putMeta({ ...(old || { created: Date.now() }), id, name: I.name || 'Cena 3D', updated: Date.now() });
    await openProject(id); if (S.link) S.link.scene = I.scene; else S.link = { scene: I.scene };
    const n = abApply(I.moves, I.have); AB.info.synced = true;
    U.stack.length = 0; updateUndoBtns(); await autosave(true);
    if (n || AB.hidden) toast([n ? 'As mudanças feitas no editor já estão aqui' : '', AB.hidden ? AB.hidden + ' objeto(s) apagado(s) no editor ficaram escondidos' : ''].filter(Boolean).join('. '), 4200);
    return true;
  } catch (e) { console.error(e); toast('Não consegui abrir a cena: ' + e.message, 5000); return false; } finally { abCover(null); }
}
async function abOpenModel(I) {
  abCover('Abrindo o modelo…');
  try {
    const f = new File([await (await fetch(I.model)).arrayBuffer()], (I.name || 'Modelo') + '.glb');
    await startProject(I.name || 'Modelo'); hideHome(); S.view.shade = 'material';
    const sp = [3.5, 6, 2.5]; addObj(makeObj('light', 'Sol', { p: sp, r: lookRot(sp, [0, 0, 0]) }), false);
    await importFiles([f]);
    const list = S.objs.filter((o) => o.type === 'mesh'); if (!list.length) throw new Error('o modelo veio vazio');
    const looks = I.looks || {};
    list.forEach((o, i) => { const k = looks[i] || looks.all; if (!k) return; if (k.color) { o.mat.color = k.color.slice(0, 7); } if (k.metal != null) o.mat.metal = k.metal; if (k.rough != null) o.mat.rough = k.rough; if (k.opacity != null && k.opacity < 1) { o.mat.opacity = k.opacity; o.mat.alpha = 'blend'; } if (k.glow) { o.mat.emis = o.mat.color; o.mat.emisI = k.glow; } syncMat(o); });
    for (const o of S.objs) if (o.o3) o.o3.updateWorldMatrix(true, false);
    const b = abWhole(); S.link = { mode: 'model', scene: I.scene || abNew(), r0: b.r, mid0: b.mid.toArray() };
    S.sel = new Set([list[0].id]); S.active = list[0].id; onSelChanged(); applyViewShading(); refreshViewBtns(); frameSelection();
    U.stack.length = 0; updateUndoBtns(); S.dirty = true; await autosave(true); S.dirty = false;
    return true;
  } catch (e) { console.error(e); toast('Não consegui abrir o modelo: ' + e.message, 5000); return false; } finally { abCover(null); }
}
async function abClose() {
  if (AB.busy) return;
  if (S.projId && S.dirty && abInEditor() && !S._home) {
    const v = await choiceDlg('Sair do modelador 3D', [{ l: S.link && S.link.sent ? 'Atualizar no projeto e sair' : 'Levar para o projeto e sair', v: 'send', i: 'import', pri: true }, { l: 'Só sair (a cena fica guardada aqui)', v: 'out', i: 'save' }]);
    if (!v) return; if (v === 'send') return abSend();
  }
  abCover('Guardando…'); try { if (S.playing) togglePlay(false); await autosave(true); } finally { abCover(null); }
  AB.host && AB.host.close();
}
window.abyssalBack = () => {
  if (AB.busy) return true;
  if ($('dlg').classList.contains('show')) { closeDialog(null); return true; }
  if (document.querySelector('.menu.show')) { closeMenus(); return true; }
  if ($('vse').classList.contains('show')) { closeVSE(); return true; }
  if ($('imgEd').classList.contains('show')) { closeImageEditor(); return true; }
  if ($('nodeEd').classList.contains('show')) { closeNodeEditor(); return true; }
  if ($('codeEd').classList.contains('show')) { closeCodeEditor(); return true; }
  if (S._home && S.projId) { hideHome(); return true; }
  if (!S._home && S.mode !== 'object') { enterMode('object'); return true; }
  abClose(); return true;
};
function abBar() {
  const name = h('button', { class: 'abname', onclick: (e) => mainMenu(e.currentTarget) }, h('b', { id: 'abTitle' }, 'Modelador 3D'), h('span', null, abInEditor() ? AB.info.title || 'Projeto aberto' : 'Cena 3D'));
  $('app').prepend(h('div', { id: 'abbar' }, h('button', { class: 'ib', title: 'Sair', onclick: abClose, html: ico('close', 19) }), name,
    h('button', { class: 'abgo', onclick: abSend, html: ico('import', 16) + `<span>${abInEditor() ? 'Salvar no projeto' : 'Usar em vídeo'}</span>` })));
}
window.abyssalKeep = () => { if (!AB.busy) autosave(true); };
window.abyssalPack = async (w, hh) => { const p = await abPack(w, hh, () => {}); return { manifest: p.manifest, files: p.files.map((f) => ({ name: f.name, b64: ab64(f.data, 0, f.data.length) })), notes: p.notes }; };
window.abyssalTest = { S, AB, renderImage, byId, enterMode, makeObj, addObj, setFrame, applyTransform, syncMat, abApply, serializeProject, loadProjectZip, newFromTemplate, TEMPLATES, abLink, openProject, showHome, applyViewShading, updateCam, addParticles, simulateCloth, updateSkins, rebuildGeo };
