#!/usr/bin/env bash
# Emülatörde kurulum + açılış denemesi. Çökme olursa yığın izi günlüğe yazılır.
set -x
APK="$1"; OUT="$2"; mkdir -p "$OUT"
PKG=com.kameri.muzik
adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb install -r -g "$APK" || adb install -r "$APK"
# Deneme müzikleri (sinüs WAV) — kitaplık boş olmasın
python3 - <<'P'
import wave, struct, math
for i,(f,s) in enumerate([(440,8),(523,12),(330,6)]):
    w=wave.open(f"/tmp/deneme{i}.wav","wb"); w.setnchannels(2); w.setsampwidth(2); w.setframerate(44100)
    w.writeframes(b"".join(struct.pack("<hh",int(9000*math.sin(2*math.pi*f*n/44100)),int(9000*math.sin(2*math.pi*f*1.5*n/44100))) for n in range(44100*s)))
    w.close()
P
for i in 0 1 2; do adb push /tmp/deneme$i.wav /sdcard/Music/deneme$i.wav; done
adb shell content call --method scan_volume --uri content://media --arg external_primary || true
sleep 3
run() {
  name="$1"
  adb logcat -c
  adb shell am start -W -n $PKG/.MainActivity
  sleep 14
  adb exec-out screencap -p > "$OUT/$name-1.png"
  # biraz dokun: ilk satıra bas, sonra oynatıcıyı aç
  adb shell input tap 540 900; sleep 4
  adb exec-out screencap -p > "$OUT/$name-2.png"
  adb shell input keyevent KEYCODE_MEDIA_PLAY; sleep 6
  adb exec-out screencap -p > "$OUT/$name-3.png"
  adb logcat -d -v brief > "$OUT/$name-logcat.txt"
  adb logcat -d -b crash > "$OUT/$name-crash.txt"
  if grep -qE "FATAL EXCEPTION|ANR in $PKG" "$OUT/$name-logcat.txt" "$OUT/$name-crash.txt"; then
    echo "=== $name: ÇÖKME ==="
    grep -A40 -E "FATAL EXCEPTION|ANR in" "$OUT/$name-crash.txt" "$OUT/$name-logcat.txt" | head -120
    echo "CRASH" >> "$OUT/status.txt"
  else
    echo "=== $name: çökme yok ==="
  fi
  adb shell pidof $PKG && echo "$name: süreç çalışıyor" || echo "$name: SÜREÇ YOK"
  adb shell run-as $PKG cat files/crash.txt 2>/dev/null | head -60
}
run izinli
adb shell am force-stop $PKG
run ikinci
# izinsiz temiz kurulum
adb uninstall $PKG
adb install -r "$APK"
run izinsiz
adb shell pm grant $PKG android.permission.READ_MEDIA_AUDIO || true
adb shell pm grant $PKG android.permission.READ_MEDIA_VIDEO || true
adb shell am force-stop $PKG
run izinsonra
exit 0
