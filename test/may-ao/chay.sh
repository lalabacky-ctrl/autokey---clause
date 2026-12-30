#!/bin/bash
# Thử trên máy ảo từ con số không, máy nào có KVM cũng chạy được. GitHub gọi file này cho từng nhóm bài (.github/workflows/build.yml).
#   chay.sh chuan-bi [AutoKey.apk]   dựng máy ảo Android 9, ghép "xe giả" vào APK rồi cài, tải bộ nghe và giọng đọc, làm các câu nói thử
#   chay.sh <nhóm>...                chạy từng nhóm bài: tên nhóm ở cuối file
# Mọi thứ nằm trong $THU. Cần ANDROID_HOME, Java 17, Python 3 và pip.
cd "$(dirname "$0")/../.."; F=test/may-ao; THU=${THU:-${RUNNER_TEMP:-/tmp}/autokey-thu}; DO=$THU/do; APP=com.flyme.auto.keyserver
export ANDROID_AVD_HOME=$THU/avd ANDROID_SERIAL=emulator-5554; ADB=$ANDROID_HOME/platform-tools/adb
xong_dex() { $ADB shell 'sleep 3; for i in $(seq 1 90); do [ -z "$(pidof dex2oat)" ] && break; sleep 1; done; sleep 5'; } # vừa cài xong thì Android còn biên dịch

chuan_bi() {
  set -e; mkdir -p "$THU/avd"; local sdk=$ANDROID_HOME/cmdline-tools/latest/bin anh="system-images;android-28;default;x86_64"
  yes 2>/dev/null | $sdk/sdkmanager --licenses >/dev/null || true
  $sdk/sdkmanager emulator platform-tools "platforms;android-34" "build-tools;34.0.0" "$anh" >/dev/null
  [ -w /dev/kvm ] || sudo chmod 666 /dev/kvm
  echo no | $sdk/avdmanager create avd -f -n thu -k "$anh" >/dev/null
  printf '%s\n' hw.ramSize=4096 hw.cpu.ncore=4 hw.lcd.density=160 hw.keyboard=no hw.mainKeys=no disk.dataPartition.size=6G >> "$THU/avd/thu.avd/config.ini"
  nohup "$ANDROID_HOME/emulator/emulator" -avd thu -port 5554 -skin 1920x1080 -writable-system -no-window -no-audio -no-boot-anim -no-snapshot \
    -gpu swiftshader_indirect > "$THU/may-ao.log" 2>&1 &

  [ -f keys/platform.p12 ] || bash tools/tao-khoa-platform.sh tai >/dev/null
  python3 - "$THU/thu-vien.tar.bz2" <<'PY'
import hashlib, sys, urllib.request
from patch import VOICE_SHA256, VOICE_URL
urllib.request.urlretrieve(VOICE_URL, sys.argv[1])
assert hashlib.sha256(open(sys.argv[1], "rb").read()).hexdigest() == VOICE_SHA256, "thư viện nhận giọng tải về không đúng"
PY
  VOICE_LIBS=$THU/thu-vien.tar.bz2 bash $F/build.sh "${1:-AutoKey.apk}" "$THU/gia-lap.apk" keys/platform.p12
  bash $F/app-nhac/build.sh "$THU/app-nhac" keys/platform.p12
  python3 -m venv "$THU/py"; "$THU/py/bin/pip" install -q numpy sherpa-onnx==1.12.26; "$THU/py/bin/python3" $F/chuan-bi.py "$DO"

  echo "chờ máy ảo lên"; timeout 60 $ADB wait-for-device
  for i in $(seq 1 150); do [ "$(timeout 5 $ADB shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; [ $i = 150 ] && { tail "$THU/may-ao.log"; exit 1; }; sleep 2; done
  $ADB root; sleep 3; $ADB wait-for-device
  cai; for a in "$THU"/app-nhac/*.apk; do $ADB install -r "$a"; done; xong_dex; echo "máy ảo sẵn sàng"
}

cai() { $ADB install -r -d "$THU/gia-lap.apk" && $ADB shell am startservice -n $APP/.service.AutoKeyService >/dev/null; }

nhom() { # tên nhóm, có thể kèm phần muốn chạy: tro-chuyen:ngat:chen, ben:15
  local phan=$(cut -d: -f2- -s <<<"$1" | tr : ' ')
  case ${1%%:*} in
    nut) bash $F/kich-ban.sh;;
    noi) bash $F/kich-ban-giong-noi.sh "$DO/giong-noi" "$DO/tieng";;
    xe-loi) bash $F/kich-ban-xe-loi.sh "$DO/giong-noi" "$DO/tieng";;
    gemini) bash $F/kich-ban-gemini.sh "$DO/giong-noi" "$DO/tieng";;
    tro-chuyen) bash $F/kich-ban-tro-chuyen.sh "$DO/giong-noi" "$DO/tieng" "$DO/giong-doc" $phan;;
    ben) bash $F/chay-ben.sh "${phan:-15}" "$DO/giong-noi" "$DO/tieng";;
    cap-nhat) bash $F/cap-nhat/build.sh "$THU/cap-nhat" keys/platform.p12 >/dev/null && bash $F/kich-ban-cap-nhat.sh "$THU/cap-nhat"; local ma=$?; cai >/dev/null; return $ma;;
    nhac | man-hinh | may-len) bash $F/kich-ban-$1.sh;;
    *) echo "không có nhóm $1"; return 1;;
  esac
}

if [ "$1" = chuan-bi ]; then chuan_bi "$2"; exit; fi
hong=0
for n in "$@"; do
  echo "== $n"; $ADB shell "touch /data/local/tmp/moc; sleep 1"; ra=$THU/ket-qua-${n//:/-}.txt
  nhom "$n" 2>&1 | tee "$ra"; [ "${PIPESTATUS[0]}" = 0 ] || hong=1
  # AutoKey sập hay treo thì Android để lại vết, kể cả lúc không bài nào đang nhìn.
  $ADB shell "for f in \$(find /data/tombstones /data/system/dropbox -type f -newer /data/local/tmp/moc 2>/dev/null); do
      (zcat \$f 2>/dev/null || cat \$f) | grep -qE '>>> $APP|^Process: $APP' && echo \"HỎNG  AutoKey để lại vết sập: \$f\"; done; true" | tee -a "$ra" | grep . && hong=1
  [ -z "$GITHUB_STEP_SUMMARY" ] || { echo "**$n**: $(grep -c '^ĐẠT' "$ra") đạt, $(grep -c '^HỎNG' "$ra") hỏng"; echo; grep '^HỎNG' "$ra" | sed 's/^/- /'; } >> "$GITHUB_STEP_SUMMARY"
done
exit $hong
