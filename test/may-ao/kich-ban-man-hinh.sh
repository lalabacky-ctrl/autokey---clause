#!/bin/bash
# Chạm từng ô, từng mục trên màn hình AutoKey như người dùng, rồi bấm nút xem có chạy đúng cái vừa chọn không.
# Máy ảo phải cài bản xe giả, đã adb root. Dùng: kich-ban-man-hinh.sh
source "$(dirname "$0")/tay.sh"
CALC=com.android.calculator2/com.android.calculator2.Calculator; CLOCK=com.android.deskclock/com.android.deskclock.DeskClock

chon() { # tên ô, cột (1 GEELY, 2 MODE), tựa hộp, chữ để chạm trong hộp, tên cài đặt, giá trị phải thành, chữ phải hiện trên thẻ
  an "$1" "$2" && thay "$3" && an "$4" && thay "Cài đặt" && thay "$7" && [ "$(gia_tri "$5")" = "$6" ]
  cham "$3: chọn $4" $? "giá trị: $(gia_tri "$5")"
}

$ADB shell "for k in mode home voice; do for n in 1 2 3 giu; do settings delete global autokey_\${k}_\$n; done; done >/dev/null
  settings delete global autokey_chao >/dev/null; settings delete global autokey_khoi_dong >/dev/null; settings delete global autokey_thoi_gian_cho >/dev/null; settings delete global autokey_nhat_ky >/dev/null
  for k in ten vai giong; do settings delete global autokey_gemini_\$k >/dev/null; done
  settings put secure show_ime_with_hard_keyboard 1
  input keyevent HOME; sleep 1; kill -9 \$(pidof $APP:autokey) 2>/dev/null; sleep 1; am start -W -n $MAN_HINH >/dev/null; logcat -c"
thay "●  Đang chạy từ [0-9:]+"; cham "Mở AutoKey: báo phần phím đang chạy" $?
thay "Bấm thử nút trên vô lăng để kiểm tra"; cham "Chưa bấm gì: nhắc bấm thử" $?

chon "Bấm 1 lần.*" 1 "Nút GEELY  ·  bấm 1 lần" "Về app trước" home_1 app_truoc "Về app trước"
chon "Bấm 2 lần" 1 "Nút GEELY  ·  bấm 2 lần" "Mở / tắt camera 360" home_2 cam360 "Mở / tắt camera 360"
chon "Bấm 3 lần" 1 "Nút GEELY  ·  bấm 3 lần" "Clock" home_3 "app:$CLOCK" "Mở Clock"
chon "Giữ nút" 1 "Nút GEELY  ·  giữ nút" "Về màn hình chính" home_giu mac_dinh "Về màn hình chính"
chon "Bấm 1 lần.*" 2 "Nút MODE  ·  bấm 1 lần" "Calculator" mode_1 "app:$CALC" "Mở Calculator"
chon "Bấm 2 lần" 2 "Nút MODE  ·  bấm 2 lần" "Về màn hình chính" mode_2 man_hinh_chinh "Về màn hình chính"
chon "Bấm 3 lần" 2 "Nút MODE  ·  bấm 3 lần" "Đổi nguồn nhạc" mode_3 mac_dinh "Đổi nguồn nhạc"
chon "Giữ nút" 2 "Nút MODE  ·  giữ nút" "Mở / tắt camera 360" mode_giu cam360 "Mở / tắt camera 360"
chon "Lúc máy lên" 1 "Lúc máy lên" "Clock" khoi_dong "app:$CLOCK" "Mở Clock"

thay "Nút trò chuyện  ·  như xe" && thay "Gọi trợ lý xe"; cham "Ô nút trò chuyện lúc chưa gán: như xe" $?
an "Nút trò chuyện.*" && thay "Bấm 1 lần  ·  như xe" && thay "Giữ nút"; cham "Chạm ô nút trò chuyện: hiện đủ bốn ô" $?
chon_noi() { # tên ô, tựa hộp, chữ để chạm, tên cài đặt, giá trị phải thành, chữ phải hiện
  an "$1" && thay "Nút trò chuyện  ·  $2" && an "$3" && thay "Bấm 3 lần" && thay "$6" && [ "$(gia_tri "$4")" = "$5" ]
  cham "Nút trò chuyện  ·  $2: chọn $3" $? "giá trị: $(gia_tri "$4")"
}
chon_noi "Bấm 1 lần.*" "bấm 1 lần" "Calculator" voice_1 "app:$CALC" "Mở Calculator"
chon_noi "Bấm 2 lần" "bấm 2 lần" "Về app trước" voice_2 app_truoc "Về app trước"
chon_noi "Bấm 3 lần" "bấm 3 lần" "Mở / tắt camera 360" voice_3 cam360 "Mở / tắt camera 360"
chon_noi "Giữ nút" "giữ nút" "Gọi trợ lý xe" voice_giu mac_dinh "Gọi trợ lý xe"
an "Đóng" && thay "Nút trò chuyện  ·  bấm 1 lần, và 3 ô nữa" && thay "Mở Calculator"
cham "Đóng hộp: ô ngoài hiện việc đã gán và còn mấy ô nữa" $?

