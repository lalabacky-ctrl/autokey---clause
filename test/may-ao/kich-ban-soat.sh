#!/bin/bash
# Đi hết mọi màn của AutoKey ở nhiều cỡ màn hình, soát từng màn: chữ bị cắt, chữ mờ, nút nhỏ quá, câu lỗi của máy lọt ra.
# Dọc đường thử luôn nút quay lại và gán nút trò chuyện bằng một chạm. Dùng: kich-ban-soat.sh [cỡ@mật độ...]
# Phải cài sẵn app giả tên gói có chữ "android.youtube" (xem nhóm "soat" trong chay.sh), thì hộp chọn mới có hàng "Hay dùng".
source "$(dirname "$0")/tay.sh"
[ $# -gt 0 ] || set -- 1920x1080@160 1280x720@120 1920x720@160 2560x1440@240

dat() { $ADB shell "settings put global autokey_$1 '$2'"; sleep 0.6; }
co_man() { # cỡ màn hình: đổi cỡ, chạy lại app, thu gọn bảng nút giả kẻo nó che góc dưới
  local w=${1%x*} h=${1#*x} x y; h=${h%@*}; read -r x y < <(python3 -c "s = min($w / 1280, $h / 720); print(round(433 * s), round($h - 89 * s))")
  $ADB shell "wm size ${1%@*}; wm density ${1#*@}
    for k in ten vai giong; do settings delete global autokey_gemini_\$k; done; for n in 2 3 giu; do settings delete global autokey_voice_\$n; done
    settings put global autokey_voice_1 mac_dinh # người ta đã chọn “như xe” thì máy không tự gán, trang giọng nói phải có nút để gán lại
    settings put global autokey_giong_noi xong; settings put global autokey_giong_doc xong; settings put global autokey_gemini co
    input keyevent HOME; sleep 2; am force-stop $APP; sleep 1; am startservice -n $APP/.service.AutoKeyService; sleep 3; am start -W -n $MAN_HINH; sleep 1; input tap $x $y" >/dev/null 2>&1
  thay "Nút MODE"
}

$ADB shell logcat -c
for co in "$@"; do
  [ "$co" = "$($ADB shell "wm size; wm density" | awk '/Physical size/{s=$3} /Physical density/{d=$3} END{print s"@"d}')" ] && goc=1 || goc=0
  co_man "$co"; cham "Mở được ở cỡ ${co%@*}" $?; ten="${co%@*}"
  [ $goc = 1 ] && $ADB shell "wm size reset; wm density reset" # đúng cỡ thật của máy thì đo được cả màu chữ
  soat "$ten: màn chính"
  an "Bấm 1 lần.*"; soat "$ten: chọn việc cho nút"
  thay "Hay dùng" && thay "Tất cả" && thay "Calendar"; cham "$ten: mới có một app hay dùng thì các app khác vẫn nằm đó mà chọn" $?
  an "Thêm câu"; soat "$ten: Câu của tôi, chưa có câu nào"; an "Trời mưa"; soat "$ten: Thêm câu"
  an "App khác  ›" && thay "Mở app nào"; soat "$ten: chọn app cho câu"; an "‹"; an "Lưu" && thay "“Trời mưa”" && [ "$(gia_tri home_1)" = "cau:Trời mưa" ]
  cham "$ten: đang chọn việc cho nút mà thêm câu thì lưu xong là gán luôn" $? "$(gia_tri home_1)"
  an "“Trời mưa”"; an "Thêm câu"; soat "$ten: Câu của tôi, có một câu"; an "“Trời mưa”"; soat "$ten: Sửa câu"; an "Xóa câu này"; an "Đóng"; $ADB shell settings delete global autokey_home_1 >/dev/null
  an "Lúc máy lên"; soat "$ten: chọn app lúc máy lên"; an "Đóng"
  an "Nút trò chuyện.*"; soat "$ten: bốn ô của nút trò chuyện"; an "Đóng"
  an "Cài đặt"; soat "$ten: Cài đặt"
  for m in "Nhịp bấm" "Nhật ký" "Thông tin" "Cập nhật"; do an "$m"; [ "$m" = "Cập nhật" ] && sleep 2; soat "$ten: $m"; an "‹"; done
  thay "Nhịp bấm"; cham "$ten: bấm ‹ là về lại Cài đặt" $?

  an "Ra lệnh giọng nói"; soat "$ten: giọng nói, chưa gán nút"
  an "Gán cho nút trò chuyện" && thay "Bấm nút trò chuyện, chờ tiếng bíp rồi nói." && thay "Nghe thử" && [ "$(gia_tri voice_1)" = nghe_lenh ]
  cham "$ten: gán nút trò chuyện bằng một chạm" $? "$(gia_tri voice_1)"
  soat "$ten: giọng nói, đã gán nút"
  dat giong_noi ""; thay "Tải về"; soat "$ten: giọng nói, chưa tải"
  dat giong_noi tai:35; thay "Đang tải  ·  35%"; soat "$ten: giọng nói, đang tải"
  dat giong_noi "loi:không có mạng"; thay "Tải lại" && thay "Không có mạng.*"; cham "$ten: tải hỏng thì nói lý do, có nút tải lại" $?
  soat "$ten: giọng nói, tải hỏng"; dat giong_noi xong

  an "Gemini: hiểu câu lạ, trò chuyện"; soat "$ten: Gemini đang bật"
  dat giong_doc "loi:máy hết chỗ trống"; soat "$ten: Gemini, giọng đọc tải hỏng"; dat giong_doc xong
  dat gemini "loi:Mã khóa Gemini không dùng được"; thay "Bỏ mã này"; soat "$ten: Gemini, mã khóa hỏng"; dat gemini thu; thay "Đang thử mã khóa…"; soat "$ten: Gemini đang thử mã khóa"
  dat gemini ""; thay "Mở máy ảnh trên điện thoại, quét hình này"; soat "$ten: Gemini đang tắt, có hình mã"; dat gemini co; thay "Tên, vai, văn phong"; cham "$ten: Gemini bật tắt là đổi trang ngay" $?
  an "Tên, vai, văn phong"; soat "$ten: Tên, vai, văn phong"
  an "Tên, ví dụ: Bống" && phim; soat "$ten: Tên, vai, lúc bàn phím hiện"; $ADB shell input keyevent BACK; sleep 1
  $ADB shell input keyevent BACK; thay "Trò chuyện, trả lời thành tiếng"; cham "$ten: phím quay lại cũng về đúng màn trước" $?
  an "‹"; thay "Nghe thử" && an "Đóng" && thay "Nút GEELY"; cham "$ten: Đóng là về thẳng màn chính" $?
  an "Nút trò chuyện.*" && an "Nói được những gì" && thay "mở cửa sổ trời" && an "‹" && thay "Bấm 2 lần" && an "Đóng"; cham "$ten: từ ô nút trò chuyện xem được nói gì, rồi quay lại đúng chỗ" $?
done
! sap; cham "Hết bài không sập, không treo" $? "$(sap | head -2)"
$ADB shell "wm size reset; wm density reset; for k in voice_1 gemini giong_noi giong_doc; do settings delete global autokey_\$k; done; input keyevent HOME" >/dev/null
[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong chỗ hỏng."; exit 1; }
