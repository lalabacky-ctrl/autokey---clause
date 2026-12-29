#!/bin/bash
# Hai nhóm người dùng, và lúc xe trở chứng: kich-ban-tam-su.sh <thư mục mô hình> <thư mục tiếng nói>. Cài như kich-ban-giong-noi.sh.
ADB=$ANDROID_HOME/platform-tools/adb; APP=com.flyme.auto.keyserver; CL=com.anthropic.claude
NHA=/data/user_de/0/$APP/files; hong=0
K='cmd activity broadcast -a test.fakecar.KEY --ei prop 1090651392 --ei clicks 1 --ei hold 80 --ei gap 100'
dat() { if [ -z "$2" ]; then echo "ĐẠT   $1"; else echo "HỎNG  $1 | $2"; hong=$((hong + 1)); fi; }
$ADB shell "setprop ctl.stop goldfish-logcat; mkdir -p $NHA/giong-noi $NHA/tieng"; $ADB push -q "$1/." $NHA/giong-noi/ && $ADB push -q "$2/." $NHA/tieng/
$ADB shell "chown -R system:system $NHA/giong-noi $NHA/tieng; restorecon -R $NHA; settings put global autokey_voice_1 nghe_lenh; settings put global autokey_giong_noi xong
  for k in autokey_voice_2 autokey_voice_3 autokey_voice_giu test_noi test_xe autokey_claude_noi_luon; do settings delete global \$k; done" >/dev/null

cho() { $ADB shell "for i in \$(seq 1 ${2:-240}); do logcat -d -v raw | grep -qE '$1' && break; sleep 0.5; done"; } # chờ dòng nhật ký
noi() { $ADB shell "settings put global test_tieng $NHA/tieng/$1.wav; $K >/dev/null"; }
xet() { # tên, phải có (nhiều cái cách nhau bằng @, đúng thứ tự), không được có, app đang hiện
  local log=$($ADB logcat -d -v raw | grep -vE "Fatal signal.*\(cmd\)") loi="" cu=0 n; IFS=@ read -ra can <<<"$2"
  for c in "${can[@]}"; do n=$(grep -nE "$c" <<<"$log" | cut -d: -f1 | awk -v c=$cu '$1>c{print;exit}'); if [ -z "$n" ]; then loi+=" thiếu: $c"; else cu=$n; fi; done
  [ -n "$3" ] && grep -qE "$3" <<<"$log" && loi+=" không được có: $(grep -m1 -E "$3" <<<"$log")"
  grep -qE "FATAL EXCEPTION|Fatal signal|ANR in com.flyme" <<<"$log" && loi+=" sập: $(grep -m1 -A2 -E "FATAL EXCEPTION|Fatal signal|ANR in" <<<"$log" | tr '\n' ' ')"
  [ -n "$4" ] && { local o=$($ADB shell "dumpsys activity activities | grep mResumedActivity" 2>/dev/null | head -1); [[ $o == *"$4"* ]] || loi+=" đang ở: ${o##*u0 }"; }
  dat "$1" "$loi"
}
tam_su() { # mở Claude, đang nói chuyện. $1: kiểu Claude giả
  $ADB shell "am force-stop $CL; settings put global test_noi '${1:-thuong}'; settings delete global test_xe >/dev/null; logcat -c"; noi tam-su; cho "giu micro: true"; sleep 2; $ADB logcat -c; }
XE="gửi xe 0x15200510 vùng 5 = true"

