#!/bin/bash
# Lúc xe trở chứng và những chuyện oái oăm: kich-ban-xe-loi.sh <thư mục mô hình> <thư mục tiếng nói>. Cài như kich-ban-giong-noi.sh.
ADB=$ANDROID_HOME/platform-tools/adb; APP=com.flyme.auto.keyserver
NHA=/data/user_de/0/$APP/files; hong=0
K='cmd activity broadcast -a test.fakecar.KEY --ei prop 1090651392 --ei clicks 1 --ei hold 80 --ei gap 100'
dat() { if [ -z "$2" ]; then echo "ĐẠT   $1"; else echo "HỎNG  $1 | $2"; hong=$((hong + 1)); fi; }
$ADB shell "setprop ctl.stop goldfish-logcat; mkdir -p $NHA/giong-noi $NHA/tieng"; $ADB push -q "$1/." $NHA/giong-noi/ && $ADB push -q "$2/." $NHA/tieng/
$ADB shell "chown -R system:system $NHA/giong-noi $NHA/tieng; restorecon -R $NHA; settings put global autokey_voice_1 nghe_lenh; settings put global autokey_giong_noi xong
  for k in autokey_voice_2 autokey_voice_3 autokey_voice_giu  test_xe; do settings delete global \$k; done" >/dev/null

# "logcat -c" có khi xóa không hết (máy bận, có người đang đọc), nên mỗi bài ghi một mốc rồi chỉ xét từ mốc đó.
MOI="logcat -c; log -t AutoKeyThu ==moi=="
SAP="Process: com.flyme.auto.keyserver|Fatal signal.*(keyserver|autokey)|ANR in com.flyme" # chỉ tính AutoKey: trên máy ảo mấy phần khác của Android lâu lâu cũng sập
nk() { $ADB logcat -d -v ${1:-raw} | awk '/==moi==/{s="";next}{s=s $0 "\n"}END{printf "%s", s}'; }
cho() { $ADB shell "for i in \$(seq 1 ${2:-900}); do logcat -d -v raw | tac | sed '/==moi==/q' | grep -qE '$1' && break; sleep 0.5; done"; } # chờ dòng nhật ký
noi() { $ADB shell "settings put global test_tieng '$NHA/tieng/$1.wav|$NHA/tieng/im-lang.wav'; $K >/dev/null"; } # máy hỏi lại thì nghe im lặng
xet() { # tên, phải có (nhiều cái cách nhau bằng @, đúng thứ tự), không được có, app đang hiện
  local log=$(nk) loi="" cu=0 n; IFS=@ read -ra can <<<"$2"
  for c in "${can[@]}"; do n=$(grep -nE "$c" <<<"$log" | cut -d: -f1 | awk -v c=$cu '$1>c{print;exit}'); if [ -z "$n" ]; then loi+=" thiếu: $c"; else cu=$n; fi; done
  [ -n "$3" ] && grep -qE "$3" <<<"$log" && loi+=" không được có: $(grep -m1 -E "$3" <<<"$log")"
  grep -qE "$SAP" <<<"$log" && loi+=" sập: $(grep -m1 -A2 -E "$SAP" <<<"$log" | tr '\n' ' ')"
  [ -n "$4" ] && { local o=$($ADB shell "dumpsys activity activities | grep mResumedActivity" 2>/dev/null | head -1); [[ $o == *"$4"* ]] || loi+=" đang ở: ${o##*u0 }"; }
  dat "$1" "$loi"; [ -z "$loi" ] || grep -E "^(nghe:|thẻ giọng|hỏi lại|Xe:|báo:|không |Nút|gửi xe|đường nối)" <<<"$log" | tail -12 | sed 's/^/        /'
}
XE="gửi xe 0x15200510 vùng 5 = true"

