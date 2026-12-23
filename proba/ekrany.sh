#!/usr/bin/env bash
# Zdjęcia ekranów i wynik próby z emulatora. Użycie: ekrany.sh plik.apk
set -eu
mkdir -p ekrany
export ANDROID_AVD_HOME=$HOME/.android/avd; mkdir -p "$ANDROID_AVD_HOME"
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm.rules >/dev/null
sudo udevadm control --reload-rules; sudo udevadm trigger --name-match=kvm; sleep 1
B=$ANDROID_HOME/cmdline-tools/latest/bin; OBRAZ='system-images;android-34;google_apis;x86_64'
(yes || true) 2>/dev/null | "$B/sdkmanager" --install "$OBRAZ" emulator platform-tools >/dev/null
echo no | "$B/avdmanager" create avd -n t -k "$OBRAZ" -d pixel_6 --force
PATH=$ANDROID_HOME/platform-tools:$PATH
"$ANDROID_HOME/emulator/emulator" -avd t -no-window -no-snapshot -no-boot-anim -gpu swiftshader_indirect -camera-back virtualscene >ekrany/emulator.log 2>&1 &
EMULATOR=$!
for i in $(seq 100); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break
  if ! kill -0 $EMULATOR || [ "$i" = 100 ]; then tail -30 ekrany/emulator.log; exit 1; fi
  sleep 3
done
echo "Emulator gotowy"; sleep 5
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
for i in $(seq -w 1 60); do
  sleep 2; zdjecie "u$i"
  adb logcat -d -s proba:I | grep -q 'Wynik:' && break
done
sleep 1; zdjecie u99
adb logcat -d -s proba:I AndroidRuntime:E | tee ekrany/wynik.txt
# To samo z prawdziwym mikrofonem i kamerą emulatora: czy aplikacja się nie wywraca.
adb shell am force-stop $P; adb shell pm grant $P android.permission.CAMERA; adb shell pm grant $P android.permission.RECORD_AUDIO
adb logcat -c; adb shell am start -W -n $P/.MainActivity; sleep 2
adb shell input tap $(srodek Zaczynam); sleep 12; zdjecie p1
adb shell input keyevent HOME; sleep 2; adb shell am start -W -n $P/.MainActivity; sleep 2; zdjecie p2
adb logcat -d -s proba:I AndroidRuntime:E | tee ekrany/prawdziwy.txt
# Mały podgląd zdjęć prosto w dzienniku, bo nie zawsze da się pobrać plik.
pip install -q pillow; python3 - <<'PY'
import base64,glob,io
from PIL import Image
p=sorted(glob.glob('ekrany/*.png')); u=[x for x in p if '/u' in x]
wybrane=[x for x in p if '/u' not in x]+u[::max(1,len(u)//10)]+u[-1:]
o=[Image.open(x).convert('RGB') for x in wybrane]; o=[i.resize((270,i.height*270//i.width)) for i in o]
k=7; w=-(-len(o)//k); a=Image.new('RGB',(k*276,w*(o[0].height+6)))
for n,i in enumerate(o): a.paste(i,(n%k*276,n//k*(o[0].height+6)))
b=io.BytesIO(); a.save(b,'JPEG',quality=70); t=base64.b64encode(b.getvalue()).decode()
print('PODGLAD',' '.join(wybrane))
for n in range(0,len(t),4000): print('OBRAZ:'+t[n:n+4000])
PY
adb shell pidof $P
! grep -q FATAL ekrany/wynik.txt ekrany/prawdziwy.txt
grep -q 'Wynik: DZIALA' ekrany/wynik.txt
