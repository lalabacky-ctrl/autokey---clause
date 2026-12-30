#!/bin/bash
# Mấy cái mới của bản 2026123001, thử như người ngồi trong xe: nói "đồng ý" thay cho bấm nút, chữ hiện theo lời nói, bấm nút nào mở ô đó,
# dạy một câu làm nhiều việc, tắt máy mà quên đóng kính thì nhắc, mấy chỗ nhỏ. Chào lúc máy lên thì ở kich-ban-may-len.sh.
# Cài như kich-ban-giong-noi.sh: kich-ban-nam-y.sh <thư mục mô hình> <thư mục tiếng nói> [phần...]
source "$(dirname "$0")/tay.sh"
NHA=/data/user_de/0/$APP/files; T=$NHA/tieng; CALC=com.android.calculator2/com.android.calculator2.Calculator
KHOA=$((0x11400409)); KINH=$((0x13400BC0)); NOC=65536 # khóa điện: 4 nổ máy, 2 tắt. NOC là vùng của cửa sổ trời
$ADB shell "setprop ctl.stop goldfish-logcat; mkdir -p $NHA/giong-noi $T"; $ADB push -q "$1/." $NHA/giong-noi/ && $ADB push -q "$2/." $T/
$ADB shell "chown -R system:system $NHA/giong-noi $T; restorecon -R $NHA; settings put global autokey_voice_1 nghe_lenh; settings put global autokey_giong_noi xong; input keyevent HOME
  for k in autokey_voice_2 autokey_voice_3 autokey_voice_giu autokey_cau autokey_nhac_kinh autokey_gemini test_xe; do settings delete global \$k; done" >/dev/null

