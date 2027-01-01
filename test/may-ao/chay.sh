#!/bin/bash
# Thử trên máy ảo từ con số không, máy nào có KVM cũng chạy được. GitHub gọi file này cho từng nhóm bài (.github/workflows/build.yml).
#   chay.sh chuan-bi [AutoKey.apk]   dựng máy ảo Android 9, ghép "xe giả" vào APK rồi cài, tải bộ nghe và giọng đọc, làm các câu nói thử
#   chay.sh <nhóm>...                chạy từng nhóm bài: tên nhóm ở cuối file
# Mọi thứ nằm trong $THU. Cần ANDROID_HOME, Java 17, Python 3 và pip.
cd "$(dirname "$0")/../.."; F=test/may-ao; THU=${THU:-${RUNNER_TEMP:-/tmp}/autokey-thu}; DO=$THU/do; APP=com.flyme.auto.keyserver
HE_THONG=/system/app/AutoKeyServer
export ANDROID_AVD_HOME=$THU/avd ANDROID_SERIAL=emulator-5554; ADB=$ANDROID_HOME/platform-tools/adb
xong_dex() { $ADB shell 'sleep 3; for i in $(seq 1 90); do [ -z "$(pidof dex2oat)" ] && break; sleep 1; done; sleep 5'; } # vừa cài xong thì Android còn biên dịch

