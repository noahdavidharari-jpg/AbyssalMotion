sh('wm size 1080x2340'); sh('wm density 450')
for k in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale'): sh(f'settings put global {k} 0')
say(adb('install', '-g', 'app.apk', t=300).strip()); sh(f'cmd locale set-app-locales {APP} --locales pt-BR')
sh(f'mkdir -p {FILES}')
V = f'file:{FILES}/video.mp4'; F = f'file:{FILES}/foto.jpg'
def tr(x, y, z=0, s=1): return f'<transform><location value="{x},{y},{z}"/><scale value="{s},{s}"/></transform>'
demo = f'''<scene title="Meu edit" width="1080" height="1920" fps="30" totalTime="6000" bgcolor="#ff0b1a26">
<shape id="1" label="Clipe" startTime="0" endTime="4000" s=".rect" fillType="media" mediaFillMode="fill" fillVideo="{V}">{tr(540,760)}<property name="size" type="vec2" value="1080,1200"/></shape>
<shape id="2" label="Foto" startTime="1500" endTime="6000" s=".rect" fillType="media" mediaFillMode="fill" fillImage="{F}">{tr(540,1420)}<property name="size" type="vec2" value="640,640"/><effect id="absent.glow" hidden="false"/><effect id="absent.vignette" hidden="false"/></shape>
<text id="3" label="Titulo" startTime="300" endTime="5000" size="120" align="center" fillColor="#ffffffff">{tr(540,360)}<content>ABYSSAL</content></text>
<shape id="4" label="Forma" startTime="0" endTime="6000" s=".star" fillType="color" fillColor="#ff3fd0c0">{tr(250,1650)}<property name="size" type="vec2" value="260,260"/></shape>
<model id="5" label="Robo" startTime="0" endTime="6000" src="file:{FILES}/robot.glb" look="real">{tr(820,1550)}<property name="size" type="float" value="260"/></model>
</scene>'''
open('demo.xml', 'w').write(demo)
ids = 'robot cat car castle bear bike boat bus campfire cake cactus bridge building burger cart chair chest clock cloud bed astronaut alien bee biplane'.split()
big = '<scene title="Pesada" width="1080" height="1920" fps="30" totalTime="6000" depthOrder="true" bgcolor="#ff18222e">' + ''.join(
    f'<model id="{i+1}" label="{m}" startTime="0" endTime="6000" src="file:{FILES}/{m}.glb" look="real">{tr(190+(i%4)*235,420+(i//4)*240,-60+(i%3)*70)}<property name="size" type="float" value="150"/></model>' for i, m in enumerate(ids)) + \
  f'<light id="90" startTime="0" endTime="6000" type="point" shadows="true">{tr(300,100,-700)}<property name="color" type="color" value="#ffffd0a0"/><property name="intensity" type="float" value="1.5"/></light>' \
  f'<light id="91" startTime="0" endTime="6000" type="directional" shadows="true"><transform><location value="540,400,-500"/><tilt value="-40,30"/></transform><property name="color" type="color" value="#ffb0c8ff"/></light></scene>'
open('big.xml', 'w').write(big)
for m in ids: adb('push', f'shared/assets/models/{m}.glb', FILES + '/')
for f in ('demo.xml', 'big.xml', f'{HERE}/video.mp4', f'{HERE}/foto.jpg'): adb('push', f, FILES + '/')
start('--es onboarding done', wait=12); alive('abertura'); foto('abertura'); words()
for w in ('Continuar', 'Agora não'): tap(w)
foto('inicio'); words()
for t in ('Ferramentas', 'Modelos', 'Comunidade', 'Presets', 'Elementos'):
    if tap(t, 3): foto('inicio-' + t); swipe(); foto('inicio-' + t + '-2')
start(f'--es xml {FILES}/demo.xml --ei frame 60', wait=14); alive('demo'); foto('editor'); words()
for i, nome in ((1, 'video'), (3, 'texto'), (4, 'forma'), (5, 'modelo')):
    page('none', f'--el select {i} --es panel Tools'); foto('camada-' + nome); swipe(2150, 1500); foto('camada-' + nome + '-2')
