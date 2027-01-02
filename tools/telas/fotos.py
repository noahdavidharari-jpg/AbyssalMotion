#!/usr/bin/env python3
"""Opens the test app in a virtual phone, walks through its pages and keeps a picture of each in fotos/."""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET
HERE = os.path.dirname(os.path.abspath(__file__)); OUT = 'fotos'; os.makedirs(OUT, exist_ok=True)
APP = 'app.abyssalmotion'; FILES = f'/sdcard/Android/data/{APP}/files'
LOG = open(f'{OUT}/log.txt', 'w')
def say(*a): print(*a, flush=True); print(*a, file=LOG, flush=True)
def adb(*a, t=60):
    try: return subprocess.run(['adb', *a], capture_output=True, text=True, timeout=t).stdout
    except subprocess.TimeoutExpired: say('demorou', a); return ''
def sh(c, t=60): return adb('shell', c, t=t)
n = 0
def foto(name):
    global n
    n += 1; raw = subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=60).stdout
    p = f'{OUT}/{n:02d}-{name}'; open(p + '.png', 'wb').write(raw)
    from PIL import Image
    im = Image.open(p + '.png').convert('RGB'); im.resize((720, im.height * 720 // im.width), Image.LANCZOS).save(p + '.jpg', quality=84); os.remove(p + '.png')
    say('foto', name)
def tree():
    for _ in range(3):
        sh('uiautomator dump /sdcard/v.xml', 40); x = sh('cat /sdcard/v.xml')
        if x.startswith('<?xml'): return ET.fromstring(x)
        time.sleep(1)
    return ET.Element('x')
def find(text):
    for e in tree().iter('node'):
        if any(re.fullmatch(text, e.get(k) or '', re.I) for k in ('text', 'content-desc')):
            a, b, c, d = map(int, re.findall(r'\d+', e.get('bounds'))); return (a + c) // 2, (b + d) // 2
def tap(text, wait=1.5):
    at = find(text)
    if not at: say('nao achei', text); return False
    sh(f'input tap {at[0]} {at[1]}'); time.sleep(wait); return True
def swipe(y0=1700, y1=500, x=540): sh(f'input swipe {x} {y0} {x} {y1} 300'); time.sleep(1)
def start(*extra, wait=4): sh(f'am start -W -n {APP}/app.absentmotion.MainActivity ' + ' '.join(extra)); time.sleep(wait)
def page(p, *extra, wait=2.5): sh(f'am start -n {APP}/app.absentmotion.MainActivity --activity-single-top --es page {p} ' + ' '.join(extra)); time.sleep(wait)
def alive(what):
    pid = sh(f'pidof {APP}').strip(); say(what, 'vivo' if pid else 'FECHOU')
    if not pid: say(adb('logcat', '-d', '-b', 'crash', '-t', '120')[-6000:])
    return bool(pid)
def words(): say('textos:', ' | '.join(x for e in tree().iter('node') for x in [(e.get('text') or e.get('content-desc') or '').strip()] if x)[:1500])
exec(open(f'{HERE}/' + next((n for n in ('medir.py', 'curto.py') if os.path.exists(f'{HERE}/camp/' + n[:-3])), 'roteiro.py')).read())
open(f'{OUT}/logcat.txt', 'w').write('\n'.join(l for l in sh('logcat -d', 90).splitlines() if re.search(r'AM[A-Z][a-z]|AndroidRuntime|DEBUG  |libc  |lowmemory|lmkd|ActivityManager: (Process|Killing)', l))[-200000:])
