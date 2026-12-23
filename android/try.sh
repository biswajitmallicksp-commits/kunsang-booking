#!/bin/bash
# Tries the app on an emulator. A stand-in server plays the booking server, so no real login or booking is used.
set -x
cd "$(dirname "$0")"; mkdir -p /tmp/shots
export ANDROID_AVD_HOME=/tmp/avd; mkdir -p $ANDROID_AVD_HOME
sudo chmod 666 /dev/kvm
B=$ANDROID_HOME/cmdline-tools/latest/bin; I="system-images;android-34;google_apis;x86_64"; A=$ANDROID_HOME/platform-tools/adb; P=in.naturelover.kunsang
# test build only: same code, plain http allowed for the stand-in server
rm -rf /tmp/t; cp -r . /tmp/t; sed -i 's/usesCleartextTraffic="false"/usesCleartextTraffic="true"/' /tmp/t/AndroidManifest.xml; bash /tmp/t/build.sh >/dev/null
keytool -genkeypair -keystore /tmp/t.jks -storepass testtest -alias t -keyalg RSA -dname CN=t
java -jar out/apksigner.jar sign --ks /tmp/t.jks --ks-pass pass:testtest --out /tmp/t.apk /tmp/t/out/unsigned.apk
cat > /tmp/srv.py <<'P'
import http.server,json,time
N=[0];L=[0]
class H(http.server.BaseHTTPRequestHandler):
    def do_POST(s):
        q=json.loads(s.rfile.read(int(s.headers['Content-Length'])));N[0]+=1;print('ASK',N[0],q,flush=True)
        H.a={'ok':True,'data':{'now':int(time.time()*1000),'items':[] if not q['since'] else [{'id':'KH-TEST22','guest':'Test Guest','rooms':'Room 101, Suite A','in':'2027-01-10','out':'2027-01-12','heads':5}]}}
        if q['action']=='list':
            L[0]+=1; b=lambda i,g,s,a,o,n,k,r: {'id':i,'guest':g,'status':s,'in':a,'out':o,'adults':n,'kids':k,'rooms':r,'source':'Phone'}
            T=['2027-01-09','2027-01-10'][L[0]>=4]
            A=b('KH-AAAA22','Asha','Confirmed','2027-01-10','2027-01-12',4,1,['Suite A (Premium)']); P=b('KH-PPPP22','Pia','Pending','2027-01-11','2027-01-12',2,0,['Room 101 (View 2)'])
            C=b('KH-CCCC22','Chandan','Confirmed','2027-01-15','2027-01-16',3,0,['Room 102 (View 2)']); D=b('KH-DDDD22','Dead request','Pending','2027-01-15','2027-01-16',9,0,['Room 103'])
            B=[A,P,C,D]
            if L[0]>=2: B=[dict(A,adults=6),dict(P,status='Confirmed'),b('KH-NNNN22','Naren','Confirmed','2027-01-20','2027-01-21',2,0,['Room 103 (Standard 4)']),b('KH-MMMM22','My own','Confirmed','2027-01-22','2027-01-23',2,0,['Room 103'])]
            H.a={'ok':True,'data':{'role':'staff','info':{'today':T},'bookings':B}}
        if q['token']=='dead': H.a={'ok':False,'error':'session'}
        s.send_response(302);s.send_header('Location','/answer');s.send_header('Content-Length','0');s.end_headers()
    def do_GET(s):
        b=json.dumps(H.a).encode();s.send_response(200);s.send_header('Content-Length',str(len(b)));s.end_headers();s.wfile.write(b)
http.server.ThreadingHTTPServer(('0.0.0.0',8099),H).serve_forever()
P
nohup python3 /tmp/srv.py > /tmp/shots/server.txt 2>&1 &
yes 2>/dev/null | $B/sdkmanager emulator platform-tools "$I" | tail -1
echo no | $B/avdmanager create avd -n t -k "$I" -d pixel_6
nohup $ANDROID_HOME/emulator/emulator -avd t -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 3072 >/tmp/emu.log 2>&1 &
for i in $(seq 1 120); do [ "$($A shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 3; done
sleep 15; $A install /tmp/t.apk; $A root; sleep 4; $A wait-for-device; $A logcat -c
shot() { $A exec-out screencap -p > /tmp/shots/$1.png; }
$A shell am start -W -n $P/.MainActivity; sleep 25; shot 1-start
U=$($A shell dumpsys package $P | grep -m1 -oE 'userId=[0-9]+' | cut -d= -f2)
WATCH=""
session() { $A shell am force-stop $P; echo "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"token\">$1</string><string name=\"api\">http://10.0.2.2:8099/exec</string><boolean name=\"askedB\" value=\"true\"/>$WATCH</map>" > /tmp/news.xml
  $A shell mkdir -p /data/data/$P/shared_prefs; $A push /tmp/news.xml /data/data/$P/shared_prefs/news.xml; $A shell "chown -R $U:$U /data/data/$P/shared_prefs; restorecon -R /data/data/$P/shared_prefs"; }
look() { $A shell am broadcast --include-stopped-packages -f 32 -n $P/.News; sleep 7; }
session good; $A shell pm grant $P android.permission.POST_NOTIFICATIONS
look; echo "first look, expect 0:"; $A shell dumpsys notification --noredact | grep -c "pkg=$P"
look; look
$A shell dumpsys notification --noredact | grep -E "android.title=|android.text=" | grep -aE 'Guest|2027|Room|10/01' > /tmp/shots/notes.txt
$A shell dumpsys alarm | grep -A3 "$P" | head -12 > /tmp/shots/alarm.txt
$A shell cmd statusbar expand-notifications; sleep 4; shot 2-shade
$A shell cmd statusbar collapse; sleep 1
$A shell am start -W -n $P/.MainActivity --es booking KH-TEST22; sleep 15; shot 3-tapped
$A shell cmd notification 2>/dev/null >/dev/null; $A shell pm clear $P; $A shell pm grant $P android.permission.POST_NOTIFICATIONS
WATCH="<boolean name=\"watch\" value=\"true\"/><string name=\"own\">{&quot;KH-MMMM22&quot;:$(date +%s)000}</string>"; session kitchen
note() { echo "== $1"; $A shell dumpsys notification --noredact | grep -A60 "pkg=$P" | grep -aE "android.title=|android.text=|android.bigText=" ; }
( look >/dev/null; note "first look, expect nothing"; look >/dev/null; note "expect Asha changed, Pia confirmed, Naren new, Chandan cancelled; not My own, not Dead request"; look >/dev/null; note "same again"; look >/dev/null; note "next day, expect the count"; ) > /tmp/shots/watch.txt 2>/dev/null
$A shell cmd statusbar expand-notifications; sleep 4; shot 5-watch; $A shell cmd statusbar collapse; WATCH=""
session dead; look; $A shell cmd statusbar expand-notifications; sleep 4; shot 4-relogin
$A logcat -d | grep -iE 'Kunsang|FATAL|AndroidRuntime' | tail -50 > /tmp/shots/log.txt
$A emu kill
exit 0