page('none', '--el select 4 --es panel Tools'); tap('Buscar ferramenta', 4); foto('busca'); sh('input tap 540 560'); time.sleep(1); sh('input text brilho'); time.sleep(4); foto('busca-brilho'); sh('input keyevent 4'); sh('input keyevent 4'); time.sleep(2)
for p, i in (('Grade', 1), ('MoveTransform', 1), ('Speed', 1), ('Effects', 2), ('ColorFill', 4), ('BorderShadow', 4), ('Blending', 1), ('EditText', 3), ('Model', 5), ('Crop', 1)):
    page('none', f'--el select {i} --es panel {p}'); foto('painel-' + p)
page('none', '--el select 2 --es panel Effects --ei effect 0'); foto('painel-efeito')
for p in ('add', 'effects', 'media', 'presets', 'history', 'captions', 'export'):
    page(p, '--el select 1'); foto('pagina-' + p)
    if p == 'add':
        words()
        for t in ('Forma.*', 'Áudio', 'Objeto.*', 'Elementos?', 'Texto', 'Desenho.*'):
            if tap(t, 2): foto('add-' + t.strip('.*?'))
    if p == 'effects': words()
page('none', '--el select 1 --es panel Tools'); page('silence', wait=10); foto('tirar-silencios'); tap('Cortar silêncios', 3); foto('depois-dos-cortes')
start(f'--es xml {FILES}/demo.xml --ei frame 60', wait=10)
page('none', '--el select 1 --es panel Tools'); page('duck', wait=10); foto('abaixar-na-fala')
start(f'--es xml {FILES}/demo.xml --ei frame 60', wait=10)
page('many'); foto('varias'); words()
if tap('Mais.*', 2): foto('varias-menu')
if tap('Tela dividida', 3): foto('tela-dividida'); sh('input tap 160 1750'); time.sleep(3); foto('tela-dividida-2')
if os.path.isdir(f'{HERE}/camp'):
    for f in os.listdir(f'{HERE}/camp'): adb('push', f'{HERE}/camp/{f}', FILES + '/', t=200)
    start(f'--es xml {FILES}/demo.xml --ei frame 60', wait=12)
    page('import', f'--es file file://{FILES}/truck.glb', wait=14); alive('importar'); foto('modelo-pasta'); words(); say(sh('logcat -d -s AMTest AMMedia | tail -12'))
    page('none', '--es panel Tools', wait=3); tap('Explodir partes', 6); foto('explodir'); words()
    start(f'--es xml {FILES}/demo.xml --ei frame 60', wait=12); page('import', f'--es file file://{FILES}/truck.glb', wait=14)
    page('enter', wait=8); foto('modelo-pasta-dentro'); words()
    sh('input tap 540 620'); time.sleep(3); foto('modelo-pasta-parte')
    start(f'--es xml {FILES}/camp.xml --ei frame 40', wait=45); alive('acampamento'); foto('acampamento')
    page('none', '--el select 68899358 --es panel Tools', wait=4); foto('acampamento-tronco'); sh('input swipe 540 700 760 500 400'); time.sleep(4); foto('acampamento-arrastado')
    sh(f'am start -n {APP}/app.absentmotion.MainActivity --activity-single-top --ei frame 80'); time.sleep(10); foto('acampamento-2')
start(f'--es xml {FILES}/big.xml --ei frame 10', wait=40); alive('pesada'); foto('pesada'); say(sh(f'dumpsys meminfo {APP} | grep -E "Graphics|TOTAL|Native Heap|Dalvik Heap"'))
for f in (20, 40, 60): start(f'--ei frame {f} --activity-single-top', wait=12); alive(f'pesada quadro {f}')
foto('pesada-2'); say(sh(f'dumpsys meminfo {APP} | grep -E "Graphics|TOTAL|Native Heap"'))
page('studio', wait=14); foto('modelador')
