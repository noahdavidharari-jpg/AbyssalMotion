"""Measures how fluid the preview is at each quality."""
sh('wm size 1080x2340'); sh('wm density 450')
say(adb('install', '-g', 'app.apk', t=300).strip()); sh(f'mkdir -p {FILES}')
src = open(f'{HERE}/roteiro.py').read(); ns = dict(globals()); i, j = src.index("V = f'file:"), src.index('start('); exec(src[i:j], globals())
for f in os.listdir(f'{HERE}/camp'): adb('push', f'{HERE}/camp/{f}', FILES + '/', t=200)
start('--es onboarding done', wait=12)
for w in ('Continuar', 'Agora não'): tap(w)
flat = re.sub(r'<model.*?</model>', '', demo, flags=re.S)
open('plano.xml', 'w').write(flat); adb('push', 'plano.xml', FILES + '/')
for name in ('camp', 'big', 'demo', 'plano'):
    for q in ('Full', 'Half', 'Quarter', 'Sixth'):
        sh('logcat -c'); sh(f'am force-stop {APP}')
        start(f'--es xml {FILES}/{name}.xml --es quality {q} --ei bench 6 --ez benchlive true', wait=35)
        for _ in range(12):
            out = sh('logcat -d -s AMBench')
            if out.count('"phase"') >= 2: break
            time.sleep(4)
        for line in out.splitlines():
            m = re.search(r'(\{.*\})', line)
            if m:
                import json; d = json.loads(m[1]); say(name, q, d['phase'], ' '.join(f'{k}={d[k]:.1f}' if isinstance(d.get(k), float) else f'{k}={d.get(k)}' for k in ('previewFps', 'renderP50', 'renderP95', 'gapP50', 'uiFrames', 'uiP50', 'uiP95', 'uiAnimationP50', 'uiLayoutP50', 'uiDrawP50')))
        alive(f'{name} {q}')
