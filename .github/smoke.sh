#!/usr/bin/env bash
# Emülatörde gerçekçi açılış ve kullanım denemesi. Çökmeler yığın iziyle günlüğe yazılır.
APK="$1"; OUT="$2"; SHOTS="${3:-0}"; mkdir -p "$OUT"
PKG=com.kameri.muzik
REL=https://github.com/alikameri68/kameri-muzik/releases/download
adb wait-for-device
adb root >/dev/null 2>&1; sleep 3; adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ]; do sleep 2; done
adb shell mkdir -p /sdcard/Music /sdcard/Movies /sdcard/Download
api=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
echo "API $api"

# Gerçekçi medya: etiketli ve kapaklı MP3, M4A, video
cd /tmp
ffmpeg -loglevel error -y -f lavfi -i "testsrc=size=600x600:rate=1" -frames:v 1 kapak.jpg
for i in 1 2 3 4 5 6; do
  ffmpeg -loglevel error -y -f lavfi -i "sine=frequency=$((200*i)):duration=$((20+i*7))" -i kapak.jpg -map 0 -map 1 -c:a libmp3lame -b:a 192k -c:v mjpeg -disposition:v attached_pic \
    -metadata title="Şarkı $i Ğüşiöç" -metadata artist="Sanatçı $((i%3))" -metadata album="Albüm $((i%2))" -metadata track="$i" -metadata date=2020 s$i.mp3
  adb push s$i.mp3 /sdcard/Music/s$i.mp3 >/dev/null
done
ffmpeg -loglevel error -y -f lavfi -i "sine=frequency=330:duration=40" -c:a aac -metadata title="M4A deneme" -metadata artist="Sanatçı 1" m.m4a && adb push m.m4a /sdcard/Music/m.m4a >/dev/null
ffmpeg -loglevel error -y -f lavfi -i "testsrc=size=1280x720:rate=25:duration=12" -f lavfi -i "sine=frequency=500:duration=12" -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -shortest v.mp4 && adb push v.mp4 /sdcard/Movies/v.mp4 >/dev/null
ffmpeg -loglevel error -y -f lavfi -i "sine=frequency=700:duration=2" kisa.mp3 && adb push kisa.mp3 /sdcard/Download/kisa.mp3 >/dev/null
adb shell content call --method scan_volume --uri content://media --arg external_primary >/dev/null 2>&1
for f in Music/s1.mp3 Music/s2.mp3 Music/s3.mp3 Music/s4.mp3 Music/s5.mp3 Music/s6.mp3 Music/m.m4a Movies/v.mp4 Download/kisa.mp3; do
  adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/$f >/dev/null 2>&1
done
adb shell ls -la /sdcard/Music
sleep 4
cd - >/dev/null

check() {
  name="$1"
  adb logcat -d -v brief > "$OUT/$name.txt"
  adb logcat -d -b crash > "$OUT/$name-crash.txt" 2>/dev/null
  if grep -qE "FATAL EXCEPTION|Fatal signal|ANR in $PKG" "$OUT/$name.txt" "$OUT/$name-crash.txt"; then
    echo "##### $name: ÇÖKME (API $api) #####"
    cat "$OUT/$name-crash.txt" | head -80
    grep -B2 -A45 -E "FATAL EXCEPTION|Fatal signal|ANR in" "$OUT/$name.txt" | head -120
    echo CRASH >> "$OUT/status.txt"
  else
    echo "##### $name: tamam (API $api) #####"
  fi
  adb logcat -c
}
shot() {
  [ "$SHOTS" = "1" ] || return
  adb exec-out screencap -p > /tmp/sc.png
  echo "=====EKRAN $1 BAŞLA====="; base64 -w 0 /tmp/sc.png; echo; echo "=====EKRAN $1 BİTTİ====="
}
# Ekranda yazıyı bulup ortasına dokunur (uiautomator ağacından)
tapText() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  xy=$(python3 - "$1" <<'P'
import sys,re,xml.etree.ElementTree as ET
want=sys.argv[1]
try: root=ET.parse('/tmp/ui.xml').getroot()
except Exception: sys.exit()
for n in root.iter('node'):
    t=(n.get('text') or '')+' '+(n.get('content-desc') or '')
    if want in t:
        a=list(map(int,re.findall(r'\d+',n.get('bounds'))))
        print((a[0]+a[2])//2,(a[1]+a[3])//2); break
P
)
  if [ -n "$xy" ]; then echo "dokun: $1 ($xy)"; adb shell input tap $xy; else echo "bulunamadı: $1"; fi
}
start() { adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep "${1:-10}"; }
grant() { for p in READ_MEDIA_AUDIO READ_MEDIA_VIDEO POST_NOTIFICATIONS READ_EXTERNAL_STORAGE; do adb shell pm grant $PKG android.permission.$p 2>/dev/null; done; }

