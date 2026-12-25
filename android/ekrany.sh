#!/usr/bin/env bash
# Sprawdza całą aplikację na emulatorze i robi zdjęcia ekranów. Użycie: ekrany.sh część plik-x86_64.apk nagranie.f32
# Części (lista, przelot, odleglosc, mikrofony, prawdziwy, wersja) są niezależne i na GitHubie idą obok siebie.
# Nagranie: 48 kHz, jeden kanał, liczby 32-bitowe; aplikacja słyszy je tak, jakby dochodziło z jednego miejsca.
set -eu
CZESC=$1; shift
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
adb root; sleep 2; adb wait-for-device
adb install "$1"; adb push "$2" /data/local/tmp/ptak.f32; adb shell chmod 644 /data/local/tmp/ptak.f32
P=pl.skadspiewa.app; A=$P/pl.skadspiewa
zdjecie() { adb exec-out screencap -p > "ekrany/$1.png"; }
gdzie() { # środek widoku o podanym napisie lub opisie (wyrażenie regularne)
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1 || true
  adb shell cat /sdcard/u.xml | python3 -c 'import re,sys
m=re.search("(?:text|content-desc)=\"(?:%s)\"[^>]*bounds=\"\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]\""%sys.argv[1],sys.stdin.read())
if not m: sys.exit(1)
a=list(map(int,m.groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2)' "$1"
}
nie_ma() { echo "NIE MA: $1"; zdjecie "blad-$(ls ekrany | wc -l)"; return 1; }
czekaj() { # czeka, aż pojawi się napis; próbuje do [2] razy
  for _ in $(seq "${2:-5}"); do if gdzie "$1" >/dev/null; then echo "widać: $1"; return 0; fi; sleep 1; done; nie_ma "$1"
}
dotknij() { # dotyka widoku o podanym napisie; próbuje do [2] razy
  for _ in $(seq "${2:-5}"); do if XY=$(gdzie "$1"); then adb shell input tap $XY; echo "dotknięto: $1"; return 0; fi; sleep 1; done; nie_ma "$1"
}
BLEDY=0; krok() { "$@" || BLEDY=$((BLEDY+1)); }

case $CZESC in
lista) # Nagranie z lasu: lista, szukanie, zaznaczenie znalezionego ptaka, ustawienia.
adb logcat -c
adb shell am start -W -n $A.MainActivity --es nagranie /data/local/tmp/ptak.f32
sleep 1; zdjecie 01-pusto; sleep 22; zdjecie 02-lista
krok dotknij 'Znajdź (?:go|ją)' 20
krok czekaj 'Widzę (?:go|ją)!' 3 # jest od początku, zanim pojawi się kółko
for i in $(seq -w 1 16); do sleep 2; zdjecie "c$i"; done
krok czekaj 'Szukaj dalej' 30 # ten przycisk przychodzi razem z kółkiem
krok dotknij 'Widzę (?:go|ją)!'; krok czekaj 'Dotknij ptaka na obrazie'; zdjecie 08-dotknij
# Udawany ptak jest na wprost, a udawany telefon kołysze się o 7 stopni, więc środek ekranu jest blisko ptaka.
adb shell input tap 540 1200; krok czekaj 'Ptak był w kółku|Kółko było obok'; zdjecie 09-pomylka
krok dotknij 'Zapisz'; sleep 2; zdjecie 10-znaleziony
krok dotknij 'Słuchaj dalej'; sleep 6; zdjecie 11-lista
# Powoli, bo rozpędzona lista potrafi przewinąć lupę poza ekran.
adb shell input swipe 500 1900 500 900 1500; sleep 1; zdjecie 12-okolica
krok dotknij 'Szukaj ptaka po nazwie'; sleep 1; adb shell input text sikora; sleep 2; zdjecie 13-szukaj
adb shell input keyevent BACK; sleep 1; adb shell input swipe 500 700 500 2000 300; sleep 1
krok dotknij 'Moje ptaki'; sleep 1; zdjecie 14-moje; adb shell input keyevent BACK; sleep 1
krok dotknij 'Ustawienia'; sleep 1; zdjecie 15-ustawienia
for _ in 1 2; do adb shell input swipe 500 1900 500 500 300; sleep 1; done; krok dotknij 'Zdjęcia i źródła'; sleep 1; zdjecie 16-zrodla
adb logcat -d -s skad:I AndroidRuntime:E | tee ekrany/lista.txt
grep -q 'Etap: JEST' ekrany/lista.txt || BLEDY=$((BLEDY+1))
grep -q 'Pomyłka w stopniach: kółko [0-9]' ekrany/lista.txt || BLEDY=$((BLEDY+1)) ;;
przelot) # Ptak przelatuje w prawo: strzałka, a potem nowe kółko. Ekran ma 360 jednostek szerokości, jak OnePlus CPH2465.
adb shell wm density 480; sleep 3; adb logcat -c
adb shell am start -W -n $A.MainActivity --es nagranie /data/local/tmp/ptak.f32 --ez przelot true
krok dotknij 'Znajdź (?:go|ją)' 40
krok czekaj 'Szukaj dalej' 60; zdjecie 40-kolko
krok czekaj 'Przeni(?:ósł|osła) się w prawo' 60; zdjecie 41-strzalka
# Nowe kółko jest pierwszym, przy którym ptak jest wyżej: przedtem siedział na wysokości oczu.
krok czekaj 'Wyżej, w gałęziach' 60; sleep 1; zdjecie 42-nowe-kolko
krok dotknij 'Wróć'; sleep 1
adb logcat -d -s skad:I AndroidRuntime:E | tee ekrany/przelot.txt
grep -q 'Etap: JEST' ekrany/przelot.txt || BLEDY=$((BLEDY+1)) ;;
odleglosc) # „Jak daleko?”: ptak jest 14 m dalej, a po przejściu 7 m w bok prawie 16 m.
adb shell wm density 480; sleep 3; adb logcat -c
adb shell am start -W -n $A.MainActivity --es nagranie /data/local/tmp/ptak.f32
krok dotknij 'Znajdź (?:go|ją)' 40
krok dotknij 'Jak daleko\?' 60; krok czekaj 'Przejdź 10 kroków w bok'; zdjecie 50-przejscie-pionowo
sleep 16; zdjecie 51-przejscie-na-boku
krok dotknij 'Jestem po prawej'; krok czekaj 'Stań przodem do ptaka|Słyszę!'; zdjecie 52-nowe-miejsce
krok czekaj 'Około 1[2-9] m stąd' 60; zdjecie 53-odleglosc-na-boku
sleep 16; zdjecie 54-odleglosc-pionowo
krok dotknij 'Wróć'; krok dotknij 'Ustawienia'; sleep 1; adb shell input swipe 500 1500 500 700 300; sleep 1
krok dotknij 'Dłuższe kroki'; krok czekaj '10 kroków to 7,1 m'; zdjecie 55-krok
adb logcat -d -s skad:I AndroidRuntime:E | tee ekrany/odleglosc.txt
grep -q 'Odległość: 1[2-9]\.' ekrany/odleglosc.txt || BLEDY=$((BLEDY+1)) ;;
mikrofony) # Sprawdzenie mikrofonów na udawanym telefonie.
adb shell am start -W -n $A.SprawdzenieActivity --ez udawany true; sleep 2; krok dotknij Zaczynam
for i in $(seq 50); do sleep 2; [ "$i" = 12 ] && zdjecie 20-mikrofony; adb logcat -d -s proba:I | grep -q 'Wynik:' && break; done
sleep 1; zdjecie 21-mikrofony; adb logcat -d -s proba:I AndroidRuntime:E | tee ekrany/mikrofony.txt
grep -q 'Wynik: DZIALA' ekrany/mikrofony.txt || BLEDY=$((BLEDY+1)) ;;
prawdziwy) # Prawdziwy mikrofon i kamera emulatora: zgody, wyjście z aplikacji i powrót.
# Emulator nie mówi, gdzie ma mikrofony, więc udajemy, że zostały sprawdzone w ustawieniach.
D=/data/data/$P; adb shell "mkdir -p $D/shared_prefs; echo '<map><string name=\"mikrofony\">5 0.143 0.0 1.0</string></map>' > $D/shared_prefs/skad-spiewa.xml; chown -R \$(stat -c %u:%g $D) $D/shared_prefs; restorecon -R $D/shared_prefs"
adb shell am start -W -n $A.MainActivity; sleep 2; zdjecie 30-powitanie
krok dotknij 'Zacznij słuchać'; sleep 2; krok dotknij 'While using the app'; sleep 8; zdjecie 31-slucham
krok dotknij 'Szukaj dowolnego głosu'; sleep 2; dotknij 'While using the app' 2 || true; sleep 8; zdjecie 32-kamera
adb shell input keyevent HOME; sleep 2; adb shell am start -W -n $A.MainActivity; sleep 6; zdjecie 33-powrot
# Dopóki nic nie było słychać, „Widzę ptaka!” zapisuje od razu; gdyby emulator coś usłyszał, najpierw jest zaznaczanie.
krok dotknij 'Widzę ptaka!'; sleep 1; if gdzie 'Zapisz bez zaznaczania' >/dev/null; then krok dotknij 'Zapisz bez zaznaczania'; fi
krok czekaj 'Nieznany ptak: znaleziony!'; zdjecie 34-od-razu
adb logcat -d -s skad:I AndroidRuntime:E | tee ekrany/prawdziwy.txt ;;
wersja) # Na stronie jest nowsza wersja, potem ta sama, potem prawdziwa strona, a na końcu brak internetu.
W=/data/local/tmp/wersja.txt; MOJA=$(cat "$(dirname "$1")/wersja.txt"); STRONA=https://rybak9r2390r2.github.io/Bird-Locator/apka
otworz() { adb shell am force-stop $P; adb shell am start -W -n $A.MainActivity --es nagranie /data/local/tmp/ptak.f32 "$@"; }
ustawienia() { # co ustawienia mówią o wersji: [1] zdanie, [2] nazwa zdjęcia
  krok dotknij Ustawienia; sleep 1; for _ in 1 2 3; do adb shell input swipe 500 1900 500 400 300; sleep 1; done
  krok czekaj "$1" 25; zdjecie "$2"; adb shell input keyevent BACK; sleep 1
}
adb shell wm density 480; adb shell "echo 'chrome --disable-fre --no-first-run --no-default-browser-check' > /data/local/tmp/chrome-command-line; chmod 644 /data/local/tmp/chrome-command-line"; sleep 3; adb logcat -c
adb shell "echo $((MOJA+1)) > $W; chmod 644 $W"; otworz --es wersja file://$W
krok czekaj 'Jest nowa wersja aplikacji' 20; zdjecie 60-jest-nowa
ustawienia "Masz wersję $MOJA\. Na stronie jest już nowsza\." 61-ustawienia-nowsza
krok dotknij Pobierz; sleep 15; zdjecie 62-przegladarka
adb logcat -d -s ActivityTaskManager:I | grep 'act=android.intent.action.VIEW dat=https://rybak9r2390r2.github.io/' || krok nie_ma 'otwarta strona'
adb shell "echo $MOJA > $W"; otworz --es wersja file://$W; krok czekaj 'Znajdź (?:go|ją)' 40
if gdzie 'Jest nowa wersja aplikacji'; then echo 'Niepotrzebna kartka'; BLEDY=$((BLEDY+1)); fi; zdjecie 63-bez-kartki
ustawienia "Masz wersję $MOJA\. To najnowsza\." 64-ustawienia-najnowsza
# Co aplikacja powinna powiedzieć o prawdziwej stronie, zależy od tego, co na niej teraz jest.
if N=$(curl -fsS "$STRONA/wersja.txt"); then if [ "$N" -gt "$MOJA" ]; then TAK='Na stronie jest już nowsza'; else TAK='To najnowsza'; fi; else TAK='Nie udało się sprawdzić.*'; fi
echo "Prawdziwa strona: ${N:-brak numeru}"; otworz; ustawienia "Masz wersję $MOJA\. $TAK\." 65-prawdziwa-strona
adb shell svc wifi disable; adb shell svc data disable; sleep 3; otworz; krok czekaj 'Znajdź (?:go|ją)' 40; zdjecie 66-bez-internetu
ustawienia "Masz wersję $MOJA\. Nie udało się sprawdzić, czy jest nowsza\. Potrzebny jest internet\." 67-ustawienia-bez-internetu
adb logcat -d -s skad:I AndroidRuntime:E | tee ekrany/wersja.txt ;;
esac
# Podgląd zdjęć prosto w dzienniku, bo nie zawsze da się pobrać plik.
pip install -q pillow; python3 - <<'PY'
import base64,glob,io
from PIL import Image
p=sorted(glob.glob('ekrany/*.png')); c=[x for x in p if '/c' in x]
wybrane=[x for x in p if '/c' not in x]+c[::2]
o=[Image.open(x).convert('RGB') for x in wybrane]; o=[i.resize((300,i.height*300//i.width)) for i in o]
for s in range(0,len(o),10):
    cz=o[s:s+10]; k=5; w=-(-len(cz)//k); a=Image.new('RGB',(k*306,w*(o[0].height+6)))
    for n,i in enumerate(cz): a.paste(i,(n%k*306,n//k*(o[0].height+6)))
    b=io.BytesIO(); a.save(b,'JPEG',quality=72); t=base64.b64encode(b.getvalue()).decode()
    print(f'PODGLAD{s//10}',' '.join(wybrane[s:s+10]))
    for n in range(0,len(t),4000): print(f'OBRAZ{s//10}:'+t[n:n+4000])
PY
# Zacięcie ekranu („nie odpowiada”) to też błąd. Ślad pokazuje, co robił wtedy główny wątek.
if Z=$(adb shell "grep -l 'Cmd line: $P' /data/anr/*" 2>/dev/null | tr -d '\r' | head -1) && [ -n "$Z" ]; then
  echo "ZACIĘCIE: $Z"; BLEDY=$((BLEDY+1)); adb shell cat "$Z" | grep -m1 -A40 '"main" prio' || true
fi
echo "Błędy: $BLEDY"
adb shell pidof $P
! grep -q FATAL ekrany/*.txt
[ "$BLEDY" = 0 ]
