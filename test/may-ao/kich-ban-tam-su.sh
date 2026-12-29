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
CAI="cmd activity start-activity -W -a android.settings.SETTINGS >/dev/null 2>&1; sleep 1"
khac() {
  $ADB shell "am force-stop $CL; cmd activity force-stop test.youtube; settings put global test_xe dut; $CAI; logcat -c"; noi 24-do; cho "Xe: |báo: "; sleep 1
  xet "Dịch vụ xe vừa chết: tự nối lại rồi làm" "đường nối vào xe đã đứt@Xe: nhiệt độ 24" "báo: "
  $ADB shell "settings delete global test_xe >/dev/null; logcat -c"; noi dung-mo; cho "Không rõ lệnh"; sleep 2
  xet "“Đừng mở cửa sổ trời”: đứng yên" "Không rõ lệnh" "hỏi lại|gửi xe"
  $ADB logcat -c; noi hai-viec; cho "hỏi lại: "; sleep 1; $ADB shell "$K >/dev/null"; cho "Xe: " 60; sleep 1
  xet "Hai việc một câu, có cửa sổ trời: hỏi một lần rồi làm cả hai" "hỏi lại: Đóng cửa sổ trời, Bật điều hòa@gửi xe 0x13400bc0 vùng 65536 = 0@$XE@Xe: cửa sổ trời .*điều hòa bật" ""
  $ADB logcat -c; noi mo-noc; cho "hỏi lại: Mở cửa sổ trời"; $ADB shell "sleep 8; settings put global test_tieng $NHA/tieng/im-lang.wav; $K >/dev/null; sleep 3; $K >/dev/null; sleep 3"
  xet "Hết giờ hỏi rồi mới bấm: là nghe lệnh mới, không mở cửa sổ trời" "hỏi lại: Mở" "gửi xe"
  $ADB shell "cmd activity start-service -n test.youtube/test.nhac.Player -a phat >/dev/null; sleep 2; logcat -c"; noi 24-do; cho "Xe: nhiệt độ"; sleep 2
  xet "Đang nghe nhạc mà ra lệnh: làm được, nhạc không bị tắt hẳn" "Xe: nhiệt độ 24" "nhan: dung|FATAL"
  $ADB emu gsm call 5550100 >/dev/null; sleep 3; $ADB emu gsm accept 5550100 >/dev/null; sleep 2; $ADB logcat -c; noi bat-may-lanh; sleep 6
  xet "Đang gọi điện: nút trò chuyện để xe xử lý, không nghe lệnh" "để xe xử lý .đang gọi điện" "gửi xe|nghe: |nghe_lenh"; $ADB emu gsm cancel 5550100 >/dev/null; sleep 2
  $ADB shell "logcat -c; for v in 1 2; do cmd activity broadcast -a test.fakecar.KEY --ei prop 289408001 --ei clicks 1 --ei hold 100 >/dev/null; done; sleep 1; $CAI; settings put global autokey_home_giu cam360; cmd activity broadcast -a test.fakecar.KEY --ei prop 1090719232 --ei clicks 1 --ei hold 1000 >/dev/null; sleep 3"; noi youtube; cho "Giọng nói: "; sleep 3
  xet "Đang lùi nhìn camera 360, “mở YouTube”: không che màn hình" "camera 360 mo@báo: Đang lùi xe" "START u0 .*test.youtube" com.android.settings
  $ADB logcat -c; noi 24-do; cho "Xe: |báo: "; sleep 1
  xet "Đang lùi xe vẫn chỉnh điều hòa được" "Xe: nhiệt độ 24" ""
  $ADB shell "for v in 1; do kill \$(pidof $APP); done; sleep 8; am startservice -n $APP/.service.AutoKeyService >/dev/null; sleep 5; logcat -c"; noi nong-qua; cho "Xe: |báo: "; sleep 1
  xet "Phần phím vừa bị khởi động lại: ra lệnh được liền" "Xe: nhiệt độ" ""
}
oai() { # những chuyện oái oăm
  tam_su; noi youtube; cho "Giọng nói: "; sleep 8
  xet "Đang tâm sự, “mở YouTube”: qua YouTube luôn, không bị kéo về Claude" "tat noi chuyen@nghe: .*Giọng nói: |Giọng nói: Mở" "bat noi chuyen" test.youtube
  tam_su; noi bat-may-lanh; cho "tat noi chuyen"; $ADB shell "am force-stop $CL"; cho "$XE"; sleep 6
  xet "Claude bị tắt giữa lúc mượn micro: lệnh xe vẫn làm" "tat noi chuyen@$XE" ""
  $ADB shell "am force-stop $CL; $CAI; logcat -c"; noi mo-noc; $ADB shell "timeout 100 logcat -v raw | grep --line-buffered -m1 'hỏi lại: Mở' >/dev/null; $K >/dev/null"; sleep 9
  # máy ảo chậm nên cú bấm có khi tới sau cả giây: lúc đó là đồng ý thật, không chấm. Mốc là 1 giây, trừ hao đoạn đường tới phần giọng nói
  local tre=$($ADB logcat -d -v epoch | awk '/hỏi lại: Mở/{a=$1} /bấm 1 lần/{b=$1} END{printf "%d", (b-a)*1000}')
  if [ "$tre" -lt 750 ]; then xet "Vừa hiện câu hỏi ${tre} ms đã lỡ bấm: chưa mở cửa sổ trời" "hỏi lại: Mở@bấm sớm quá" "gửi xe"; else echo "BỎ QUA vừa hỏi đã lỡ bấm: máy ảo bấm trễ $tre ms"; fi
  $ADB logcat -c; noi mo-noc; cho "hỏi lại: Mở"; $ADB shell "sleep 1; $K >/dev/null; $K >/dev/null; $K >/dev/null"; sleep 9
  xet "Đồng ý rồi còn bấm dồn thêm: vẫn mở" "hỏi lại: Mở@gửi xe 0x13400bc0" ""
  [ "$($ADB logcat -d -v raw | grep -c 'gửi xe 0x13400bc0')" = 1 ] && dat "...mà chỉ gửi xe một lần" || dat "...mà chỉ gửi xe một lần" "gửi nhiều lần"
  $ADB logcat -c; noi nua-kinh; cho "hỏi lại: "; $ADB shell "sleep 1; $K >/dev/null"; cho "Xe: " 60; sleep 1
  xet "Mở kính 30 phần trăm: hỏi rồi mở đúng chừng đó" "hỏi lại: @gửi xe 0x13400bc0 vùng 16 = 30@Xe: .*30%" ""
  $ADB logcat -c; noi suoi-ghe; cho "Xe: |báo: "; sleep 1
  xet "“Mở ghế mát lên”: bật ghế mát" "gửi xe 0x15400513 vùng 1@Xe: ghế mát" "hỏi lại"
  $ADB logcat -c; noi bat-may-lanh; $ADB shell "sleep 2; input keyevent SLEEP; sleep 5; input keyevent WAKEUP; wm dismiss-keyguard"; cho "Xe: |báo: |Không " 200; sleep 1
  xet "Tắt màn hình lúc đang nghe: không sập, không treo" "nghe_lenh" "ANR"
  $ADB logcat -c; noi nong-qua; cho "Xe: |báo: "; sleep 1
  xet "Bật màn hình lại: ra lệnh được liền" "Xe: nhiệt độ" ""
  $ADB shell "mv $NHA/giong-noi $NHA/cat; kill \$(pidof $APP:autokey_noi); sleep 3; logcat -c"; noi bat-may-lanh; sleep 12
  xet "Mất bộ nghe: báo rõ, nút không hỏng" "thẻ giọng nói: Chưa tải giọng nói" "gửi xe"
  $ADB shell "rm -rf $NHA/giong-noi; mv $NHA/cat $NHA/giong-noi; settings put global autokey_giong_noi xong; logcat -c"; noi bat-may-lanh; cho "$XE"; sleep 1
  xet "Có lại bộ nghe: chạy lại bình thường" "$XE" ""
  $ADB shell "settings delete global autokey_voice_1; logcat -c"; noi bat-may-lanh; sleep 5
  xet "Bỏ gán nút: trả nút trò chuyện cho xe" "để xe xử lý" "gửi xe|nghe: "
  $ADB shell "settings put global autokey_voice_1 nghe_lenh"
}
doi_y() {
  tam_su; noi bat-may-lanh; cho "nghe_lenh"; cho "tat noi chuyen"; $ADB shell "sleep 1.5; $K >/dev/null"; cho "bat noi chuyen" 60; sleep 2
  xet "Đang tâm sự, bấm ra lệnh rồi đổi ý bấm thôi: vào nói chuyện tiếp" "tat noi chuyen@bat noi chuyen" "gửi xe" $CL
  $ADB logcat -c; noi im-lang; cho "Không nghe thấy gì|Không rõ lệnh"; cho "bat noi chuyen" 60; sleep 2
  xet "Đang tâm sự, bấm rồi im: báo không nghe thấy, nói chuyện tiếp" "tat noi chuyen@Không nghe thấy gì|Không rõ lệnh@bat noi chuyen" "gửi xe" $CL
  for i in 1 2 3; do $ADB logcat -c; noi nong-qua; cho "Xe: nhiệt độ"; cho "bat noi chuyen" 60; sleep 2; done
  xet "Đang tâm sự, ra lệnh ba lần liền: lần nào cũng nói tiếp được" "tat noi chuyen@Giọng nói: Giảm 1 độ@bat noi chuyen" "" $CL
  $ADB shell "am force-stop $CL; pm disable-user --user 0 $CL >/dev/null; $CAI; logcat -c"; noi tam-su; cho "Giọng nói: |Không rõ lệnh"; sleep 2
  xet "Xe không có Claude mà nói “tâm sự”: báo không rõ, không sập" "Không rõ lệnh" "START u0"
  $ADB logcat -c; noi bat-may-lanh; cho "$XE"; sleep 1
  xet "Xe không có Claude: lệnh xe vẫn chạy" "$XE" ""
  $ADB shell "pm enable $CL >/dev/null"
  # bộ nghe đủ dung lượng mà ruột hỏng
  $ADB shell "cp -rp $NHA/giong-noi $NHA/cat; f=\$(ls $NHA/giong-noi/encoder*); n=\$(stat -c %s \$f); head -c \$n /dev/zero > \$f; kill \$(pidof $APP:autokey_noi); sleep 3"
  for i in 1 2 3; do $ADB shell logcat -c; noi bat-may-lanh; sleep 25; done
  local l=$($ADB logcat -d -v raw | grep -m1 -E "Bộ nghe bị hỏng|Chưa tải giọng nói"); [ -n "$l" ] && dat "Bộ nghe hỏng ruột: tự bỏ, báo người lái tải lại" || dat "Bộ nghe hỏng ruột: tự bỏ, báo người lái tải lại" "không báo"
  $ADB shell "logcat -c; cmd activity broadcast -a test.fakecar.KEY --ei prop 1090650624 --ei clicks 1 --ei hold 80 >/dev/null; sleep 4"
  xet "Bộ nghe hỏng: nút khác vẫn chạy" "bài kế" ""
  $ADB shell "rm -rf $NHA/giong-noi; mv $NHA/cat $NHA/giong-noi; settings put global autokey_giong_noi xong; logcat -c"; noi bat-may-lanh; cho "$XE"; sleep 1
  xet "Tải lại bộ nghe: chạy lại bình thường" "$XE" ""
}
for p in ${@:3}; do $p; done; [ $# -lt 3 ] && { nhom2; xe_loi; khac; oai; doi_y; }
$ADB shell "rm -r $NHA/tieng; am force-stop $CL; for k in test_tieng test_noi test_xe autokey_voice_1 autokey_home_giu; do settings delete global \$k; done" >/dev/null
[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong tình huống hỏng."; exit 1; }