xe_loi() {
  $ADB shell "settings put global test_xe tuchoi; $MOI"; noi bat-may-lanh; cho "báo: "; sleep 1
  xet "Xe không cho: báo người lái, không sập" "báo: Xe không cho làm việc này@Xe không cho làm việc này  ·  máy báo " ""
  $ADB shell "settings put global test_xe khongco; $MOI"; noi bat-may-lanh; cho "báo: "; sleep 1
  xet "Xe không có mục đó: báo rõ, không gửi gì" "báo: Xe này không bật tắt được điều hòa" "gửi xe"
  $ADB shell "settings put global test_xe im; $MOI"; noi 24-do; cho "Xe: |báo: "; sleep 1
  xet "Xe nhận mà không làm: phải nói ra, không báo là xong" "báo: Xe chưa làm" "FATAL"
  $ADB shell "settings put global test_xe rac; kill \$(pidof $APP); sleep 8; am startservice -n $APP/.service.AutoKeyService >/dev/null; sleep 5; $MOI"; noi nong-qua; cho "Xe: |báo: "; sleep 1
  xet "Xe báo nhiệt độ bậy: không đoán, không gửi gì, chỉ cách nói" "báo: Xe không báo đang mấy độ" "gửi xe 0x15600503"
  $ADB shell "$MOI"; noi 24-do; cho "Xe: |báo: "; sleep 1
  xet "...nói luôn số thì gửi đúng số đó" "gửi xe 0x15600503 vùng 1 = 24.0@Xe: nhiệt độ chỉnh 24°, xe không báo lại" "báo: "
  $ADB shell "$MOI"; noi nong-qua; cho "Xe: |báo: "; sleep 1
  xet "...rồi kêu nóng: giảm từ số vừa chỉnh" "gửi xe 0x15600503 vùng 1 = 23.0" "báo: "
  $ADB shell "settings put global test_xe treo; cmd activity force-stop test.youtube; cmd activity broadcast -a test.fakecar.NHAC --ei state 1 >/dev/null; sleep 1; $MOI"; noi bat-may-lanh; cho "app ghi 0x15200510"; $ADB shell "sleep 1; cmd activity broadcast -a test.fakecar.KEY --ei prop 1090650624 --ei clicks 1 --ei hold 80 >/dev/null"; cho "nhan lenh 10|nhan: bai ke" 16
  xet "Xe 30 giây mới trả lời: nút vô lăng vẫn chạy ngay" "nhan lenh 10|nhan: bai ke" "ANR"
  sleep 60; $ADB shell "settings delete global test_xe; $MOI" >/dev/null; noi nong-qua; cho "Xe: nhiệt độ"; sleep 1
  xet "Xe hết treo: ra lệnh lại được" "Xe: nhiệt độ" ""
}
xe_khac() { # xe đời khác: không cửa sổ trời, không ghế mát, điều hòa chia vùng kiểu khác, gió có 5 mức, nhiệt độ từ 18 tới 28
  $ADB shell "settings put global test_xe khac; $MOI" >/dev/null; noi bat-may-lanh; cho "Xe: |báo: "; sleep 1
  xet "Xe đời khác, điều hòa chung một vùng: vẫn bật đúng" "gửi xe 0x15200510 vùng 117 = true@Xe: điều hòa bật" "báo: "
  $ADB shell "$MOI"; noi lanh-nhat; cho "Xe: |báo: "; sleep 1
  xet "...đòi 16 độ mà xe chỉ xuống tới 18: để 18, báo đúng số" "gửi xe 0x15600503 vùng 49 = 18.0@Xe: nhiệt độ 18°" "báo: "
  $ADB shell "$MOI"; noi gio-chin; cho "Xe: |báo: "; sleep 1
  xet "...đòi gió mức 9 mà xe chỉ có 5 mức: để mức 5" "gửi xe 0x15400500 vùng 117 = 5@Xe: gió mức 5" "báo: "
  $ADB shell "$MOI"; noi suoi-ghe; cho "Xe: |báo: "; sleep 1
  xet "...không có ghế mát: nói rõ, không gửi gì" "báo: Xe này không có ghế mát" "gửi xe"
  $ADB shell "$MOI"; noi mo-noc; cho "hỏi lại: Mở"; $ADB shell "sleep 1; $K >/dev/null"; cho "Xe: |báo: " 60; sleep 1
  xet "...không có cửa sổ trời: nói rõ, không gửi gì" "báo: Xe này không có cửa sổ trời" "gửi xe"
  $ADB shell "$MOI"; noi nua-kinh; cho "hỏi lại: "; $ADB shell "sleep 1; $K >/dev/null"; cho "Xe: |báo: " 60; sleep 1
  xet "...kính thì vẫn hạ được" "gửi xe 0x13400bc0 vùng 16 = 30@Xe: kính lái 30%" "báo: "
  $ADB shell "settings delete global test_xe" >/dev/null
}
CAI="cmd activity start-activity -W -a android.settings.SETTINGS >/dev/null 2>&1; sleep 1"
khac() {
  $ADB shell "cmd activity force-stop test.youtube; settings put global test_xe dut; $CAI; $MOI"; noi 24-do; cho "Xe: |báo: "; sleep 1
  xet "Dịch vụ xe vừa chết: tự nối lại rồi làm" "đường nối vào xe đã đứt@Xe: nhiệt độ 24" "báo: "
  $ADB shell "settings delete global test_xe >/dev/null; $MOI"; noi dung-mo; cho "Không rõ lệnh"; sleep 2
  xet "“Đừng mở cửa sổ trời”: đứng yên" "Không rõ lệnh" "hỏi lại|gửi xe"
  $ADB shell "$MOI"; noi hai-viec; cho "hỏi lại: "; sleep 1; $ADB shell "$K >/dev/null"; cho "Xe: " 60; sleep 1
  xet "Hai việc một câu, có cửa sổ trời: hỏi một lần rồi làm cả hai" "hỏi lại: Đóng cửa sổ trời, bật điều hòa@gửi xe 0x13400bc0 vùng 65536 = 0@$XE@Xe: cửa sổ trời .*điều hòa bật" ""
  $ADB shell "$MOI"; noi mo-noc; cho "không ai trả lời"; $ADB shell "$K >/dev/null; sleep 3; $K >/dev/null; sleep 3"
  xet "Hết giờ hỏi rồi mới bấm: là nghe lệnh mới, không mở cửa sổ trời" "hỏi lại: Mở@không ai trả lời@bấm 1 lần" "gửi xe"
  $ADB shell "cmd activity start-service -n test.youtube/test.nhac.Player -a phat >/dev/null; sleep 2; $MOI"; noi 24-do; cho "Xe: nhiệt độ"; sleep 2
  xet "Đang nghe nhạc mà ra lệnh: làm được, nhạc không bị tắt hẳn" "Xe: nhiệt độ 24" "nhan: dung|FATAL"
  $ADB emu gsm call 5550100 >/dev/null; sleep 3; $ADB emu gsm accept 5550100 >/dev/null; sleep 2; $ADB shell "$MOI"; noi bat-may-lanh; sleep 6
  xet "Đang gọi điện: nút trò chuyện để xe xử lý, không nghe lệnh" "để xe xử lý .đang gọi điện" "gửi xe|nghe: |nghe_lenh"; $ADB emu gsm cancel 5550100 >/dev/null; sleep 2
  $ADB shell "$MOI; for v in 1 2; do cmd activity broadcast -a test.fakecar.KEY --ei prop 289408001 --ei clicks 1 --ei hold 100 >/dev/null; done; sleep 1; $CAI; settings put global autokey_home_giu cam360; cmd activity broadcast -a test.fakecar.KEY --ei prop 1090719232 --ei clicks 1 --ei hold 1000 >/dev/null; sleep 3"; noi youtube; cho "Giọng nói: "; sleep 3
  xet "Đang lùi nhìn camera 360, “mở YouTube”: không che màn hình" "camera 360 mo@báo: Đang lùi xe" "START u0 .*test.youtube" com.android.settings
  $ADB shell "$MOI"; noi 24-do; cho "Xe: |báo: "; sleep 1
  xet "Đang lùi xe vẫn chỉnh điều hòa được" "Xe: nhiệt độ 24" ""
  $ADB shell "for v in 1; do kill \$(pidof $APP); done; sleep 8; am startservice -n $APP/.service.AutoKeyService >/dev/null; sleep 5; $MOI"; noi nong-qua; cho "Xe: |báo: "; sleep 1
  xet "Phần phím vừa bị khởi động lại: ra lệnh được liền" "Xe: nhiệt độ" ""
}
oai() { # những chuyện oái oăm
  $ADB shell "$CAI; $MOI"; noi mo-noc; $ADB shell "timeout 100 logcat -T 1 -v raw | grep --line-buffered -m1 'hỏi lại: Mở' >/dev/null; $K >/dev/null"; sleep 9
  # máy ảo chậm nên cú bấm có khi tới sau cả giây: lúc đó là đồng ý thật, không chấm. Mốc là 1 giây, trừ hao đoạn đường tới phần giọng nói
  local tre=$(nk epoch | awk '/hỏi lại: Mở/{a=$1} /bấm 1 lần/{b=$1} END{printf "%d", (b-a)*1000}')
  if [ "$tre" -lt 750 ]; then xet "Vừa hiện câu hỏi ${tre} ms đã lỡ bấm: chưa mở cửa sổ trời" "hỏi lại: Mở@bấm sớm quá" "gửi xe"; else echo "BỎ QUA vừa hỏi đã lỡ bấm: máy ảo bấm trễ $tre ms"; fi
  $ADB shell "$MOI"; noi mo-noc; cho "hỏi lại: Mở"; $ADB shell "settings put global test_tieng $NHA/tieng/im-lang.wav; sleep 1; $K >/dev/null; $K >/dev/null; $K >/dev/null"; sleep 9 # cú bấm dư là nghe lệnh mới: cho nó nghe im lặng
  xet "Đồng ý rồi còn bấm dồn thêm: vẫn mở" "hỏi lại: Mở@gửi xe 0x13400bc0" ""
  [ "$(nk | grep -c 'gửi xe 0x13400bc0')" = 1 ] && dat "...mà chỉ gửi xe một lần" || dat "...mà chỉ gửi xe một lần" "gửi nhiều lần"
  $ADB shell "$MOI"; noi nua-kinh; cho "hỏi lại: "; $ADB shell "sleep 1; $K >/dev/null"; cho "Xe: " 60; sleep 1
  xet "Mở kính 30 phần trăm: hỏi rồi mở đúng chừng đó" "hỏi lại: @gửi xe 0x13400bc0 vùng 16 = 30@Xe: .*30%" ""
  $ADB shell "$MOI"; noi suoi-ghe; cho "Xe: |báo: "; sleep 1
  xet "“Mở ghế mát lên”: bật ghế mát" "gửi xe 0x15400513 vùng 1@Xe: ghế mát" "hỏi lại"
  $ADB shell "$MOI"; noi bat-may-lanh; $ADB shell "sleep 2; input keyevent SLEEP; sleep 5; input keyevent WAKEUP; wm dismiss-keyguard"; cho "Xe: |báo: |Không " 200; sleep 1
  xet "Tắt màn hình lúc đang nghe: không sập, không treo" "nghe_lenh" "ANR"
  $ADB shell "$MOI"; noi nong-qua; cho "Xe: |báo: "; sleep 1
  xet "Bật màn hình lại: ra lệnh được liền" "Xe: nhiệt độ" ""
  $ADB shell "mv $NHA/giong-noi $NHA/cat; kill \$(pidof $APP:autokey_noi); sleep 3; $MOI"; noi bat-may-lanh; sleep 12
  xet "Mất bộ nghe: tự tải lại, báo rõ, nút không hỏng" "thẻ giọng nói: Đang tải bộ nghe" "gửi xe"
  $ADB shell "rm -rf $NHA/giong-noi; mv $NHA/cat $NHA/giong-noi; settings put global autokey_giong_noi xong; $MOI"; noi bat-may-lanh; cho "$XE"; sleep 1
  xet "Có lại bộ nghe: chạy lại bình thường" "$XE" ""
  $ADB shell "settings delete global autokey_voice_1; $MOI"; noi bat-may-lanh; sleep 5
  xet "Bỏ gán nút: trả nút trò chuyện cho xe" "để xe xử lý" "gửi xe|nghe: "
  $ADB shell "settings put global autokey_voice_1 nghe_lenh"
}
hong_bo_nghe() {
  # bộ nghe đủ dung lượng mà ruột hỏng
  $ADB shell "cp -rp $NHA/giong-noi $NHA/cat; f=\$(ls $NHA/giong-noi/encoder*); n=\$(stat -c %s \$f); head -c \$n /dev/zero > \$f; kill \$(pidof $APP:autokey_noi); sleep 3"
  for i in 1 2 3; do $ADB shell "$MOI"; noi bat-may-lanh; sleep 25; done
  local l=$(nk | grep -m1 -E "Bộ nghe bị hỏng, đang tải lại|Đang tải bộ nghe"); [ -n "$l" ] && dat "Bộ nghe hỏng ruột: tự bỏ, tự tải lại" || dat "Bộ nghe hỏng ruột: tự bỏ, tự tải lại" "không báo"
  $ADB shell "$MOI; cmd activity broadcast -a test.fakecar.KEY --ei prop 1090650624 --ei clicks 1 --ei hold 80 >/dev/null; sleep 4"
  xet "Bộ nghe hỏng: nút khác vẫn chạy" "bài kế" ""
  $ADB shell "rm -rf $NHA/giong-noi; mv $NHA/cat $NHA/giong-noi; settings put global autokey_giong_noi xong; $MOI"; noi bat-may-lanh; cho "$XE"; sleep 1
  xet "Tải lại bộ nghe: chạy lại bình thường" "$XE" ""
}
for p in ${@:3}; do $p; done; [ $# -lt 3 ] && { xe_loi; xe_khac; khac; oai; hong_bo_nghe; }
$ADB shell "rm -r $NHA/tieng; for k in test_tieng  test_xe autokey_voice_1 autokey_home_giu; do settings delete global \$k; done" >/dev/null
[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong tình huống hỏng."; exit 1; }
