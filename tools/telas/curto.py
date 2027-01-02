"""Only the preview while it plays, at two qualities."""
sh('wm size 1080x2340'); sh('wm density 450')
say(adb('install', '-g', 'app.apk', t=300).strip()); sh(f'mkdir -p {FILES}')
src = open(f'{HERE}/roteiro.py').read(); i, j = src.index("V = f'file:"), src.index('start('); exec(src[i:j], globals())
for f in os.listdir(f'{HERE}/camp'): adb('push', f'{HERE}/camp/{f}', FILES + '/', t=200)
start('--es onboarding done', wait=12)
foto('novidades')
for w in ('Continuar', 'Agora não'): tap(w)
for name in ('camp', 'big', 'demo'):
    for q in ('Full', 'Quarter'):
        sh(f'am force-stop {APP}'); start(f'--es xml {FILES}/{name}.xml --es quality {q} --ei frame 20', wait=45); foto(f'{name}-{q}-parado')
        page('play', wait=25); foto(f'{name}-{q}-tocando'); alive(f'{name} {q}')
        sh('input tap 540 1440'); time.sleep(25); foto(f'{name}-{q}-parou')
