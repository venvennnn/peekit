#!/usr/bin/env python3
"""Uses the real Play Store build on a phone, by looking at the screen and tapping, like a person.
Usage: release-test.py NEW.apk [OLD.apk]. With OLD, that version is installed and used first, then updated."""
import base64, glob, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET
PKG = 'com.orpheonquests.peekit'
NEW, OLD = sys.argv[1], (sys.argv[2:] or [None])[0]
os.makedirs('shots', exist_ok=True)
T0 = time.time()

def adb(*a, t=60, raw=False):
    try: r = subprocess.run(['adb', *a], capture_output=True, timeout=t)
    except subprocess.TimeoutExpired: return b'' if raw else ''
    return r.stdout if raw else (r.stdout + r.stderr).decode('utf8', 'replace')
def sh(c, **k): return adb('shell', c, **k)
def say(*a): print(f'[{time.time()-T0:5.0f}s]', *a, flush=True)
def shot(name):
    if os.environ.get('SEND') and not name.startswith('13-year-1'): tidy()
    d = adb('exec-out', 'screencap', '-p', raw=True); open(f'shots/{name}.png', 'wb').write(d); say('picture', name)
def nodes():
    """Every text on the screen with its middle. Reads the picture if the screen never rests."""
    sh('rm -f /sdcard/w.xml'); sh('uiautomator dump /sdcard/w.xml', t=25); x = sh('cat /sdcard/w.xml')
    i = x.find('<?xml'); out = []
    if i >= 0:
        try:
            for n in ET.fromstring(x[i:].strip()).iter('node'):
                b = list(map(int, re.findall(r'-?\d+', n.get('bounds'))))
                out.append((n.get('text') or n.get('content-desc') or '', (b[0]+b[2])//2, (b[1]+b[3])//2, n.get('class')))
            if any("isn't responding" in n[0] and 'Peekit' not in n[0] for n in out): # The test phone itself, not the app.
                for n in out:
                    if n[0] == 'Wait': sh(f'input tap {n[1]} {n[2]}'); time.sleep(4); start(); return []
            return out
        except ET.ParseError: pass
    open('/tmp/s.png', 'wb').write(adb('exec-out', 'screencap', '-p', raw=True))
    lines = {}
    for l in subprocess.run(['tesseract', '/tmp/s.png', '-', '--psm', '11', 'tsv'], capture_output=True, text=True).stdout.split('\n')[1:]:
        c = l.split('\t')
        if len(c) > 11 and c[11].strip(): lines.setdefault(tuple(c[2:5]), []).append(c)
    for w in lines.values():
        l = min(int(c[6]) for c in w); r = max(int(c[6])+int(c[8]) for c in w); t = min(int(c[7]) for c in w); b = max(int(c[7])+int(c[9]) for c in w)
        out.append((' '.join(c[11] for c in w), (l+r)//2, (t+b)//2, 'ocr'))
    return out
def find(text, exact=False):
    return [n for n in nodes() if (n[0] == text if exact else text.lower() in n[0].lower())]
def wait(text, secs=40, exact=False):
    end = time.time() + secs
    while time.time() < end:
        f = find(text, exact)
        if f: return f
        alive()
    shot('missing-' + re.sub(r'\W+', '-', text)); say('SCREEN', [n[0] for n in nodes() if n[0]][:60])
    fail(f'Never saw "{text}"')
def tap(text, last=False, secs=40, exact=False):
    n = wait(text, secs, exact)[-1 if last else 0]; sh(f'input tap {n[1]} {n[2]}'); say('tap', n[0][:50]); time.sleep(1.2)
def fail(m):
    say('FAILED:', m); finish(1)
def crashes(): return sh('logcat -d -b crash,main | grep -E -A30 "FATAL EXCEPTION|ANR in com.orpheon|Fatal signal"', t=90)
def alive():
    if not sh(f'pidof {PKG}').strip():
        say(crashes()[:6000]); fail('The app is not running any more')
def db(q): return sh(f"sqlite3 /data/data/{PKG}/databases/peekit_index.db \"{q}\"").strip()
def status(): return dict(l.split('|') for l in db('select status,count(*) from index_jobs group by status').split('\n') if '|' in l)
def tab(name):
    """The tabs hide behind an open keyboard. Back closes it, but without a keyboard Back would leave the app."""
    def tabs(): return [n for n in nodes() if n[2] > H * .85 and 'Settings' in n[0]]
    low = tabs()
    if not low:
        sh('input keyevent BACK'); time.sleep(2.5); shot('after-keyboard'); low = tabs()
        if not low: say('SCREEN', [n for n in nodes() if n[0]][-12:]); fail('The tabs did not come back after the keyboard closed')
    sh(f"input tap {int(W * {'Search': .2, 'Library': .5, 'Settings': .8}[name])} {low[0][2] if low else H - 150}"); time.sleep(1.5); alive()
W, H = 1080, 2400
def swipe(up=True, n=1):
    for _ in range(n): sh(f'input swipe {W//2} {int(H*(.7 if up else .3))} {W//2} {int(H*(.3 if up else .7))} 350'); time.sleep(.8)
def finish(code):
    crash = crashes()
    # The tool that reads the screen can crash as well. Only Peekit's own crashes count.
    crash = '\n--\n'.join(c for c in crash.split('\n--\n') if PKG in c)
    print('=== Crashes', crash[:5000] or 'none', flush=True)
    print(sh('logcat -d -s Peekit:E AndroidRuntime:E', t=90)[-3000:])
    if os.environ.get('SEND') or code:
        for f in sorted(glob.glob('shots/*')):
            if f.endswith('.png') and os.path.getsize(f):
                q = f[:-4] + '.jpg'; subprocess.run(['convert', f, '-quality', '94', q]); f = q
            elif not f.endswith('.mp4'): continue
            print('@@FILE', os.path.basename(f)); print(base64.encodebytes(open(f, 'rb').read()).decode().replace('\n', '')); print('@@END', flush=True)
    sys.exit(1 if 'FATAL' in crash or 'ANR in' in crash or 'Fatal signal' in crash else code)

sh('settings put global stay_on_while_plugged_in 7'); sh('settings put secure show_ime_with_hard_keyboard 1')
say(adb('root')); time.sleep(5); adb('wait-for-device')
if os.environ.get('SEND'): H = 1920; sh('wm size 1080x1920')
# The Android 11 phone keeps animations off, as battery saver does. The others move like most phones.
if '30' not in sh('getprop ro.build.version.sdk'):
    for a in ('window_animation_scale', 'transition_animation_scale', 'animator_duration_scale'): sh(f'settings put global {a} 1')
sh('settings put global sysui_demo_allowed 1')
def tidy():
    for c in ('enter', 'clock -e hhmm 1000', 'battery -e level 100 -e plugged false', 'network -e wifi show -e level 4 -e fully true', 'network -e mobile hide', 'notifications -e visible false'):
        sh('am broadcast -a com.android.systemui.demo -e command ' + c)
tidy()
for _ in range(12):
    sh('mkdir -p /sdcard/DCIM/Camera'); adb('push', 'samplelibrary/.', '/sdcard/DCIM/Camera/', t=300)
    sh('content call --method scan_volume --uri content://media --arg external_primary'); time.sleep(15)
    if sh('content query --uri content://media/external/images/media --projection _id').count('Row') >= 300: break
adb('logcat', '-G', '16M'); adb('logcat', '-c')

def install(apk): say('install', apk, adb('install', '-r', apk, t=300).strip())
def permit():
    for p in 'READ_MEDIA_IMAGES READ_MEDIA_VIDEO READ_MEDIA_VISUAL_USER_SELECTED POST_NOTIFICATIONS READ_EXTERNAL_STORAGE'.split(): sh(f'pm grant {PKG} android.permission.{p}')
def start(): say(sh(f'monkey -p {PKG} -c android.intent.category.LAUNCHER 1').split('\n')[-2:]); time.sleep(6)

install(OLD or NEW); permit(); start()
wait('Choose folders'); shot('01-welcome'); tap('Choose folders'); wait('Start with'); shot('02-folders'); tap('Start with')
time.sleep(4); tab('Library')
if OLD:
    end = time.time() + 600
    while time.time() < end and int(status().get('FAILED', 0)) < 40: time.sleep(5)
    say('old version', status(), db('select error_message,count(*) from index_jobs group by error_message')); shot('00-old-version')
    if int(status().get('FAILED', 0)) < 40: say('NOTE: the old version did not fail here')
    install(NEW); start(); tab('Library')
    time.sleep(10); say('just after the update', status())

# Pause and start again, while the screen is filmed the way Google Play asks for it.
wait('Pause'); shot('03-library-reading'); tap('Pause', exact=True); wait('Process now')
film = subprocess.Popen(['adb', 'shell', 'screenrecord --time-limit 60 --bit-rate 8000000 /sdcard/film.mp4'])
time.sleep(3); tap('Process now'); time.sleep(6); sh('input keyevent HOME'); time.sleep(4)
sh('cmd statusbar expand-notifications'); time.sleep(6); shot('04-notification')
p = find('Pause', exact=True)
if not p:
    e = [n for n in nodes() if n[0] == 'Expand']
    if e: sh(f'input tap {e[0][1]} {e[0][2]}'); time.sleep(2)
    p = find('Pause', exact=True)
if p: sh(f'input tap {p[0][1]} {p[0][2]}'); say('paused from the notification')
else: say('NOTE: no Pause in the notification', [n[0] for n in nodes() if n[0]][:30])
time.sleep(4); sh('cmd statusbar collapse'); time.sleep(3)
sh('pkill -INT screenrecord'); film.wait(30); time.sleep(3); adb('pull', '/sdcard/film.mp4', 'shots/film.mp4', t=120)
start(); tab('Library')
if find('Process now'): tap('Process now')

# Move around quickly while files are being read.
for i in range(14):
    for t in ('Settings', 'Search', 'Library'):
        x = {'Search': .2, 'Library': .5, 'Settings': .8}[t]; sh(f'input tap {int(W*x)} {H-150}'); time.sleep(.25)
    if i % 3 == 0: swipe(True); swipe(False)
alive(); say('moved around', status())
end = time.time() + 45*60; last = 0
while time.time() < end:
    s = status(); alive()
    if time.time() - last > 60: say(s); last = time.time()
    if not (int(s.get('WAITING', 0)) + int(s.get('PAUSED', 0)) + int(s.get('RUNNING', 0))): break
    if not find('Pause') and find('Process now'): tap('Process now')
    swipe(True); swipe(False); time.sleep(8)
s = status(); say('finished', s, 'texts', db('select count(*) from screen_texts'), 'speech', db('select count(*) from speech_segments'))
say('sound', db("select name,length(waveform_levels) from media_items where name like '% %.mp4'"))
say('heard', db('select text from speech_segments'))
if set(s) != {'DONE'}: fail(f'Not every file was read: {s} ' + db('select error_message,count(*) from index_jobs group by error_message'))
tidy(); tab('Library'); swipe(False, 4); shot('05-library')
swipe(True); shot('06-library-2'); swipe(False, 2)

tab('Search'); time.sleep(1); swipe(False, 2); shot('07-search-home')
def search(word):
    e = [n for n in nodes() if n[3] == 'android.widget.EditText'] or find('What did you') or [('', W//2, H//3, '')]
    sh(f'input tap {e[0][1]} {e[0][2]}'); time.sleep(1); sh('input keyevent MOVE_END ' + 'DEL '*20); sh('input text ' + word); time.sleep(4)
    # The keyboard may stay open. tab() closes it when it needs the tabs.
search('deposit'); wait('match'); shot('08-results'); say('RESULTS', [n[0] for n in nodes() if n[0]][:40])
swipe(True); shot('09-results-2'); swipe(False, 2)
f = find('Flat visit call')
if f:
    sh(f'input tap {f[0][1]} {f[0][2]}'); time.sleep(7); shot('10-player'); time.sleep(3); shot('11-player-2'); sh('input keyevent BACK'); time.sleep(2)
else: say('NOTE: the call was not on the first results page')
for w in ('garlic', 'launch', 'router'):
    search(w); wait('match'); shot('12-' + w); say(w, [n[0] for n in nodes() if n[0]][:14])

tab('Library'); swipe(False, 3)
for _ in range(8):
    if find('Your year in photos'): break
    swipe(True)
tap('Your year in photos'); time.sleep(5); shot('13-year-0')
if find('One update needed'): say('This phone has an old web view, as expected on Android 11'); sh('input keyevent BACK')
else:
    tap('Show me my year', secs=60)
    seen = set()
    for i in range(1, 27):
        time.sleep(1.5); shot(f'13-year-{i}')
        t = subprocess.run(['tesseract', f'shots/13-year-{i}.png', '-', '--psm', '11'], capture_output=True, text=True).stdout
        seen.add(' '.join(t.split())[:60])
    say('year cards', seen)
    if len(seen) < 4: fail(f'The year does not move: {seen}')
    sh('input keyevent BACK')
time.sleep(2); alive()
sh('settings put system accelerometer_rotation 0'); sh('settings put system user_rotation 1'); time.sleep(3); alive(); sh('settings put system user_rotation 0'); time.sleep(3)
tab('Settings'); shot('14-settings'); alive()
say('EVERYTHING WORKED'); finish(0)