thu() { # tên, nút, số lần, giữ, app phải hiện, dòng "Gần nhất" phải có
  $ADB shell "am start -W -n $MAN_HINH >/dev/null; sleep 1"; bam "$2" "$3" "$4"; sleep 5
  local o; o=$(dang_o); [[ $o == *$5* ]]; cham "$1" $? "đang ở ${o##*u0 }"
  $ADB shell am start -W -n $MAN_HINH >/dev/null; thay "Gần nhất  .*$6"; cham "   và ghi đúng việc vừa làm" $? "nhật ký: $(gia_tri nhat_ky | tail -2 | head -1)"
}
thu "Bấm thử nút: MODE 1 lần ra Máy tính" $MODE 1 80 calculator2 "Nút MODE bấm 1 lần → Mở Calculator"
thu "Bấm thử nút: GEELY 3 lần ra Đồng hồ" $GEELY 3 80 deskclock "Nút GEELY bấm 3 lần → Mở Clock"
thu "Bấm thử nút: MODE 2 lần về màn hình chính" $MODE 2 80 launcher3 "Nút MODE bấm 2 lần → Về màn hình chính"
thu "Bấm thử nút: GEELY giữ về màn hình chính" $GEELY 1 1000 launcher3 "Nút GEELY giữ → Như xe"
thu "Bấm thử nút: trò chuyện 1 lần ra Máy tính" $NOI 1 80 calculator2 "Nút trò chuyện bấm 1 lần → Mở Calculator"

chon "Bấm 1 lần.*" 1 "Nút GEELY  ·  bấm 1 lần" "Về màn hình chính .như xe." home_1 mac_dinh "Bấm 1 lần  ·  như xe"
chon "Bấm 1 lần.*" 2 "Nút MODE  ·  bấm 1 lần" "Không làm gì" mode_1 khong "Không làm gì"
chon "Bấm 2 lần" 2 "Nút MODE  ·  bấm 2 lần" "Không gán" mode_2 khong "Chưa gán"
chon "Lúc máy lên" 1 "Lúc máy lên" "Không mở gì" khoi_dong khong "Không mở gì"

an "Bấm 3 lần" 1 && thay "Nút GEELY  ·  bấm 3 lần" && an "Đóng" && thay "Cài đặt" && [ "$(gia_tri home_3)" = "app:$CLOCK" ]
cham "Mở hộp chọn rồi bấm Đóng: không đổi gì" $? "giá trị: $(gia_tri home_3)"
an "Bấm 3 lần" 1 && thay "Nút GEELY  ·  bấm 3 lần" && $ADB shell input keyevent BACK && thay "Cài đặt" && [ "$(gia_tri home_3)" = "app:$CLOCK" ] \
  && [[ $(dang_o) == *SettingsActivity* ]]
cham "Mở hộp chọn rồi bấm phím quay lại: chỉ đóng hộp" $? "giá trị: $(gia_tri home_3), $(dang_o)"

an "Cài đặt" && an "Kính, lời chào" && an "Chào lúc lên xe" && sleep 1 && [ "$(gia_tri chao)" = 1 ]; cham "Cài đặt: chạm một dòng là bật" $? "giá trị: $(gia_tri chao)"
an "Chào lúc lên xe" && sleep 1 && [ "$(gia_tri chao)" = 0 ]; cham "...chạm lần nữa là tắt" $? "giá trị: $(gia_tri chao)"
an "Giọng nói" && thay "Giọng máy nói to cỡ nào"; cham "Cài đặt: có chỗ chỉnh giọng máy to nhỏ" $?
for n in "Nhỏ 0" "Rất to 3" "Vừa 1" "To 2"; do
  $ADB logcat -c; an "${n% *}" && sleep 2.5 && [ "$(gia_tri giong_to)" = "${n##* }" ] && $ADB logcat -d | grep -q "đọc thử: "
  cham "Giọng máy: chọn ${n% *} là nhớ và đọc thử liền" $? "giá trị: $(gia_tri giong_to)"
