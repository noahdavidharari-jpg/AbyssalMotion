"""Turns the single page of the 3D modeller into the files the app ships.

usage: patch.py modeller.html three-package-folder
"""
import pathlib, re, shutil, sys

here = pathlib.Path(__file__).parent
out = here.parent.parent / "shared/assets/modeler"
page = pathlib.Path(sys.argv[1]).read_text()
at = page.index("<script>", page.index("<body"))
head = page[:at]
end = page.index("</script>", at)
vendor = page[at + 8:end]
start = page.index("<script type=\"module\">", end) + len("<script type=\"module\">")
app = page[start:page.rindex("</script>")]


def swap(text, old, new, count=1):
    found = text.count(old)
    if found < 1 or count and found != count:
        raise SystemExit(f"expected {count} of {old[:80]!r}, found {found}")
    return text.replace(old, new)


head = re.sub(r'<link rel="(manifest|icon|apple-touch-icon)"[^>]*>\n?', "", head)
head = re.sub(r'<meta name="(apple-mobile-web-app-title|application-name|description)"[^>]*>\n?', "", head)
head = swap(head, "<title>Moldy — 3D no celular</title>", "<title>Modelador 3D</title>")
head = swap(head, '<meta name="theme-color" content="#18191d">', '<meta name="theme-color" content="#050e17">')
head = swap(head, '<span id="logoName">Moldy</span>', '<span data-ic="menu" class="icw"></span><span id="logoName">Menu</span>')
head = re.sub(r"#logo b\{[^}]*\}\n?", "", head, count=1)
head = swap(head, "</style>", (here / "sea.css").read_text() + "</style>", 1)

icon = ('<svg viewBox="0 0 64 64" xmlns="http://www.w3.org/2000/svg"><defs><linearGradient id="abg" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#1b7f92"/><stop offset="1" stop-color="#07202f"/></linearGradient></defs>'
        '<rect width="64" height="64" rx="16" fill="url(#abg)"/><path d="M32 11 50 21v20L32 51 14 41V21z" fill="#0a2c3d"/><path d="M32 11 50 21 32 31 14 21z" fill="#a8f7ea"/><path d="M14 21 32 31v20L14 41z" fill="#2fe0c8"/><path d="M50 21 32 31v20l18-10z" fill="#149c93"/>'
        '<path d="M6 47q6.500-6 13 0t13 0 13 0 13 0v7q-6.500 5-13 0t-13 0-13 0-13 0z" fill="#eafffb" opacity=".92"/></svg>')
