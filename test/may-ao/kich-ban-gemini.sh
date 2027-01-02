#!/bin/bash
# Nhờ Gemini hiểu câu lạ, với lớp trả lời giả (GeminiGia): kich-ban-gemini.sh <thư mục mô hình> <thư mục tiếng nói>
ADB=$ANDROID_HOME/platform-tools/adb; APP=com.flyme.auto.keyserver; NHA=/data/user_de/0/$APP/files; hong=0
K='cmd activity broadcast -a test.fakecar.KEY --ei prop 1090651392 --ei clicks 1 --ei hold 80 --ei gap 100'
$ADB shell "setprop ctl.stop goldfish-logcat; mkdir -p $NHA/giong-noi $NHA/tieng"; $ADB push -q "$1/." $NHA/giong-noi/ && $ADB push -q "$2/." $NHA/tieng/
$ADB shell "echo -n gia-gia-gia-gia-gia-gia-gia > $NHA/gemini; chown -R system:system $NHA/giong-noi $NHA/tieng $NHA/gemini; chmod 600 $NHA/gemini; restorecon -R $NHA
  settings put global autokey_voice_1 nghe_lenh; settings put global autokey_giong_noi xong; settings put global autokey_tro_chuyen 0; settings delete global test_xe; input keyevent HOME" >/dev/null
