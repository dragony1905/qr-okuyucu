#!/bin/bash
# Emülatörde QR Okuyucu'yu kurar, her ekranı açar, yazı alanlarına yazar, kod oluşturup resimden geri okur;
# ekran görüntüsü, kontrol sonuçları ve çökme kaydı toplar.
set -u
OUT=smoke-out; mkdir -p $OUT
P=com.dragony.qrokuyucu
adb root || true; sleep 4; adb wait-for-device
adb install -r -g app/build/outputs/apk/debug/app-debug.apk 2>&1 | tee $OUT/install.txt
adb logcat -c
: > $OUT/checks.txt

dump() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml $OUT/ui.xml >/dev/null 2>&1
}

# Yazıya (text / content-desc) ya da id'ye (id:xyz) dokunur
tap() {
  dump
  local b
  b=$(python3 - "$1" <<'PY'
import re,sys
t=open('smoke-out/ui.xml',encoding='utf-8').read()
q=sys.argv[1]
nodes=[m.group(0) for m in re.finditer(r'<node [^>]*>',t)]
def ok(n):
    if q.startswith('id:'): return f'resource-id="com.dragony.qrokuyucu:id/{q[3:]}"' in n
    return f'text="{q}"' in n or f'content-desc="{q}"' in n
hits=[n for n in nodes if ok(n)]
hits.sort(key=lambda n: 0 if 'clickable="true"' in n else 1)
if hits:
    b=re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',hits[0])
    x1,y1,x2,y2=map(int,b.groups()); print((x1+x2)//2,(y1+y2)//2)
PY
)
  echo "tap '$1' -> ${b:-YOK}" | tee -a $OUT/steps.txt
  [ -n "$b" ] && adb shell input tap $b
  sleep 2
}

# Ekranda (text içinde) aranan yazı var mı
check() {
  dump
  if python3 - "$1" "$2" <<'PY'
import re,sys
t=open('smoke-out/ui.xml',encoding='utf-8').read()
q=sys.argv[2]
sys.exit(0 if re.search(r'text="[^"]*'+re.escape(q)+r'[^"]*"',t) else 1)
PY
  then echo "GECTI  $1 ($2)" | tee -a $OUT/checks.txt
  else echo "KALDI  $1 ($2)" | tee -a $OUT/checks.txt; fi
}

shot() { sleep 1; adb exec-out screencap -p > $OUT/$1.png; }
clear_field() { adb shell input keyevent KEYCODE_MOVE_END; for i in $(seq 1 26); do adb shell input keyevent 67; done; }


# Klavye açıksa geri tuşuyla kapatır
hide_kb() {
  if adb shell dumpsys input_method | grep -q "mInputShown=true"; then adb shell input keyevent 4; sleep 1; fi
}

# Öğe ekranın güvenli bölgesine (alttaki menünün üstüne) gelene kadar kaydırıp dokunur
stap() {
  hide_kb
  for i in 1 2 3 4 5 6 7 8; do
    dump
    local y
    y=$(python3 - "$1" <<'PY2'
import re,sys
t=open('smoke-out/ui.xml',encoding='utf-8').read()
q=sys.argv[1][3:]
m=re.search(r'<node [^>]*resource-id="com.dragony.qrokuyucu:id/'+re.escape(q)+r'"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',t)
print((int(m.group(2))+int(m.group(4)))//2 if m else -1)
PY2
)
    if [ "$y" -gt 320 ] && [ "$y" -lt 1850 ]; then tap "$1"; return; fi
    if [ "$y" -ge 0 ] && [ "$y" -le 320 ]; then adb shell input swipe 540 900 540 1500 400; else adb shell input swipe 540 1600 540 900 400; fi
    sleep 1
  done
  echo "stap '$1' -> YOK" | tee -a $OUT/steps.txt
}

media_id() {
  adb shell content query --uri content://media/external/images/media --projection _id:_display_name 2>/dev/null \
    | grep -i "QR" | sed -n 's/.*_id=\([0-9]*\).*/\1/p' | sort -n | tail -1
}

adb shell monkey -p $P -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 9
shot 01-scan-camera

# 1) Oluştur > Link, galeriye kaydet
tap "Create"; shot 02-create
tap "Link"; tap "id:cr_url"; adb shell input text "https://example.com/qr-test"; sleep 2
check "link alanina yazma" "example.com/qr-test"
hide_kb; sleep 1; shot 03-create-link
stap "id:cr_save"; sleep 3; shot 04-saved
MID=$(media_id); echo "media id: ${MID:-YOK}" | tee -a $OUT/steps.txt
if [ -n "$MID" ]; then echo "GECTI  galeriye kaydet" | tee -a $OUT/checks.txt; else echo "KALDI  galeriye kaydet" | tee -a $OUT/checks.txt; fi

# 2) Kaydedilen resmi Paylaş ile uygulamaya gönder: resimden okuma + sonuç ekranı
if [ -n "$MID" ]; then
  adb shell am start -a android.intent.action.SEND -t image/png --eu android.intent.extra.STREAM content://media/external/images/media/$MID --grant-read-uri-permission -n $P/.ui.MainActivity >/dev/null 2>&1
  sleep 6; shot 05-result-from-image
  check "resimden okunan link" "example.com"
  dump; if grep -q "id/rs_open" $OUT/ui.xml; then echo "GECTI  link acma dugmesi var (otomatik acilmadi)" | tee -a $OUT/checks.txt; else echo "KALDI  link acma dugmesi" | tee -a $OUT/checks.txt; fi
  adb shell input swipe 540 1700 540 600 300; shot 05b-result-scrolled
  adb shell input keyevent 4; sleep 2
fi

# 3) Metin ve Wi-Fi oluştur, geçmişe ekle
tap "Create"; for i in 1 2 3; do adb shell input swipe 540 700 540 1700 300; done; tap "Text"; tap "id:cr_text"; adb shell input text "Merhaba%sdunya"; sleep 2
check "metin alanina yazma" "Merhaba dunya"
hide_kb; stap "id:cr_add_history"
for i in 1 2 3; do adb shell input swipe 540 700 540 1700 300; done; tap "Wi-Fi"; tap "id:cr_wifi_ssid"; adb shell input text "EvAgi"; sleep 1
check "wifi ad alanina yazma" "EvAgi"
hide_kb; sleep 1; tap "id:cr_wifi_pass"; adb shell input text "sifre12345"; sleep 2
hide_kb; shot 06-create-wifi
stap "id:cr_add_history"

# 4) Geçmiş: liste, arama, kayda dokunma
hide_kb; tap "History"; sleep 2; shot 07-history
check "gecmiste wifi" "EvAgi"
tap "id:hs_search"; adb shell input text "Merhaba"; sleep 2
check "gecmis aramasi" "Merhaba"
shot 08-history-search
hide_kb; tap "id:hs_search"; clear_field; hide_kb; sleep 1
tap "EvAgi"; sleep 3; shot 09-result-wifi
check "wifi sonuc ekrani" "EvAgi"
adb shell input swipe 540 1700 540 600 300; shot 09b-result-wifi-scrolled
adb shell input keyevent 4; sleep 2

# 5) Ayarlar
adb shell am start -W -n $P/.ui.SettingsActivity >/dev/null 2>&1; sleep 4; shot 10-settings
adb shell input swipe 540 1700 540 500 300; shot 10b-settings
adb shell input swipe 540 1700 540 500 300; shot 10c-settings
adb shell input keyevent 4; sleep 2

# 6) Kamera izni yokken Tara ekranı ve izin isteği
adb shell am force-stop $P; adb shell pm revoke $P android.permission.CAMERA >/dev/null 2>&1 || true
adb shell monkey -p $P -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 6
tap "Scan"; sleep 2; shot 11-scan-start
dump; if grep -q "id/sc_start" $OUT/ui.xml; then echo "GECTI  izinsiz baslangic ekrani" | tee -a $OUT/checks.txt; else echo "KALDI  izinsiz baslangic ekrani" | tee -a $OUT/checks.txt; fi
tap "id:sc_start"; sleep 3; shot 12-permission-dialog
adb shell input keyevent 4; sleep 2

# 7) Türkçe ve koyu görünüm
adb shell pm grant $P android.permission.CAMERA >/dev/null 2>&1 || true
adb shell "cmd locale set-app-locales $P --locales tr" >/dev/null 2>&1 || true
adb shell cmd uimode night yes >/dev/null 2>&1 || true
adb shell am force-stop $P; sleep 1
adb shell monkey -p $P -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 8
tap "Tara"; sleep 3; shot 13-tr-dark-scan
tap "Oluştur"; shot 14-tr-dark-create
check "turkce sekmeler" "Oluştur"
tap "Geçmiş"; shot 15-tr-dark-history
tap "EvAgi"; sleep 3; shot 16-tr-dark-result
adb shell input keyevent 4; sleep 1
adb shell am force-stop $P

adb logcat -d -b crash > $OUT/crash.txt
adb logcat -d '*:E' > $OUT/errors.txt
echo "--- checks ---"; cat $OUT/checks.txt
echo "--- crash buffer ---"; head -150 $OUT/crash.txt
grep -E "AndroidRuntime|FATAL|$P" $OUT/errors.txt | head -80
rm -f $OUT/ui.xml
