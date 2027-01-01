#!/bin/bash
# Thử ra lệnh giọng nói trên máy ảo đã cài bản giả lập (dựng kèm VOICE_LIBS) và app giả của app-nhac/build.sh:
# kich-ban-giong-noi.sh <thư mục mô hình> <thư mục tiếng nói>
# App YouTube giả có icon tên "Icon một" nên nhật ký ghi tên đó.
# Thư mục mô hình có đủ 4 file mà Voice.java tải. Thư mục tiếng nói có các file WAV 16 kHz, một kênh, 16 bit, tên như bên dưới.
ADB=$ANDROID_HOME/platform-tools/adb
APP=com.flyme.auto.keyserver
NHA=/data/user_de/0/$APP/files
NOI=1090651392
hong=0
# "logcat -c" có khi xóa không hết (máy bận, có người đang đọc), nên mỗi bài ghi một mốc rồi chỉ xét từ mốc đó.
MOI="logcat -c; log -t AutoKeyThu ==moi=="
SAP="Process: com.flyme.auto.keyserver|Fatal signal.*(keyserver|autokey)|ANR in com.flyme" # chỉ tính AutoKey: trên máy ảo mấy phần khác của Android lâu lâu cũng sập
nk() { $ADB logcat -d -v ${1:-raw} | awk '/==moi==/{s="";next}{s=s $0 "\n"}END{printf "%s", s}'; }
SAU="tac | sed '/==moi==/q'"
dat() { if [ -z "$2" ]; then echo "ĐẠT   $1"; else echo "HỎNG  $1 | $2"; hong=$((hong + 1)); fi; }

$ADB shell "mkdir -p $NHA/giong-noi $NHA/tieng" && $ADB push -q "$1/." $NHA/giong-noi/ && $ADB push -q "$2/." $NHA/tieng/
$ADB shell "chown -R system:system $NHA/giong-noi $NHA/tieng; restorecon -R $NHA
  settings put global autokey_voice_1 nghe_lenh; settings put global autokey_giong_noi xong
  settings delete global autokey_voice_2; settings delete global autokey_voice_3; settings delete global autokey_voice_giu" >/dev/null

noi() { # tên, file tiếng, app phải hiện (rỗng là không xét), chuỗi phải có trong nhật ký, chuỗi không được có
  # Máy ảo không có tăng tốc phần cứng thì hiểu một câu mất cả phút, nên chờ tới khi có kết quả.
  $ADB shell "settings put global test_tieng $NHA/tieng/$2.wav; $TRUOC
    $MOI; cmd activity broadcast -a test.fakecar.KEY --ei prop $NOI --ei clicks 1 --ei hold 80 --ei gap 100 >/dev/null
    for i in \$(seq 1 ${CHO:-100}); do logcat -d -v brief | $SAU | grep -q 'Giọng nói:' && break; sleep 1; done; sleep 4
    for i in \$(seq 1 20); do logcat -d -v brief | $SAU | grep -qE '$4' && break; sleep 1; done"
  local o log loi=""
  o=$($ADB shell dumpsys activity activities | grep -m1 mResumedActivity)
  log=$(nk brief)
  [[ $o == *"$3"* ]] || loi+=" đang ở: ${o##*u0 }"
  grep -qE "$4" <<<"$log" || loi+=" thiếu: $4, nghe: $(grep -m1 -oE 'nghe: .*' <<<"$log")"
  [ -n "$5" ] && grep -qE "$5" <<<"$log" && loi+=" không được có: $5"
  grep -qE "$SAP" <<<"$log" && loi+=" sập: $(grep -m1 -E "$SAP" <<<"$log")"
  dat "$1" "$loi"
}
CAI="cmd activity start-activity -W -a android.settings.SETTINGS >/dev/null 2>&1; sleep 1"

TRUOC=$CAI
noi "“mở YouTube”: app hiện lên" youtube test.youtube "Giọng nói: Mở Icon một"
TRUOC=""
noi "Nói “mở YouTube” lúc đang ở YouTube: vẫn ở đó" youtube test.youtube "Giọng nói: Mở Icon một"
noi "“về màn hình chính”" man-hinh-chinh auncher "Về màn hình chính"
TRUOC=$CAI
noi "“mở camera”" mo-camera "" "Mở camera 360.*" 
noi "“tắt camera”" tat-camera "" "Tắt camera 360"
noi "“bài tiếp theo”: bấm giùm nút bài kế" bai-ke "" "Nút bài kế"
$ADB shell "settings put global test_bai FN7ALfpGxiI; cmd activity force-stop test.youtube"
noi "“mở bài lạc trôi”: YouTube mở đúng video, vào là phát" mo-bai test.youtube/test.nhac.Video "test.youtube mo video: vnd.youtube:FN7ALfpGxiI" "Không mở được"
$ADB shell "cmd activity force-stop test.youtube"
noi "“mở nhạc” mà không có gì phát dở: YouTube tự có nhạc" mo-nhac test.youtube/test.nhac.Video "test.youtube mo video: vnd.youtube:FN7ALfpGxiI"
$ADB shell "input keyevent HOME; sleep 1; cmd activity start-service -n test.youtube/test.nhac.Player -a dung >/dev/null; sleep 1"
noi "“mở nhạc” mà app nhạc đang dừng: phát tiếp, không đổi bài" mo-nhac com.android.settings "test.youtube nhan: phat" "mo video"
$ADB shell "cmd activity force-stop test.youtube; settings delete global test_bai" >/dev/null
noi "“tăng âm lượng”" tang-am-luong "" "Tăng âm lượng"
noi "“bật máy lạnh”: bật điều hòa và máy nén" bat-may-lanh "" "Xe: điều hòa bật"
noi "“hai mươi bốn độ”" 24-do "" "Xe: nhiệt độ 24°"
noi "“nóng quá”: giảm 1 độ" nong-qua "" "Xe: nhiệt độ 23°"
noi "“mở ghế mát lên”" suoi-ghe "" "Xe: ghế mát mức 2"
noi "“đừng mở cửa sổ trời”: không hỏi, không mở" dung-mo "" "Không rõ lệnh" "gửi xe|hỏi lại"