# "logcat -c" có khi xóa không hết (máy bận, có người đang đọc), nên mỗi bài ghi một mốc rồi chỉ xét từ mốc đó.
MOI="logcat -c; log -t AutoKeyThu ==moi=="
SAP="Process: com.flyme.auto.keyserver|Fatal signal.*(keyserver|autokey)|ANR in com.flyme" # chỉ tính AutoKey: trên máy ảo mấy phần khác của Android lâu lâu cũng sập
nk() { $ADB logcat -d -v ${1:-raw} | awk '/==moi==/{s="";next}{s=s $0 "\n"}END{printf "%s", s}'; }
cho() { $ADB shell "for i in \$(seq 1 ${2:-600}); do logcat -d -v raw | tac | sed '/==moi==/q' | grep -qE '$1' && break; sleep 0.5; done"; } # chờ dòng nhật ký
micro() { local t=""; for f in "$@"; do t+="|$T/$f.wav"; done; $ADB shell "$MOI; settings put global test_tieng '${t#|}'"; } # mỗi lần mở micro thì phát một file, file cuối dùng hoài
noi() { micro "$@" im-lang; bam $NOI 1; }
dat() { $ADB shell "cmd activity broadcast -a test.fakecar.DAT --ei prop $1 --ei vung $2 --ei so $3 >/dev/null"; } # xe đổi trạng thái: mã, vùng, giá trị
xet() { # tên, phải có (đúng thứ tự, cách nhau bằng @), không được có, app phải đang hiện
  local log loi="" rest can n; log=$(nk); rest=$log; IFS=@ read -ra can <<<"$2"
  for c in "${can[@]}"; do n=$(grep -nE -m1 "$c" <<<"$rest" | cut -d: -f1); [ -z "$n" ] && loi+=" thiếu: $c" || rest=$(tail -n +$((n + 1)) <<<"$rest"); done
  [ -n "$3" ] && grep -qE "$3" <<<"$log" && loi+=" không được có: $(grep -m1 -E "$3" <<<"$log")"
  grep -qE "$SAP" <<<"$log" && loi+=" sập: $(grep -m1 -A2 -E "$SAP" <<<"$log" | tr '\n' ' ')"
  [ -n "$4" ] && [[ $(dang_o) != *"$4"* ]] && loi+=" đang ở: $(dang_o)"
  [ -z "$loi" ]; cham "$1" $? "$loi"; [ -z "$loi" ] || grep -E "^(nghe|trả lời dở|thẻ giọng|hỏi|không ai|bấm|đồng ý|Tắt máy|khóa điện|Xe:|báo:|Nút|gửi xe)" <<<"$log" | tail -14 | sed 's/^/        /'
}
the() { $ADB shell dumpsys window windows | grep -A25 'AutoKey nghe}' | grep -m1 -oE 'frame=\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]|mFrame=\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | grep -oE '[0-9]+' | tr '\n' ' '; } # thẻ nằm ở đâu: trái trên phải dưới
cham_the() { local a b c d; read -r a b c d <<<"$(the)"; [ -n "$d" ] && $ADB shell input tap $(((a + c) / 2)) $(((b + d) / 2)); }

hoi_lai() { # máy hỏi thành tiếng, bấm hay nói đều được
  local MO="gửi xe 0x13400bc0 vùng $NOC = 100"
  noi mo-noc dong-y; cho "Xe: |không ai trả lời"; sleep 1
  xet "“Mở cửa sổ trời”, máy hỏi thành tiếng, nói “đồng ý”: mở, khỏi bấm nút" "hỏi lại: Mở cửa sổ trời@hỏi to: Mở cửa sổ trời nha@nghe trả lời: đồng ý → đồng ý@$MO@Xe: cửa sổ trời 100%" "đồng ý bằng tay"
  noi mo-noc thoi-dung-mo; cho "thẻ giọng nói: Đã thôi|không ai trả lời"; sleep 3
  xet "...nói “thôi đừng mở”: thôi liền" "hỏi to: @nghe trả lời: .* → thôi@thẻ giọng nói: Đã thôi" "gửi xe"
  noi mo-noc; cho "không ai trả lời"; sleep 2
  xet "...để yên: hết giờ thì thôi" "hỏi to: @không ai trả lời" "gửi xe"
  noi mo-noc khong-phai-lenh; cho "không ai trả lời"; sleep 2
  xet "...người ngồi cạnh nói chuyện khác: không tưởng là đồng ý" "hỏi to: @nghe trả lời: chiều nay@không ai trả lời" "gửi xe"
  noi mo-noc 24-do; cho "Xe: |không ai trả lời"; sleep 1
  xet "...đổi ý ra lệnh khác: làm lệnh mới, không mở" "hỏi to: @Xe: nhiệt độ 24" "gửi xe 0x13400bc0"
  noi mo-noc; cho "hỏi to: "; sleep 1; bam $NOI 1; cho "Xe: |không ai trả lời" 60; sleep 1
  xet "...bấm nút lúc máy còn đang đọc câu hỏi: mở liền, khỏi nghe hết" "hỏi to: @đồng ý bằng tay@$MO" "nghe trả lời"
  noi mo-noc; cho "hỏi to: "; sleep 1; cham_the; cho "Xe: |không ai trả lời" 60; sleep 1
  xet "...chạm vào thẻ câu hỏi: cũng là đồng ý" "hỏi to: @đồng ý bằng tay@$MO" ""
  $ADB shell "$MOI; input tap 960 700; sleep 1"; xet "Thẻ tắt rồi: chỗ khác trên màn hình bấm vẫn ăn bình thường" "" "đồng ý bằng tay"
}

theo_loi() { # chữ hiện theo lời nói, nghe đủ lệnh là chạy
  $ADB shell input keyevent HOME; noi youtube; cho "Giọng nói: |Không "; sleep 2
  xet "“Mở YouTube”: chữ hiện ra lúc còn đang nói, nói xong là mở" "nghe dở: mở@nghe: mở youtube@Giọng nói: Mở" "" test.youtube
  local cho_them; cho_them=$(nk epoch | awk '/nghe dở: mở youtube/{if(!a)a=$1} /nghe: mở youtube/{b=$1} END{if(a&&b)printf "%d",(b-a)*1000}')
  echo "        nghe đủ chữ rồi chờ thêm ${cho_them:-?} ms mới chốt"
  $ADB shell input keyevent HOME; noi nua-kinh; cho "hỏi lại: "; sleep 1
  xet "“Mở kính ba mươi phần trăm”: chờ nghe hết con số, không chốt sớm ở “mở kính”" "hỏi lại: .*30%" "hỏi lại: Mở kính lái\$"; cho "không ai trả lời" 60
}

nut_nao() { # đang mở AutoKey, bấm nút nào mấy lần thì mở đúng ô đó
  $ADB shell "for k in mode home; do for n in 1 2 3 giu; do settings delete global autokey_\${k}_\$n; done; done >/dev/null; input keyevent HOME; sleep 1; am start -W -n $MAN_HINH >/dev/null"; thay "Cài đặt"
  bam $MODE 2; thay "Nút MODE  ·  bấm 2 lần"; cham "Mở AutoKey, bấm MODE 2 lần: hiện liền chỗ chọn việc cho ô đó" $?
  an "Calculator" && thay "Mở Calculator" && [ "$(gia_tri mode_2)" = "app:$CALC" ]; cham "...chọn app là xong" $? "giá trị: $(gia_tri mode_2)"
  bam $GEELY 3; thay "Nút GEELY  ·  bấm 3 lần"; cham "Bấm GEELY 3 lần: ra ô của GEELY" $?; $ADB shell input keyevent BACK; thay "Cài đặt"
  bam $GEELY 1 1000; thay "Nút GEELY  ·  giữ nút"; cham "Giữ GEELY: ra ô giữ nút" $?; $ADB shell input keyevent BACK; thay "Cài đặt"
  $ADB shell "$MOI"; $ADB shell "input keyevent HOME; sleep 2"; bam $MODE 2; sleep 5; [[ $(dang_o) == *calculator2* ]]; cham "Ra khỏi AutoKey: MODE 2 lần mở Máy tính như đã chọn" $? "$(dang_o)"
  $ADB shell "settings delete global autokey_mode_2; input keyevent HOME" >/dev/null
}

mot_cau() { # dạy một câu, câu đó làm nhiều việc
  $ADB shell "input keyevent HOME; cmd activity force-stop test.youtube; settings delete global autokey_cau" >/dev/null
  noi day-di-lam; cho "thẻ giọng nói: (Nhớ|Không|Chưa)"; sleep 1
  xet "Dạy bằng miệng “từ giờ tôi nói đi làm thì mở YouTube, bật điều hòa rồi phát nhạc”: nhớ, chưa làm gì" "nghe: từ giờ@thẻ giọng nói: Nhớ rồi: “Đi làm”. Mở .*, bật điều hòa, phát nhạc" "gửi xe|START u0 .*test.youtube"
  noi di-lam; cho "Xe: |Không "; sleep 5
  xet "Nói “đi làm thôi”: mở app, bật điều hòa, phát nhạc" "nghe: đi làm thôi@gửi xe 0x15200510@Nút dừng / phát" "Không rõ lệnh" test.youtube
  $ADB shell "input keyevent HOME; sleep 1; am start -W -n $MAN_HINH >/dev/null"; bam $MODE 3
  thay "Nút MODE  ·  bấm 3 lần" && an "“Đi làm”" && [ "$(gia_tri mode_3)" = "cau:Đi làm" ]; cham "Gán câu đó cho MODE 3 lần" $? "giá trị: $(gia_tri mode_3)"
  $ADB shell "input keyevent HOME; sleep 2; cmd activity force-stop test.youtube; $MOI"; bam $MODE 3; cho "Xe: " 60; sleep 4
  xet "...bấm nút là làm hết, khỏi nói" "bấm 3 lần → cau:Đi làm@gửi xe 0x15200510@Nút dừng / phát" "" test.youtube
  $ADB shell input keyevent HOME; noi quen-di-lam; cho "thẻ giọng nói: (Đã quên|Không)"; sleep 1
  xet "“Quên câu đi làm đi”: quên" "thẻ giọng nói: Đã quên “Đi làm”" "gửi xe|START u0 .*test.youtube"
  $ADB shell "$MOI"; bam $MODE 3; sleep 4; xet "Nút còn gán câu đã xóa: báo rõ, không làm bậy" "thẻ giọng nói: Câu này đã xóa" "gửi xe|START u0 .*test.youtube"
  $ADB shell "settings delete global autokey_mode_3" >/dev/null
}

nhac_kinh() { # tắt máy mà kính còn mở
  $ADB shell input keyevent HOME; dat $KHOA 0 4; for v in 16 64 256 1024 $NOC; do dat $KINH $v 0; done; sleep 1
  micro im-lang; dat $KHOA 0 2; sleep 8; xet "Tắt máy, kính đóng hết: không nói gì" "khóa điện: 2" "hỏi|gửi xe"
  dat $KHOA 0 4; dat $KINH 256 50; sleep 1; micro dong-y im-lang; dat $KHOA 0 2; cho "Xe: |không ai trả lời" 120; sleep 1
  xet "Tắt máy, kính sau bên trái còn mở: nhắc thành tiếng, nói “đồng ý” là đóng giùm" "khóa điện: 2@Tắt máy, kính sau bên trái còn mở@hỏi to: Kính còn mở, đóng lại nha@nghe trả lời: đồng ý@gửi xe 0x13400bc0 vùng 256 = 0@Xe: kính sau trái 0%" ""
  dat $KHOA 0 4; dat $KINH 16 100; dat $KINH $NOC 30; sleep 1; micro im-lang; dat $KHOA 0 2; cho "không ai trả lời" 120
  xet "Còn mở cả kính lẫn cửa sổ trời: nhắc cả hai, không ai trả lời thì không tự đóng" "Tắt máy, .*còn mở@hỏi to: Kính với cửa sổ trời còn mở@không ai trả lời" "gửi xe"
  dat $KHOA 0 4; sleep 1; micro im-lang; dat $KHOA 0 2; sleep 0.5; dat $KHOA 0 4; sleep 8
  xet "Tắt rồi nổ máy lại liền: không nhắc" "khóa điện: 2@khóa điện: 4" "hỏi|gửi xe"
  $ADB shell "settings put global autokey_nhac_kinh 0"; micro im-lang; dat $KHOA 0 2; sleep 8
  xet "Đã tắt phần nhắc: im" "khóa điện: 2" "hỏi|gửi xe"
  $ADB shell "settings delete global autokey_nhac_kinh" >/dev/null; dat $KHOA 0 4; for v in 16 $NOC; do dat $KINH $v 0; done
}

cho_nho() { # chạm câu mẫu, thông báo trên thanh trạng thái
  $ADB shell "input keyevent HOME; sleep 1; am start -W -n $MAN_HINH >/dev/null"; micro im-lang
  an "Cài đặt" && thay "Nhắc khi quên đóng kính" && an "Ra lệnh giọng nói" && an ".*[Bb]ật điều hòa.*"; cho "Xe: |báo: " 60; sleep 1
  xet "Chạm câu mẫu “bật điều hòa”: máy làm luôn, khỏi nói" "chạm: .*bật điều hòa@gửi xe 0x15200510" ""
  $ADB shell "input keyevent HOME; sleep 1; cmd statusbar expand-notifications; sleep 2"
  thay "AutoKey đang chạy" && thay "Chạm để chọn việc cho nút vô lăng"; cham "Kéo thanh thông báo xuống: có tên AutoKey, chữ tiếng Việt" $?
  an "AutoKey đang chạy"; sleep 3; [[ $(dang_o) == *SettingsActivity* ]]; cham "...chạm vào là mở AutoKey" $? "$(dang_o)"; $ADB shell "cmd statusbar collapse; input keyevent HOME"
}

for p in ${@:3}; do $p; done; [ $# -lt 3 ] && { hoi_lai; theo_loi; nut_nao; mot_cau; nhac_kinh; cho_nho; }
$ADB shell "rm -r $T; for k in test_tieng autokey_voice_1 autokey_giong_noi autokey_cau; do settings delete global \$k; done" >/dev/null
[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong chỗ hỏng."; exit 1; }