# "logcat -c" có khi xóa không hết (máy bận, có người đang đọc), nên mỗi bài ghi một mốc rồi chỉ xét từ mốc đó.
MOI="logcat -c; log -t AutoKeyThu ==moi=="
SAP="Process: com.flyme.auto.keyserver|Fatal signal.*(keyserver|autokey)|ANR in com.flyme" # chỉ tính AutoKey: trên máy ảo mấy phần khác của Android lâu lâu cũng sập
nk() { $ADB logcat -d -v ${1:-raw} | awk '/==moi==/{s="";next}{s=s $0 "\n"}END{printf "%s", s}'; }
cho() { $ADB shell "for i in \$(seq 1 ${2:-900}); do logcat -d -v raw | tac | sed '/==moi==/q' | grep -qE '$1' && break; sleep 0.5; done"; }
noi() { $ADB shell "$MOI; settings put global test_gemini '$2'; settings put global test_tieng $NHA/tieng/$1.wav; $K >/dev/null"; }
bat() { $ADB shell "settings put global autokey_gemini co"; }
xet() { # tên, phải có (cách nhau bằng @), không được có
  local log loi="" can; log=$(nk)
  IFS=@ read -ra can <<<"$2"
  for c in "${can[@]}"; do grep -qE "$c" <<<"$log" || loi+=" thiếu: $c"; done
  [ -n "$3" ] && grep -qE "$3" <<<"$log" && loi+=" không được có: $(grep -m1 -E "$3" <<<"$log")"
  grep -qE "$SAP" <<<"$log" && loi+=" sập: $(grep -m1 -A2 -E "$SAP" <<<"$log" | tr '\n' ' ')"
  if [ -z "$loi" ]; then echo "ĐẠT   $1"; else echo "HỎNG  $1 | $loi"; hong=$((hong + 1)); grep -E "^(nghe:|Gemini|thẻ giọng|hỏi lại|Xe:|báo:|không )" <<<"$log" | tail -12 | sed 's/^/        /'; fi
}
$ADB shell "settings delete global autokey_gemini" >/dev/null; noi khong-phai-lenh "Giảm 1 độ"; cho "thẻ giọng nói"; sleep 2
xet "Đang tắt: câu lạ thì báo không rõ, không hỏi ai" "Không rõ lệnh" "Gemini|gửi xe"
bat; noi khong-phai-lenh "Giảm 1 độ"; cho "Xe: |Không rõ"; sleep 1
xet "Câu lạ, Gemini hiểu ra giảm một độ: xe làm" "Gemini: .Giảm 1 độ@gửi xe@Xe: nhiệt độ" ""
noi khong-phai-lenh "Bật điều hòa;Nhiệt độ 22°"; cho "Xe: |Không rõ"; sleep 1
xet "Gemini chọn hai việc: làm cả hai" "Xe: điều hòa bật; nhiệt độ 22" ""
noi nong-qua "Tắt điều hòa"; cho "Xe: |Không rõ"; sleep 1
xet "Câu quen: làm ngay, không hỏi Gemini" "Xe: nhiệt độ" "Gemini"
noi khong-phai-lenh "Mở cửa sổ trời"; cho "không ai trả lời|Không rõ"; sleep 2
xet "Gemini chọn mở cửa sổ trời: vẫn hỏi lại, không ai đồng ý thì không mở" "hỏi lại: Mở cửa sổ trời@không ai trả lời" "gửi xe"
$ADB shell settings put global autokey_hoi_kinh 0; noi khong-phai-lenh "Mở cửa sổ trời"; cho "không ai trả lời|Không rõ|Xe: "; sleep 2
xet "Tắt hỏi lại mà mở kính là do Gemini đoán: vẫn hỏi" "hỏi lại: Mở cửa sổ trời@không ai trả lời" "gửi xe"
$ADB shell "$MOI; settings put global test_gemini 'Mở kính lái'; am startservice -n $APP/vn.cockpit.keyhook.VoiceService -a cau_san --es cau 'kính này nhìn bẩn ghê' >/dev/null"; cho "không ai trả lời|Không rõ|Xe: "; sleep 2
xet "...câu có chữ “kính” mà Gemini đoán là mở kính: cũng vẫn hỏi" "hỏi lại: Mở kính lái@không ai trả lời" "gửi xe"
$ADB shell "settings delete global autokey_hoi_kinh; settings put global test_bai FN7ALfpGxiI" >/dev/null; noi khong-phai-lenh "Mở app YouTube;Phát Shape of You trên YouTube"; cho "mo video|Không rõ"; sleep 1
xet "Gemini chọn bài hát: YouTube phát bài đó" "tìm “Shape of You”@mo video: vnd.youtube:FN7ALfpGxiI" "Không rõ lệnh"
$ADB shell "cmd activity force-stop test.youtube; settings delete global test_bai; input keyevent HOME" >/dev/null
noi khong-phai-lenh trong; cho "Không rõ"; sleep 1
xet "Gemini nói không phải lệnh: đứng yên" "Gemini: \[\]@Không rõ lệnh" "gửi xe"
noi khong-phai-lenh "Mở cốp"; cho "Không rõ"; sleep 1
xet "Gemini bịa ra lệnh không có: bỏ" "Không rõ lệnh" "gửi xe|hỏi lại"
noi khong-phai-lenh cham; cho "nghe: "; $ADB shell "sleep 1; $K >/dev/null; sleep 8"
xet "Đang chờ Gemini mà bấm thôi: không làm gì" "thẻ giọng nói: Đã thôi" "gửi xe"
moi() { $ADB shell "kill \$(pidof $APP:autokey_noi); sleep 2"; } # quên mẫu nào đang hết lượt
noi khong-phai-lenh "503|Giảm 1 độ"; cho "Xe: |Không rõ"; sleep 1
xet "Mẫu chính quá tải: hỏi mẫu dự phòng" "hỏi lại gemini-3.1@Gemini: .Giảm 1 độ@Xe: nhiệt độ" ""
noi khong-phai-lenh "im|Giảm 1 độ"; cho "Xe: |Không rõ"; sleep 1
xet "Google im luôn: không bỏ cuộc, hỏi lại mẫu kia" "im quá lâu, hỏi lại gemini-3.1@Gemini: .Giảm 1 độ@Xe: nhiệt độ" ""
noi khong-phai-lenh "im|im"; cho "Gemini không trả lời"; sleep 1
xet "...im cả hai lần: báo rõ rồi thôi" "im quá lâu, hỏi lại@Gemini không trả lời. Google đang chậm" "gửi xe"
noi khong-phai-lenh "429|Giảm 1 độ"; cho "Xe: |Không rõ"; sleep 1
xet "Mẫu chính hết lượt: hỏi mẫu dự phòng" "hỏi lại gemini-3.1@Gemini: .Giảm 1 độ@Xe: nhiệt độ" ""
noi khong-phai-lenh "Giảm 1 độ"; cho "Xe: |Không rõ"; sleep 1
xet "...câu sau hỏi thẳng mẫu dự phòng, khỏi chờ" "Gemini: .Giảm 1 độ@Xe: nhiệt độ" "hỏi lại gemini"
moi; noi khong-phai-lenh 429; cho "Không rõ"; sleep 1
xet "Cả hai mẫu hết lượt: báo rõ" "hỏi lại gemini-3.1@Không rõ lệnh. Gemini hết lượt" "gửi xe"
noi khong-phai-lenh "Giảm 1 độ"; cho "Không rõ"; sleep 1
xet "...câu sau báo liền, không hỏi nữa" "Không rõ lệnh. Gemini hết lượt" "Gemini: |gửi xe"
moi; noi khong-phai-lenh "429|404"; cho "Không rõ"; sleep 1
xet "Mẫu chính hết lượt, mẫu dự phòng Google đã bỏ: vẫn báo hết lượt" "hỏi lại gemini-3.1@Không rõ lệnh. Gemini hết lượt" "gửi xe|cập nhật"; moi
noi khong-phai-lenh 403; cho "Không rõ"; sleep 1
xet "Mã khóa hỏng: báo rõ" "Mã khóa Gemini không dùng được" "gửi xe"
[[ $($ADB shell settings get global autokey_gemini) == loi:* ]] && echo "ĐẠT   ...và Cài đặt ghi là bị lỗi" || { echo "HỎNG  ...Cài đặt không ghi lỗi"; hong=$((hong + 1)); }
noi khong-phai-lenh "Giảm 1 độ"; cho "Không rõ"; sleep 1
xet "Mã khóa đã hỏng thì thôi hỏi, khỏi phải chờ" "Không rõ lệnh" "Gemini: |gửi xe"
$ADB shell "$MOI; settings put global test_gemini 401; am startservice -n $APP/vn.cockpit.keyhook.VoiceService -a gemini --es ma ma-khoa-gia-vua-tao-xong >/dev/null"; cho "Google chưa nhận mã khóa mới"
$ADB shell "settings put global test_tieng $NHA/tieng/bat-may-lanh.wav; $K >/dev/null"; cho "Xe: |Không rõ" 120; tt=$($ADB shell settings get global autokey_gemini)
xet "Đang chờ Google nhận mã mới mà ra lệnh: làm liền, không phải chờ" "Google chưa nhận mã khóa mới@Xe: điều hòa bật" ""
[ "$tt" = thu ] && echo "ĐẠT   ...lúc đó mã vẫn đang được thử" || { echo "HỎNG  ...lúc đó mã vẫn đang được thử | $tt"; hong=$((hong + 1)); }
# Vừa bật Gemini là người ta nói chuyện thử liền, lúc đó giọng đọc còn đang tải.
moi; bat; $ADB shell "settings delete global autokey_tro_chuyen; settings put global autokey_giong_doc tai:40" >/dev/null
noi khong-phai-lenh trong; cho "thẻ giọng nói: "; sleep 1
xet "Giọng đọc còn đang tải mà hỏi chuyện: nói rõ tải tới đâu, không báo là không rõ lệnh" "thẻ giọng nói: Đang tải giọng đọc  ·  [0-9]+%. Xong là trò chuyện được" "Không rõ lệnh|gửi xe"
noi nong-qua trong; cho "Xe: |Không rõ"; sleep 1
xet "...ra lệnh cho xe thì vẫn làm liền" "Xe: nhiệt độ" "Gemini|Đang tải"
moi; $ADB shell "for k in autokey_gemini autokey_giong_doc autokey_tro_chuyen test_gemini test_tieng; do settings delete global \$k; done; rm -rf $NHA/gemini $NHA/giong-doc" >/dev/null
[ $hong = 0 ] && echo "Tất cả đều đạt." || echo "$hong tình huống hỏng."; exit $((hong > 0))