chuan_bi() {
  set -e; mkdir -p "$THU/avd"; local sdk=$ANDROID_HOME/cmdline-tools/latest/bin anh="system-images;android-28;default;x86_64"
  yes 2>/dev/null | $sdk/sdkmanager --licenses >/dev/null || true
  $sdk/sdkmanager emulator platform-tools "platforms;android-34" "build-tools;34.0.0" "$anh" >/dev/null
  [ -w /dev/kvm ] || sudo chmod 666 /dev/kvm
  echo no | $sdk/avdmanager create avd -f -n thu -k "$anh" >/dev/null
  printf '%s\n' hw.ramSize=4096 hw.cpu.ncore=4 hw.lcd.density=160 hw.keyboard=no hw.mainKeys=no disk.dataPartition.size=6G >> "$THU/avd/thu.avd/config.ini"
  $ADB start-server 2>/dev/null # máy ảo lên cũng tự chạy adb, hai bên cùng khởi động một lúc là giành cổng nhau
  nohup "$ANDROID_HOME/emulator/emulator" -avd thu -port 5554 -skin 1920x1080 -writable-system -no-window -no-audio -no-boot-anim -no-snapshot \
    -gpu swiftshader_indirect > "$THU/may-ao.log" 2>&1 &

  [ -f keys/platform.p12 ] || bash tools/tao-khoa-platform.sh tai >/dev/null
  python3 - "$THU" <<'PY'
import hashlib, sys, urllib.request
from patch import BASE_SHA256, BASE_URL, VOICE_SHA256, VOICE_URL
for name, url, right in ("thu-vien.tar.bz2", VOICE_URL, VOICE_SHA256), ("goc.apk", BASE_URL, BASE_SHA256):
    file = urllib.request.urlretrieve(url, sys.argv[1] + "/" + name)[0]
    assert hashlib.sha256(open(file, "rb").read()).hexdigest() == right, name + " tải về không đúng"
PY
  VOICE_LIBS=$THU/thu-vien.tar.bz2 bash $F/build.sh "${1:-AutoKey.apk}" "$THU/gia-lap.apk" keys/platform.p12
  bash $F/app-nhac/build.sh "$THU/app-nhac" keys/platform.p12
  python3 -m venv "$THU/py"; "$THU/py/bin/pip" install -q numpy sherpa-onnx==1.12.26 pillow zxing-cpp; "$THU/py/bin/python3" $F/chuan-bi.py "$DO"

  echo "chờ máy ảo lên"; timeout 60 $ADB wait-for-device; cho_len
  for i in 1 2 3 4 5; do $ADB root && break; sleep 3; done; sleep 3; $ADB wait-for-device # vừa lên, có khi adb chưa kịp nối
  # Như trên xe: bản gốc nằm sẵn trong /system, AutoKey là bản cập nhật của nó. Cài như app thường thì Android để dữ liệu ở thư mục khác.
  $ADB remount; $ADB shell mkdir -p $HE_THONG; $ADB push -q "$THU/goc.apk" $HE_THONG/AutoKeyServer.apk
  $ADB shell "chmod 755 $HE_THONG; chmod 644 $HE_THONG/AutoKeyServer.apk; restorecon -R $HE_THONG; stop; setprop sys.boot_completed 0; start"; cho_len
  $ADB shell settings put global autokey_tu_cap_nhat 0 # đừng tự tải bộ nghe giữa lúc thử chuyện khác. Nhóm "cap-nhat" và "cai-xong" tự bật lại
  cai; for a in "$THU"/app-nhac/*.apk; do $ADB install -r "$a"; done
  $ADB shell dumpsys package $APP | grep -q "dataDir=/data/user_de/0/$APP" || { echo "AutoKey chưa phải app hệ thống"; exit 1; }
  xong_dex; echo "máy ảo sẵn sàng"
}

cho_len() {
  for i in $(seq 1 150); do [ "$(timeout 5 $ADB shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && return; sleep 2
    # Lâu lâu máy ảo lên rồi mà adb cứ đứng, không nối: mỗi phút cho adb làm lại từ đầu một lần.
    [ $((i % 30)) = 0 ] && { echo "adb chưa nối được, làm lại"; timeout 10 $ADB kill-server; timeout 10 $ADB start-server; }; done 2>/dev/null
  echo "máy ảo không lên"; tail "$THU/may-ao.log"; exit 1
}

cai() { $ADB install -r -d "$THU/gia-lap.apk" && $ADB shell am startservice -n $APP/.service.AutoKeyService >/dev/null; }

nhom() { # tên nhóm, có thể kèm phần muốn chạy: tro-chuyen:ngat:chen, ben:15
  local phan=$(cut -d: -f2- -s <<<"$1" | tr : ' ')
  case ${1%%:*} in
    nut) bash $F/kich-ban.sh;;
    noi) bash $F/kich-ban-giong-noi.sh "$DO/giong-noi" "$DO/tieng";;
    goi-ten) bash $F/kich-ban-goi-ten.sh "$DO/giong-noi" "$DO/tieng";;
    xe-loi) bash $F/kich-ban-xe-loi.sh "$DO/giong-noi" "$DO/tieng";;
    gemini) bash $F/kich-ban-gemini.sh "$DO/giong-noi" "$DO/tieng";;
    tro-chuyen) bash $F/kich-ban-tro-chuyen.sh "$DO/giong-noi" "$DO/tieng" "$DO/giong-doc" $phan;;
    nam-y) bash $F/kich-ban-nam-y.sh "$DO/giong-noi" "$DO/tieng" $phan;;
    cai-xong) bash $F/kich-ban-cai-xong.sh "$THU/gia-lap.apk" "$DO/tieng"; local ma=$?; $ADB shell settings put global autokey_tu_cap_nhat 0; return $ma;;
    dien-thoai) bash $F/kich-ban-dien-thoai.sh "$THU/py/bin/python3";;
    ben) bash $F/chay-ben.sh "${phan:-15}" "$DO/giong-noi" "$DO/tieng";;
    cap-nhat) bash $F/cap-nhat/build.sh "$THU/cap-nhat" keys/platform.p12 >/dev/null && bash $F/kich-ban-cap-nhat.sh "$THU/cap-nhat" "$DO/giong-noi"; local ma=$?; cai >/dev/null; return $ma;;
    soat) # máy ảo không có app nào người ta hay dùng trên xe, nên cài thêm một cái cho hộp chọn có hàng "Hay dùng"
      bash $F/app-nhac/build.sh "$THU/app-quen" keys/platform.p12 test.android.youtube && $ADB install -r "$THU/app-quen/test.android.youtube.apk" && bash $F/kich-ban-soat.sh
      local ma=$?; $ADB uninstall test.android.youtube; return $ma;;
    nhac | man-hinh | do-muot | may-len) bash $F/kich-ban-$1.sh;;
    *) echo "không có nhóm $1"; return 1;;
  esac
}

if [ "$1" = chuan-bi ]; then chuan_bi "$2"; exit; fi
hong=0
for n in "$@"; do
  echo "== $n"; $ADB shell "touch /data/local/tmp/moc; sleep 1"; ra=$THU/ket-qua-${n//:/-}.txt
  nhom "$n" 2>&1 | tee "$ra"; [ "${PIPESTATUS[0]}" = 0 ] || hong=1
  # AutoKey sập hay treo thì Android để lại vết, kể cả lúc không bài nào đang nhìn. Bài thử có hai chỗ cố tình làm sập: "kill -SEGV", và mô hình bị hỏng ruột.
  $ADB shell "cd /data/local/tmp; for f in \$(find /data/tombstones /data/system/dropbox -type f -newer moc 2>/dev/null); do
      (zcat \$f 2>/dev/null || cat \$f) > vet; grep -qE '>>> $APP|^Process: $APP' vet || continue
      grep -qE 'SIGSEGV.*SI_USER|protobuf parsing failed' vet && continue
      grep -q 'Unable to get package info for $APP; is package not installed' vet && continue # Android dựng tiến trình đúng lúc đang tráo file cũ lấy file mới, mã của app chưa chạy dòng nào; lát sau nó tự gọi lại
      echo \"HỎNG  AutoKey để lại vết sập: \$f\"; grep -m25 -E '^(signal|Abort|Process|Subject)|Exception|Error|^ +(#[0-9]+|at) ' vet; done; true" | tee -a "$ra" | grep . && hong=1
  [ -z "$GITHUB_STEP_SUMMARY" ] || { echo "**$n**: $(grep -c '^ĐẠT' "$ra") đạt, $(grep -c '^HỎNG' "$ra") hỏng"; echo; grep '^HỎNG' "$ra" | sed 's/^/- /'; } >> "$GITHUB_STEP_SUMMARY"
done
exit $hong