nhom2() {
  tam_su; noi bat-may-lanh; cho "$XE"; cho "bat noi chuyen" 40; sleep 3
  xet "Đang tâm sự, “bật máy lạnh”: ngưng, làm, rồi nói tiếp" "tat noi chuyen@nghe: bật máy lạnh@$XE@bat noi chuyen" "giữ micro" $CL
  $ADB logcat -c; noi khong-phai-lenh; cho "Không rõ lệnh"; cho "bat noi chuyen" 40; sleep 2
  xet "Đang tâm sự, nghe không ra lệnh: vẫn nói tiếp" "tat noi chuyen@Không rõ lệnh@bat noi chuyen" "gửi xe" $CL
  $ADB logcat -c; noi mo-noc; cho "hỏi lại: Mở cửa sổ trời"; sleep 1; $ADB shell "$K >/dev/null"; cho "bat noi chuyen" 60; sleep 6
  xet "Đang tâm sự, mở cửa sổ trời rồi xác nhận: mở, rồi nói tiếp" "hỏi lại: Mở@gửi xe 0x13400bc0 vùng 65536 = 100@bat noi chuyen" "" $CL
  $ADB logcat -c; noi mo-noc; cho "hỏi lại: Mở cửa sổ trời"; cho "bat noi chuyen" 60; sleep 2
  xet "Đang tâm sự, không xác nhận cửa sổ trời: không mở, nói tiếp" "hỏi lại: Mở@bat noi chuyen" "gửi xe" $CL
  $ADB logcat -c; $ADB shell "am start -W -n test.youtube/test.nhac.Player >/dev/null 2>&1; cmd activity start-activity -W -a android.settings.SETTINGS >/dev/null 2>&1; sleep 2"; noi bat-may-lanh; cho "$XE"; sleep 5
  xet "Claude nói chuyện ngầm sau app khác: vẫn ra lệnh được, về lại app đang xem" "tat noi chuyen@$XE" "giữ micro" com.android.settings
  tam_su dong; noi bat-may-lanh; cho "$XE"; sleep 5
  xet "Nút kết thúc của Claude chỉ tên Close: vẫn ngưng được" "tat noi chuyen@$XE" "giữ micro" $CL
  tam_su mu; noi bat-may-lanh; cho "Claude đang giữ micro" 60; sleep 2
  xet "Không tìm ra nút kết thúc: báo rõ, không treo" "không ngưng được nói chuyện@Claude đang giữ micro" "gửi xe" $CL
  $ADB shell "am force-stop $CL; settings delete global test_noi; settings put global autokey_claude_noi_luon 0; logcat -c" >/dev/null; noi bat-may-lanh; cho "$XE"; sleep 2
  xet "Chọn không dùng Claude: ra lệnh bình thường, không đụng tới Claude" "$XE" "AppNoi|Claude"
  $ADB shell "settings delete global autokey_claude_noi_luon; logcat -c" >/dev/null
}
xe_loi() {
  $ADB shell "am force-stop $CL; settings put global test_xe tuchoi; logcat -c"; noi bat-may-lanh; cho "báo: "; sleep 1
  xet "Xe không cho: báo người lái, không sập" "báo: Xe không cho làm việc này@Xe không làm: " ""
  $ADB shell "settings put global test_xe khongco; logcat -c"; noi bat-may-lanh; cho "báo: "; sleep 1
  xet "Xe không có mục đó: báo rõ, không gửi gì" "báo: Xe này không bật tắt được điều hòa" "gửi xe"
  $ADB shell "settings put global test_xe im; logcat -c"; noi 24-do; cho "Xe: |báo: "; sleep 1
  xet "Xe nhận mà không làm: phải nói ra, không báo là xong" "báo: Xe chưa làm" "FATAL"
  $ADB shell "settings put global test_xe treo; cmd activity force-stop test.youtube; cmd activity broadcast -a test.fakecar.NHAC --ei state 1 >/dev/null; sleep 1; logcat -c"; noi bat-may-lanh; cho "app ghi 0x15200510"; $ADB shell "sleep 1; cmd activity broadcast -a test.fakecar.KEY --ei prop 1090650624 --ei clicks 1 --ei hold 80 >/dev/null"; cho "nhan lenh 10|nhan: bai ke" 16
  xet "Xe 30 giây mới trả lời: nút vô lăng vẫn chạy ngay" "nhan lenh 10|nhan: bai ke" "ANR"
  sleep 60; $ADB shell "settings delete global test_xe; logcat -c" >/dev/null; noi nong-qua; cho "Xe: nhiệt độ"; sleep 1
  xet "Xe hết treo: ra lệnh lại được" "Xe: nhiệt độ" ""
}
for p in ${@:3}; do $p; done; [ $# -lt 3 ] && { nhom2; xe_loi; }
$ADB shell "rm -r $NHA/tieng; am force-stop $CL; for k in test_tieng test_noi test_xe autokey_voice_1; do settings delete global \$k; done" >/dev/null
[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong tình huống hỏng."; exit 1; }