# Kính và cửa sổ trời: máy hỏi lại đã. Nói "đồng ý" thay cho bấm nút thì thử ở kich-ban-nam-y.sh
hoi() { # tên, bấm đồng ý không (co / khong), chuỗi phải có, chuỗi không được có
  $ADB shell "settings put global test_tieng '$NHA/tieng/mo-noc.wav|$NHA/tieng/im-lang.wav'; $CAI; $MOI
    k='cmd activity broadcast -a test.fakecar.KEY --ei prop $NOI --ei clicks 1 --ei hold 80 --ei gap 100'; \$k >/dev/null
    for i in \$(seq 1 200); do logcat -d -v brief | $SAU | grep -q 'hỏi lại: Mở cửa sổ trời' && break; sleep 0.5; done; sleep 1
    [ $2 = co ] && \$k >/dev/null; sleep 12"
  local log loi=""
  log=$(nk brief)
  grep -qE "hỏi lại: Mở cửa sổ trời" <<<"$log" || loi+=" không hỏi lại"
  [ -n "$3" ] && ! grep -qE "$3" <<<"$log" && loi+=" thiếu: $3"
  grep -qE "$4" <<<"$log" && loi+=" không được có: $4"
  dat "$1" "$loi"
}
hoi "“mở cửa sổ trời” rồi không bấm gì: cửa sổ trời đứng yên" khong "" "gửi xe|FATAL"
hoi "“mở cửa sổ trời” rồi bấm nút: mở" co "Xe: cửa sổ trời 100%" "FATAL|nghe: .*nghe: "
$ADB shell settings put global autokey_hoi_kinh 0
noi "Tắt hỏi lại rồi nói “mở cửa sổ trời”: mở liền" mo-noc "" "Xe: cửa sổ trời 100%" "hỏi lại"
$ADB shell settings delete global autokey_hoi_kinh >/dev/null

noi "Nói chuyện bình thường: không làm gì" khong-phai-lenh com.android.settings "Không rõ lệnh" "Giọng nói: Mở"
noi "Không nói gì: báo không nghe thấy" im-lang com.android.settings "Không nghe thấy gì|Không rõ lệnh" "Giọng nói: Mở"

# Xong một lệnh thì nghe thêm vài giây, khỏi bấm lại
tiep() { # tên, file nói tiếp, phải có, không được có
  $ADB shell "settings put global test_tieng $NHA/tieng/24-do.wav; settings put global test_tiep '$NHA/tieng/$2.wav|-'; $CAI; $MOI
    cmd activity broadcast -a test.fakecar.KEY --ei prop $NOI --ei clicks 1 --ei hold 80 --ei gap 100 >/dev/null
    for i in \$(seq 1 100); do logcat -d -v brief | $SAU | grep -q 'nghe thêm' && break; sleep 1; done; sleep ${CHO:-14}"
  local log loi=""; log=$(nk brief)
  grep -qE "$3" <<<"$log" || loi+=" thiếu: $3"; grep -qE "$4" <<<"$log" && loi+=" không được có: $(grep -m1 -E "$4" <<<"$log")"; dat "$1" "$loi"
}
tiep "Xong lệnh thì nói tiếp “nóng quá”, khỏi bấm nút" nong-qua "nghe thêm được: nóng quá" "FATAL|Không rõ lệnh"
tiep "...nói chuyện khác thì im, không báo lỗi gì" khong-phai-lenh "nghe thêm" "FATAL|Không rõ lệnh|Không nghe thấy|nghe thêm được"
tiep "...không ai nói gì thì thôi" im-lang "nghe thêm" "FATAL|Không rõ lệnh|Không nghe thấy|nghe thêm được"
$ADB shell "settings delete global test_tiep" >/dev/null

# Bấm lần nữa lúc đang nghe là thôi
$ADB shell "settings put global test_tieng $NHA/tieng/im-lang.wav; $CAI; $MOI
  k='cmd activity broadcast -a test.fakecar.KEY --ei prop $NOI --ei clicks 1 --ei hold 80 --ei gap 100'; \$k >/dev/null; sleep 1.5; \$k >/dev/null; sleep 6"
log=$(nk brief); dat "Bấm lần nữa lúc đang nghe: thôi" "$(grep -E "nghe: |Giọng nói:|FATAL" <<<"$log")"

# Phần giọng nói có sập thì nút vô lăng vẫn chạy
key=$($ADB shell pidof $APP)
$ADB shell "kill -SEGV \$(pidof $APP:autokey_noi); sleep 3"
dat "Phần giọng nói sập: phần phím không sao" "$([ "$key" = "$($ADB shell pidof $APP)" ] || echo "tiến trình phím bị khởi động lại")"
TRUOC=$CAI
noi "Sập xong bấm lại vẫn nghe được" youtube test.youtube "Giọng nói: Mở Icon một"

$ADB shell "settings delete global test_tieng; settings delete global autokey_voice_1; settings delete global autokey_giong_noi; rm -rf $NHA/tieng" >/dev/null
[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong tình huống hỏng."; exit 1; }
