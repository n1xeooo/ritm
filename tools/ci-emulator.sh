#!/usr/bin/env bash
# Проверка на эмуляторе GitHub: ставит APK, запускает, проходит шаги, снимает экраны.
#   tools/ci-emulator.sh <apk> [старый.apk]
# Со старым APK сначала ставит его, затем новый поверх — как обновление у людей.
# Шаги (только для debug) — tools/ci-steps.txt. Снимки и журнал — в build/screens.
set -uo pipefail
APK="$1"; OLD="${2:-}"
PKG=com.nixeo.ritm
OUT=build/screens
mkdir -p "$OUT"

fail() { echo "::error::$1"; adb logcat -d > "$OUT/logcat.txt" 2>/dev/null; exit 1; }
shot() { adb exec-out screencap -p > "$OUT/$1.png"; echo "снимок: $1"; }
# Одинаковые снимки — значит экран закрыт окном или нажатия не попадают.
same() { [ "$(md5sum "$OUT"/*.png | cut -d" " -f1 | sort -u | wc -l)" -lt "$(ls "$OUT"/*.png | wc -l)" ]; }
start() { adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep "${1:-8}"; }
alive() {
  if adb logcat -d -s AndroidRuntime:E | grep -A25 'FATAL EXCEPTION'; then fail "Приложение упало ($1)"; fi
  [ -n "$(adb shell pidof $PKG | tr -d '\r')" ] || fail "Приложение не запущено ($1)"
}
tap_text() {
  adb shell uiautomator dump /sdcard/u.xml > /dev/null 2>&1
  local p
  p=$(adb exec-out cat /sdcard/u.xml | T="$1" python3 -c '
import os, re, sys, xml.etree.ElementTree as ET
want = os.environ["T"]
for n in ET.fromstring(sys.stdin.buffer.read()).iter("node"):
    if want in n.get("text", "") or want in n.get("content-desc", ""):
        a, b, c, d = map(int, re.findall(r"-?\d+", n.get("bounds")))
        print((a + c) // 2, (b + d) // 2)
        break') || p=""
  [ -n "$p" ] || { echo "::warning::Не нашёл на экране: $1"; return; }
  adb shell input tap $p
}

# Экран (профиль pixel_6 в workflow) — 1080x2400, как на эмуляторе автора: координаты вкладок совпадают.
adb shell wm size; adb shell wm density
adb logcat -c

if [ -n "$OLD" ]; then
  adb install "$OLD" || fail "Прошлая версия не поставилась"
  start; alive "прошлая версия"
  adb install -r "$APK" || fail "Новая версия не встаёт поверх прошлой: другой ключ подписи или меньший versionCode"
else
  adb install "$APK" || fail "APK не поставился"
fi
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS

# В debug пропускаем знакомство. Release закрыт для run-as — там смотрим только запуск.
if [ -z "$OLD" ] && adb shell run-as $PKG true > /dev/null 2>&1; then
  adb shell "run-as $PKG mkdir -p shared_prefs"
  VER=$(adb shell dumpsys package $PKG | sed -nE "s/.*versionName=([0-9.]+).*/\1/p" | head -1)
  printf '<?xml version="1.0" encoding="utf-8"?><map><boolean name="onboarding_done" value="true" /><string name="language">uk</string><string name="disclaimer_version">%s</string><string name="last_seen_version">%s</string></map>' "$VER" "$VER" |
    adb shell "run-as $PKG sh -c 'cat > shared_prefs/ritm_prefs.xml'"
  start 12; alive "запуск"
  while IFS= read -r line <&3 || [ -n "$line" ]; do
    line="${line%$'\r'}"
    case "$line" in ''|'#'*) continue;; esac
    k="${line%%:*}"; a="${line#*:}"
    case "$k" in
      text) tap_text "$a";;
      tap) adb shell input tap "${a%,*}" "${a#*,}";;
      back) adb shell input keyevent 4;;
      start) adb shell am force-stop com.nixeo.ritm; start 6;;
      swipe) adb shell input swipe 540 1800 540 700 300;;
      swipeup) adb shell input swipe 540 700 540 1800 300;;
      sleep) sleep "$(awk "BEGIN{print $a/1000}")";;
      shot) shot "$a";;
      *) echo "::warning::Неизвестный шаг: $line";;
    esac
    sleep 1
  done 3< tools/ci-steps.txt
  if same; then echo "::warning::Есть одинаковые снимки: проверьте шаги"; fi
else
  start 12; shot zapusk
fi
alive "после проверки"
echo "Приложение работает, падений нет"
