#!/bin/bash
# Bấm loạn xạ và ra lệnh liên tục, xem có sập, treo, phình bộ nhớ không: chay-ben.sh <số phút> <thư mục mô hình> <thư mục tiếng nói>
ADB=$ANDROID_HOME/platform-tools/adb; APP=com.flyme.auto.keyserver; NHA=/data/user_de/0/$APP/files
SAP="Process: com.flyme.auto.keyserver|Fatal signal.*(keyserver|autokey)|ANR in com.flyme" # chỉ tính AutoKey: trên máy ảo mấy phần khác của Android lâu lâu cũng sập
$ADB shell "setprop ctl.stop goldfish-logcat; mkdir -p $NHA/giong-noi $NHA/tieng"; $ADB push -q "$2/." $NHA/giong-noi/; $ADB push -q "$3/." $NHA/tieng/
$ADB shell "chown -R system:system $NHA/giong-noi $NHA/tieng; restorecon -R $NHA; settings put global autokey_giong_noi xong; settings put global autokey_voice_1 nghe_lenh
  settings put global autokey_home_2 app:com.android.settings/com.android.settings.Settings; settings put global autokey_mode_3 cam360; logcat -G 16M; logcat -c"
bo_nho() { $ADB shell "dumpsys meminfo \$(pidof $APP)" 2>/dev/null | awk '/TOTAL/{print int($2/1024); exit}'; }
# Vừa cài xong thì Android còn biên dịch, xong lại tắt mở app một lần: chờ qua đoạn đó.
$ADB shell "for i in \$(seq 1 90); do [ -z \"\$(pidof dex2oat)\" ] && break; sleep 2; done; sleep 8"
dau=$($ADB shell pidof $APP); truoc=$(bo_nho); echo "bắt đầu $(date +%T), tiến trình phím $dau, $truoc MB"
tieng=($(ls "$3" | grep wav$)); nut=(1090719744 1090719232 1090651392 1090650624 1090651136 1090652160); lan=0; loi=0; het=$((SECONDS + $1 * 60))
while [ $SECONDS -lt $het ]; do
  lenh=""
  for i in $(seq 1 12); do lenh+="cmd activity broadcast -a test.fakecar.KEY --ei prop ${nut[RANDOM % 6]} --ei clicks $((RANDOM % 3 + 1)) --ei hold $((RANDOM % 5 ? 60 + RANDOM % 120 : 1500)) --ei gap $((60 + RANDOM % 200)) >/dev/null 2>&1; sleep 0.$((RANDOM % 9)); "; done
  $ADB shell "settings put global test_tieng $NHA/tieng/${tieng[RANDOM % ${#tieng[@]}]}; $lenh"; lan=$((lan + 12))
  if [ $((lan % 240)) = 0 ]; then
    xau=$($ADB logcat -d -v raw | grep -E "$SAP|lỗi khi làm lệnh" | sort | uniq -c)
    nay=$($ADB shell pidof $APP); echo "$(date +%T) $lan lượt bấm, tiến trình $nay, $(bo_nho) MB ${xau:+| $xau}"
    [ -n "$xau" ] && { loi=1; $ADB logcat -d -v time | grep -A25 -E "$SAP|lỗi khi làm lệnh" | head -60; }
    [ "$nay" = "$dau" ] || { echo "tiến trình phím đã chết và chạy lại"; loi=1; dau=$nay; }
    $ADB logcat -c
  fi
done
sleep 40; sau=$(bo_nho); echo "xong $lan lượt, bộ nhớ $truoc → $sau MB"
$ADB shell "rm -r $NHA/tieng; for k in test_tieng autokey_voice_1 autokey_home_2 autokey_mode_3; do settings delete global \$k; done" >/dev/null
[ $loi = 0 ] && [ "$sau" -lt $((truoc + 40)) ] && echo "Tất cả đều đạt." || { echo "có chỗ hỏng."; exit 1; }
