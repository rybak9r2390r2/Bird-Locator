#!/usr/bin/env bash
# Zdjęcia ekranów i wynik próby z emulatora. Użycie: ekrany.sh plik.apk
set -euo pipefail
mkdir -p ekrany
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm.rules >/dev/null
sudo udevadm control --reload-rules; sudo udevadm trigger --name-match=kvm; sleep 1
B=$ANDROID_HOME/cmdline-tools/latest/bin; OBRAZ='system-images;android-34;google_apis;x86_64'
yes | "$B/sdkmanager" --install "$OBRAZ" emulator platform-tools >/dev/null
echo no | "$B/avdmanager" create avd -n t -k "$OBRAZ" -d pixel_6 --force
PATH=$ANDROID_HOME/platform-tools:$PATH
"$ANDROID_HOME/emulator/emulator" -avd t -no-window -no-snapshot -no-boot-anim -gpu swiftshader_indirect -camera-back virtualscene >ekrany/emulator.log 2>&1 &
adb wait-for-device
timeout 300 bash -c 'until [ "$(adb shell getprop sys.boot_completed | tr -d "\r")" = 1 ]; do sleep 3; done'
adb install "$1"
P=pl.skadspiewa.proba
zdjecie() { adb exec-out screencap -p > "ekrany/$1.png"; }
srodek() { # dotyka przycisku o podanym napisie
  adb shell uiautomator dump /sdcard/u.xml >/dev/null
  adb shell cat /sdcard/u.xml | python3 -c 'import re,sys
m=re.search("text=\"%s\"[^>]*bounds=\"\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]\""%sys.argv[1],sys.stdin.read()); a=list(map(int,m.groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2)' "$1"
}
adb logcat -c
adb shell am start -W -n $P/.MainActivity --ez udawany true; sleep 3; zdjecie 00-start
adb shell input tap $(srodek Zaczynam)
for i in $(seq -w 1 26); do sleep 2; zdjecie "u$i"; done
adb logcat -d -s proba:I AndroidRuntime:E | tee ekrany/wynik.txt
# To samo z prawdziwym mikrofonem i kamerą emulatora: czy aplikacja się nie wywraca.
adb shell am force-stop $P; adb shell pm grant $P android.permission.CAMERA; adb shell pm grant $P android.permission.RECORD_AUDIO
adb logcat -c; adb shell am start -W -n $P/.MainActivity; sleep 2
adb shell input tap $(srodek Zaczynam); sleep 12; zdjecie p1
adb shell input keyevent HOME; sleep 2; adb shell am start -W -n $P/.MainActivity; sleep 2; zdjecie p2
adb logcat -d -s proba:I AndroidRuntime:E | tee ekrany/prawdziwy.txt
adb shell pidof $P
! grep -q FATAL ekrany/wynik.txt ekrany/prawdziwy.txt
grep -q 'Wynik: DZIALA' ekrany/wynik.txt