app = re.sub(r"const MOLDY_SVG = `.*?`;", lambda _: "const MOLDY_SVG = `" + icon + "`;", app, count=1, flags=re.S)
app = swap(app, "function download(data, name, mime = 'application/octet-stream') {\n", "function download(data, name, mime = 'application/octet-stream') {\n  if (AB.host) return void abDownload(data instanceof Blob ? data : new Blob([data], { type: mime }), name);\n")
app = swap(app, "text = 'Moldy', font", "text = 'Abyssal', font")
app = swap(app, "'str', 'Moldy')", "'str', 'Abyssal')")
app = swap(app, "{ s: 'Moldy', font", "{ s: 'Abyssal', font")
app = swap(app, "(t = 'Moldy', a", "(t = 'Abyssal', a")
app = swap(app, "|| 'moldy'); }", "|| 'cena'); }")
app = swap(app, "root.name = 'Moldy';", "root.name = 'Cena';")
app = app.replace("# Moldy\\n", "# Abyssal Motion\\n").replace("'Moldy — passes", "'Passes")
app = swap(app, "+ '.moldy'", "+ '.cena3d'", 0)
app = swap(app, "'Arquivo .moldy salvo'", "'Arquivo da cena salvo'")
app = app.replace("'.moldy,.argila,", "'.cena3d,.moldy,.argila,").replace("argila|moldy)$", "argila|moldy|cena3d)$").replace("(moldy|argila)$", "(cena3d|moldy|argila)$")
app = swap(app, "ext === 'moldy')", "ext === 'moldy' || ext === 'cena3d')")
app = swap(app, "'Exportar projeto (.moldy)'", "'Salvar arquivo da cena'")
app = swap(app, "'Exportar .moldy'", "'Salvar arquivo da cena'")
app = swap(app, "'Moldy — guia rápido'", "'Guia rápido'")
app = swap(app, "toque no ícone do Moldy (canto de cima) → Projetos", "toque no nome da cena (canto de cima) → Cenas")
app = swap(app, "<b>Exportar:</b> no menu: .moldy (projeto), GLB", "<b>Usar no vídeo:</b> o botão de cima leva tudo para o editor: objetos, câmera, luzes e animação. Depois dá para mexer lá ou voltar para cá.<br>\n  <b>Exportar:</b> no menu: arquivo da cena, GLB")
app = swap(app, "estes comandos do Moldy", "estes comandos")
app = swap(app, "'Cena 3D (a animação do Moldy)'", "'Cena 3D (a sua animação)'")
app = swap(app, "'Projetos (tela inicial)'", "'Cenas (tela inicial)'")
app = swap(app, "class: 'htitle' }, 'Moldy')", "class: 'htitle' }, 'Modelador 3D')")
app = swap(app, "'Modele, esculpa, pinte, faça rig e anime'", "'Modele, esculpa, pinte e leve a cena para o vídeo'")
app = swap(app, "h('div', { class: 'hhead' },", "h('div', { class: 'hhead' }, h('button', { class: 'hclose', title: 'Sair', onclick: () => window.abyssalBack(), html: ico('close', 20) }),")
app = swap(app, "'Os projetos ficam guardados neste navegador. Para não perder, use \"Exportar .moldy\" no menu de cada projeto.'", "'As cenas ficam guardadas no app. As que você leva para um projeto ficam guardadas nele também.'")
app = swap(app, "h('span', null, 'Novo projeto')", "h('span', null, 'Nova cena')")
app = swap(app, "`Seus projetos (${list.length})`", "`Suas cenas (${list.length})`")
app = swap(app, "'Você ainda não tem projetos. Escolha", "'Você ainda não tem cenas. Escolha")
app = swap(app, "function updateTitle() { document.title = (S.projName ? S.projName + ' — ' : '') + 'Moldy'; const l = $('logoName'); if (l) l.textContent = S.projName || 'Moldy'; }", "function updateTitle() { document.title = S.projName || 'Modelador 3D'; const l = $('abTitle'); if (l) l.textContent = S.projName || 'Modelador 3D'; }")
app = swap(app, "https://www.gstatic.com/draco/versioned/decoders/1.5.7/", "draco/")
app = swap(app, "const isStandalone = () => ", "const isStandalone = () => true || ")
app = swap(app, "const list = onlySel ? S.objs", "const list = Array.isArray(onlySel) ? onlySel : onlySel ? S.objs")
app = swap(app, "settings: { fps: S.fps,", "settings: { link: S.link || null, fps: S.fps,")
app = swap(app, "const st = proj.settings || {};\n", "const st = proj.settings || {};\n  S.link = st.link || null;\n")
app = swap(app, "function clearScene() {\n", "function clearScene() {\n  S.link = null; if (AB.info.w) Object.assign(S.render, { preset: 'custom', w: AB.info.w, h: AB.info.h }); if (AB.info.fps) S.fps = AB.info.fps;\n")
app = swap(app, "  await showHome();\n}\n", "  abBar();\n  if (!(await abStart())) await showHome();\n}\n")
app = swap(app, "G.bgView = gradTex('#3a3e48', '#1c1e23');", "G.bgView = gradTex('#1c4052', '#081621');")
# the editor's own way of fitting light into a picture, so both sides look the same
app = swap(app, "G.renderer.toneMapping = THREE.AgXToneMapping;", "G.renderer.toneMapping = THREE.NeutralToneMapping;")
app = swap(app, "c = AgXToneMapping(c);", "c = NeutralToneMapping(c);")
app = swap(app, "  psUpdateAll(frame);\n  lightFlickerAll(frame);\n  uvMotionAll(frame);\n  for (const o of S.objs) {\n", "  if (!AB.quick) psUpdateAll(frame);\n  lightFlickerAll(frame);\n  if (!AB.quick) uvMotionAll(frame);\n  if (!AB.quick) for (const o of S.objs) {\n")
app = swap(app, "  if (S._rendering) return;\n  if (S.playing) tickPlayback(t);", "  if (S._rendering || AB.busy) return;\n  if (S.playing) tickPlayback(t);")
# three.js starts these lamps one metre up, which bent the light 45 degrees away from its arrow
app = swap(app, "  if (l.target) { l.target.position.set(0, 0, -1); g.add(l.target); }", "  if (l.target) { l.position.set(0, 0, 0); l.target.position.set(0, 0, -1); g.add(l.target); }")
mark = "// ======================================================================\n// INÍCIO"
app = swap(app, mark, (here / "abyssal.js").read_text() + "\n" + mark)
app = swap(app, " registerSW(); });", " });")
keep = "proj = { app: 'Moldy'"
app = app.replace(keep, "@@").replace("Moldy", "modelador").replace("@@", keep)
left = [line for line in (head + app).split("\n") if re.search(r"Moldy|MOLDY(?!_SVG)", line)]
for line in left:
    if not re.search(r"app: 'Moldy'|navigator.serviceWorker|installApp|appinstalled|Instalar|beforeinstall|instalar|cantinho|ícone", line):
        print("still named:", line[:200])

out.mkdir(parents=True, exist_ok=True)
(out / "index.html").write_text(head + '<script src="vendor.js"></script>\n<script type="module" src="app.js"></script>\n</body>\n</html>\n')
(out / "vendor.js").write_text(vendor)
(out / "app.js").write_text(app)
(out / "draco").mkdir(exist_ok=True)
for name in ("draco_decoder.wasm", "draco_wasm_wrapper.js"):
    shutil.copy(pathlib.Path(sys.argv[2]) / "examples/jsm/libs/draco/gltf" / name, out / "draco" / name)
print({f.name: f.stat().st_size for f in out.rglob("*") if f.is_file()})
