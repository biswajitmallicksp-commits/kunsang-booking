#!/bin/bash
# Opens the built app on an emulator and saves screenshots to /tmp/shots.
set -x
cd "$(dirname "$0")"; mkdir -p /tmp/shots
export ANDROID_AVD_HOME=/tmp/avd; mkdir -p $ANDROID_AVD_HOME
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm.rules
sudo udevadm control --reload-rules; sudo udevadm trigger --name-match=kvm; sudo chmod 666 /dev/kvm; ls -l /dev/kvm
df -h / | tail -1; nproc; free -m | head -2
B=$ANDROID_HOME/cmdline-tools/latest/bin; I="system-images;android-34;google_apis;x86_64"; A=$ANDROID_HOME/platform-tools/adb
yes 2>/dev/null | $B/sdkmanager emulator platform-tools "$I" | tail -3
echo no | $B/avdmanager create avd -n t -k "$I" -d pixel_6
keytool -genkeypair -keystore /tmp/t.jks -storepass testtest -alias t -keyalg RSA -dname CN=t
java -jar out/apksigner.jar sign --ks /tmp/t.jks --ks-pass pass:testtest --out /tmp/t.apk out/unsigned.apk
nohup $ANDROID_HOME/emulator/emulator -avd t -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 3072 >/tmp/emu.log 2>&1 &
for i in $(seq 1 120); do [ "$($A shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 3; done; date; $A devices
sleep 15; $A install /tmp/t.apk; $A logcat -c
$A shell am start -W -n in.naturelover.kunsang/.MainActivity; sleep 30
$A exec-out screencap -p > /tmp/shots/1-start.png
$A shell input keyevent BACK; sleep 15; $A exec-out screencap -p > /tmp/shots/2-back.png
$A shell input keyevent BACK; sleep 4; $A exec-out screencap -p > /tmp/shots/3-exit.png
$A shell svc wifi disable; $A shell svc data disable; sleep 4; $A shell am force-stop in.naturelover.kunsang
$A shell am start -W -n in.naturelover.kunsang/.MainActivity; sleep 15; $A exec-out screencap -p > /tmp/shots/4-offline.png
$A logcat -d | grep -iE 'kunsang|chromium|FATAL|AndroidRuntime' | tail -60 > /tmp/shots/log.txt
$A emu kill
exit 0