# 1) 2.5'ten güncelleme (kullanıcının geçtiği yol)
curl -sL -o /tmp/old25.apk $REL/v2.5.17/KameriMuzik-2.5.17.apk
adb install -r -g /tmp/old25.apk >/dev/null; grant; adb logcat -c
start 10; adb shell input keyevent KEYCODE_MEDIA_PLAY; sleep 4
adb install -r "$APK" >/dev/null; grant; adb logcat -c
start 14; shot acilis
check "2.5-ten-guncelleme"

# 2) 3.2.23'te çalarken güncelleme (oturum kaydı ile)
adb uninstall $PKG >/dev/null
curl -sL -o /tmp/old32.apk $REL/v3.2.23/KameriMuzik-3.2.23.apk
adb install -r -g /tmp/old32.apk >/dev/null; grant
start 10; adb shell input tap 540 1100; sleep 6; adb shell input keyevent KEYCODE_HOME; sleep 2
adb install -r "$APK" >/dev/null; grant; adb logcat -c
start 14
check "3.2-den-guncelleme"

# 3) Temiz kurulum, izinsiz açılış, sonra izin
adb uninstall $PKG >/dev/null; adb install -r "$APK" >/dev/null; adb logcat -c
start 8; shot izin
adb shell input keyevent KEYCODE_BACK; sleep 1
grant; adb shell am force-stop $PKG; start 12
check "temiz-kurulum"

# 4) Gezinme: ekranlar, oynatıcı, arka plan / ön plan, döndürme
for y in 600 900 1200; do adb shell input tap 540 $y; sleep 3; done
shot oynatici
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell input keyevent KEYCODE_HOME; sleep 3; start 5
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1; sleep 4; adb shell settings put system user_rotation 0; sleep 3
check "gezinme"

# 5) Çalma: parçaya dokun, oynatıcıyı aç, sözler, ses ayarları, karaoke, video
adb shell am force-stop $PKG; start 10
tapText "Müzik"; sleep 2
tapText "Şarkı 1"; sleep 8
shot calma
check "parca-calma"
tapText "Şarkı 1"; sleep 4
shot oynatici-acik
tapText "Sözler"; sleep 5
adb shell input keyevent KEYCODE_BACK; sleep 2
tapText "Ses"; sleep 3
shot ses
tapText "Karaoke"; sleep 4
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell input keyevent KEYCODE_HOME; sleep 6
adb shell cmd statusbar expand-notifications; sleep 3
shot bildirim
adb shell cmd statusbar collapse; sleep 1
start 6
check "oynatici-ses-karaoke"
tapText "Video"; sleep 3
tapText "v"; sleep 8
check "video"
adb shell input keyevent KEYCODE_BACK; sleep 2
tapText "Radyo"; sleep 6
tapText "Podcast"; sleep 4
check "radyo-podcast"

# 6) Rastgele dokunma testi (monkey)
adb shell monkey -p $PKG --throttle 120 --pct-syskeys 0 --pct-appswitch 0 --pct-anyevent 0 --ignore-security-exceptions -s 7 -v 2500 > "$OUT/monkey.txt" 2>&1
grep -A40 -E "// CRASH|// NOT RESPONDING" "$OUT/monkey.txt" | head -80
check "monkey"
shot son

# 7) Hata ekranı: sahte bir kayıt bırakıp açılışta gösterildiğini doğrula
adb shell am force-stop $PKG
u=$(adb shell stat -c %u /data/data/$PKG | tr -d '\r')
adb shell "mkdir -p /data/data/$PKG/files && echo 'DENEME KAYDI java.lang.IllegalStateException: deneme' > /data/data/$PKG/files/crash.txt && chown $u:$u /data/data/$PKG/files/crash.txt"
start 6
shot hata-ekrani
adb shell dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" | head -2
check "hata-ekrani"
exit 0