done
$ADB shell "am startservice -n $APP/vn.cockpit.keyhook.VoiceService -a cau_san --es cau 'mày nói nhỏ quá'" >/dev/null; sleep 4; [ "$(gia_tri giong_to)" = 3 ]
cham "Nói “mày nói nhỏ quá”: giọng máy lên một mức" $? "giá trị: $(gia_tri giong_to)"; $ADB shell settings put global autokey_giong_to 2; sleep 4
an "Nhịp bấm" && thay "Nhịp bấm 2–3 lần"; cham "Qua mục Nhịp bấm" $?
for n in "Rất nhanh 200" "Vừa 400" "Chậm 500" "Rất chậm 700" "Nhanh 300"; do
  ten=${n% *}; ms=${n##* }
  an "$ten  ·  chờ 0,${ms%00} giây" && thay "$ten" && [ "$(gia_tri thoi_gian_cho)" = "$ms" ]
  cham "Nhịp bấm: chọn $ten" $? "giá trị: $(gia_tri thoi_gian_cho)"
done
! sap; cham "Tới đây chưa sập, chưa treo lần nào" $?
an "Nhật ký" && thay "Bấm nút trên vô lăng là hiện thêm ngay ở đây."; cham "Mở Nhật ký" $?
bam $MODE 3; thay ".*Nút MODE bấm 3 lần → Như xe.*Nút MODE nhấn.*"; cham "Đang xem nhật ký mà bấm nút: hiện thêm ngay, có cả lúc nhấn nhả" $?
an "Thông tin" && thay "Tống Thanh Tâm . Lê Trung Lực" && thay "Hội chủ xe Coolray Geely Culy hội"
cham "Mở Thông tin: có tên chủ sở hữu và nhóm Zalo" $?
an "Cập nhật" && thay "Đang chạy bản [0-9]+.*|Có bản mới [0-9]+|Không hỏi được GitHub.*"
cham "Mở Cập nhật: có bản đang chạy, bản mới hoặc lý do chưa hỏi được" $?
$ADB shell input keyevent BACK; thay "Nút GEELY"; cham "Đang ở mục nào mà bấm phím quay lại cũng là đóng Cài đặt" $?

DAN="Bạn thân lâu năm, xưng tao gọi mày, nói thẳng, hay chọc ghẹo."; $ADB shell settings put global autokey_gemini co; toi_vai() { an "Đóng"; an "Cài đặt" && an "Gemini"; }
an "Cài đặt" && an "Gemini" && thay "Chưa đặt  ›" && an "Tên, vai, văn phong" && thay "Vai có sẵn, chạm để dùng"
cham "Mở Gemini, Tên, vai, văn phong: chưa đặt gì" $?
an "Tên, ví dụ: Bống" && phim && thay "Tên, ví dụ: Bống" && thay "Lưu" && thay "Đóng"; cham "Bàn phím hiện lên: hộp co lại, ô tên, nút Lưu, Đóng không bị che" $?
go "  Bống \"ơi\" " && an "Bạn thân" && thay "$DAN"; cham "Gõ tên, chạm vai có sẵn: vai điền vào ô" $?
an "Lưu" && thay "Bống ơi  ›" && [ "$(gia_tri gemini_ten)" = "Bống ơi" ] && [ "$(gia_tri gemini_vai)" = "$DAN" ]
cham "Bấm Lưu: nhớ tên và vai, bỏ dấu ngoặc" $? "$(gia_tri gemini_ten) | $(gia_tri gemini_vai)"
toi_vai && an "Tên, vai, văn phong" && thay "Bống ơi" && an "$DAN" && go "Em gái miền Tây, xưng em gọi anh Hai" && $ADB shell input keyevent BACK && sleep 1 && $ADB shell input tap 30 600 && sleep 1 && thay "Em gái miền Tây.*"
cham "Mở lại: còn nguyên. Đang sửa vai mà chạm trượt ra ngoài: hộp không đóng" $?
an "Đóng" && sleep 1 && [ "$(gia_tri gemini_vai)" = "Em gái miền Tây, xưng em gọi anh Hai" ]; cham "Bấm Đóng: chữ vừa gõ vẫn được giữ" $? "$(gia_tri gemini_vai)"
toi_vai; an "Tên, vai, văn phong" && an "Bạn thân" && thay "$DAN" && an "Lấy lại vai cũ" && thay "Em gái miền Tây.*"; cham "Lỡ chạm vai có sẵn: lấy lại được vai tự viết" $?
an "Bạn thân" && $ADB shell "settings put system font_scale 1.15" && sleep 5 && [ "$(gia_tri gemini_vai)" = "$DAN" ]; cham "Máy đổi cỡ chữ lúc đang sửa: chữ gõ dở được giữ" $? "$(gia_tri gemini_vai)"
$ADB shell settings put system font_scale 1.0; sleep 4
an "Cài đặt" && an "Gemini" && an "Tên, vai, văn phong" && sleep 3 && an "Bống ơi" && sleep 1 && an "Bống ơi" && sleep 1 && thay "Lưu"
cham "Chạm vào tên tiếng Việt: không bung bảng sửa chính tả tiếng Anh che hộp" $?
go "" && an "Lưu" && thay "Đã đặt  ›" && [ -z "$(gia_tri gemini_ten)" ]
cham "Xóa tên, còn vai: báo đã đặt" $? "$(gia_tri gemini_ten)"
an "Tên, vai, văn phong" && an "$DAN" && go "" && an "Lưu" && thay "Chưa đặt  ›" && [ -z "$(gia_tri gemini_vai)" ]; cham "Xóa hết: về như chưa đặt" $? "$(gia_tri gemini_vai)"
an "Tên, vai, văn phong" && an "Lịch sự" && an "Xéo xắt" && an "Lưu" && thay "Đã đặt  ›" && [ "$(gia_tri gemini_giong)" = "Xéo xắt" ]; cham "Chọn văn phong: chạm cái sau thì bỏ cái trước, Lưu là nhớ" $? "$(gia_tri gemini_giong)"
an "Tên, vai, văn phong" && an "Xéo xắt" && an "Lưu" && thay "Chưa đặt  ›" && [ -z "$(gia_tri gemini_giong)" ]; cham "Chạm lại văn phong đang chọn: thôi chọn" $? "$(gia_tri gemini_giong)"
an "Tắt" && sleep 1 && [ "$(gia_tri gemini)" = co ]; cham "Chạm Tắt một cái: chưa xóa mã khóa" $?
sleep 4; tat_gemini && thay "Mở máy ảnh trên điện thoại, quét hình này" && thay "Lưu và thử"; cham "Tắt Gemini: về lại trang lấy mã khóa" $?
an "Dán hoặc gõ mã khóa vào đây" && phim && thay "Dán hoặc gõ mã khóa vào đây" && thay "Lưu và thử" && thay "Đóng"; cham "Gõ mã khóa: bàn phím không che ô mã, nút Lưu và thử, Đóng" $?
go "ngan" && $ADB shell "logcat -c; input keyevent ENTER" && sleep 1 && $ADB shell logcat -d | grep -q "báo: Mã khóa này chưa đúng"; cham "Phím Xong trên bàn phím: như bấm Lưu và thử" $?
$ADB shell input keyevent BACK; thay "Mở máy ảnh trên điện thoại, quét hình này" && thay "Lưu và thử"; cham "Cất bàn phím: hộp nở lại như cũ" $?
an "Đóng" && thay "Nút GEELY"; cham "Đóng hộp Gemini" $?

# Mấy chỗ sửa của bản 2026123002.
an "Bấm 1 lần.*" && thay "Chọn “Không làm gì” thì nút này mất luôn việc của xe."; cham "Ô bấm 1 lần: báo trước là Không làm gì thì mất việc của xe" $?; an "Đóng"
for i in 1 2; do $ADB shell "input keyevent HOME; sleep 1; cmd statusbar expand-notifications; sleep 2"; an "AutoKey đang chạy"; sleep 2; done
n=$($ADB shell dumpsys activity activities | grep -cE "Hist #.*SettingsActivity"); [ "$n" = 1 ]; cham "Mở từ thông báo hai lần: vẫn một màn hình, không chồng lên" $? "$n"
$ADB shell 'settings delete global autokey_home_3 >/dev/null; l=; for i in $(seq 10 70); do l="$l
10:00:$i Dòng cũ $i"; done; settings put global autokey_nhat_ky "$l"'
an "Cài đặt" && an "Nhật ký" && thay "(?s).*Dòng cũ 70.*" && sleep 1; cuon=1
hinh() { $ADB shell "screencap /data/local/tmp/hinh; tail -c +768000 /data/local/tmp/hinh | md5sum"; } # bỏ dải trên cùng có đồng hồ
truoc=$(hinh); for i in 1 2 3; do $ADB shell "input swipe 960 800 960 400 300"; sleep 1; [ "$(hinh)" != "$truoc" ] && cuon=0 && break; done
cham "Vuốt thì Nhật ký cuộn" $cuon "vuốt $i lần vẫn đứng yên"; bam $GEELY 3; sleep 3
! hoi thay 1 "(?s).*GEELY bấm 3 lần.*"; cham "Đang cuộn xem Nhật ký mà bấm nút: chữ đứng yên" $?
an "Thông tin" && an "Nhật ký" && thay "(?s).*GEELY bấm 3 lần.*"; cham "...mở lại là thấy dòng mới" $?; an "Đóng"
! sap; cham "Hết bài vẫn không sập, không treo" $?

$ADB shell "settings delete global autokey_gemini; settings delete global autokey_chao; for k in mode home voice; do for n in 1 2 3 giu; do settings delete global autokey_\${k}_\$n; done; done >/dev/null"
[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong chỗ hỏng."; exit 1; }
