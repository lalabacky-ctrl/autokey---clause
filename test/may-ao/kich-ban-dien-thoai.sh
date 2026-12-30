#!/bin/bash
# Gửi mã khóa Gemini từ điện thoại: chụp màn hình xe, giải hình mã như máy ảnh điện thoại, mở trang, gửi mã; xe thử mã rồi tự đổi màn.
# Google là giả (GeminiGia). Dùng: kich-ban-dien-thoai.sh <python có zxing-cpp và pillow>
source "$(dirname "$0")/tay.sh"; PY=$1; NHA=/data/user_de/0/$APP/files; KHOA=ma-khoa-gia_0123456789-ABCDEFGHIJKLMNOP
TRANG=$(dirname "$0")/../../assets/dien-thoai.html
cho() { $ADB shell "for i in \$(seq 1 $(($1 * 2))); do $2 && exit 0; sleep 0.5; done; exit 1"; } # số giây, lệnh phải đúng
google() { $ADB shell "settings put global test_gemini '$1'"; }
quet() { # giải hình mã đang hiện ra IP, CONG, TRON (chuỗi trộn sau dấu #)
  local url; sleep 1; $ADB exec-out screencap -p > "$TAM/man.png"
  url=$("$PY" -c 'import sys, zxingcpp; from PIL import Image
r = zxingcpp.read_barcodes(Image.open(sys.argv[1]).convert("L")); print(r[0].text if r else "không thấy hình mã")' "$TAM/man.png")
  [[ $url =~ ^http://([0-9.]+):([0-9]+)/#([A-Za-z0-9_-]{76})$ ]] || { echo "$url"; return 1; }
  IP=${BASH_REMATCH[1]} CONG=${BASH_REMATCH[2]} TRON=${BASH_REMATCH[3]}
}
vao() { # đường dẫn, thân (nếu gửi): xe trả lời gì. Xem trang thì giữ máy thêm 2 giây: nc của Android mà cả hai bên cùng gác máy thì nó bỏ mất đoạn sau 4096 byte
  local cho="; sleep 2" hoi="GET $1 HTTP/1.1\r\nHost: xe\r\n\r\n"; [ $# = 1 ] || cho= hoi="POST $1 HTTP/1.1\r\nHost: xe\r\nContent-Type: text/plain;charset=UTF-8\r\nContent-Length: ${#2}\r\n\r\n$2"
  $ADB shell "(printf '$hoi'$cho) | toybox nc -w 5 -q 120 $IP $CONG 2>&1"
}
gui() { # mã khóa: trộn đúng cách trang trên điện thoại làm, gửi, in câu xe trả lời
  vao /gui "$("$PY" -c 'import base64, sys
p = base64.urlsafe_b64decode(sys.argv[2]); print("".join("%02x" % (ord(c) ^ p[i % len(p)]) for i, c in enumerate(sys.argv[1])))' "$1" "$TRON")" | sed '1,/^\r*$/d'
}
toi_gemini() { an "Cài đặt" && an "Ra lệnh giọng nói" && an "Gemini: hiểu câu lạ, trò chuyện"; }

$ADB shell "settings delete global autokey_gemini; rm -f $NHA/gemini; settings put global autokey_giong_noi xong; settings delete global autokey_giong_doc; rm -rf $NHA/giong-doc; settings delete global test_gemini
  svc wifi enable; input keyevent HOME; am force-stop $APP; am startservice -n $APP/.service.AutoKeyService; sleep 2; am start -W -n $MAN_HINH; logcat -c" >/dev/null
toi_gemini && thay "Cho điện thoại vào wifi “.+”.*"; cham "Mở Gemini: nói rõ điện thoại phải vào wifi nào" $?
loi=$(quet); quet; cham "Hình mã trên màn hình giải được" $? "$loi"
[ "$(vao / | sed '1,/^\r*$/d' | md5sum)" = "$(md5sum < "$TRANG")" ]; cham "Điện thoại mở được trang" $? "$(vao / | head -3)"
thay "Điện thoại đã vào, làm tiếp trên đó"; cham "Xe báo là điện thoại đã vào" $?
vao /gemini | grep -q "404" && vao /gui abcd | grep -q "Mã này chưa đúng" && [ "$(gia_tri gemini)" = null ]; cham "Hỏi bậy, gửi bậy: không cho gì, không lưu gì" $? "$(gia_tri gemini)"

google "400 API key not valid"; ra=$(gui $KHOA); [ "$ra" = "Mã khóa Gemini không dùng được. Chép lại cho đủ, hoặc tạo mã khác rồi gửi lại." ]; cham "Dán sai mã: điện thoại hiện lý do ngay" $? "$ra"
thay "Mã khóa Gemini không dùng được" && thay "Bỏ mã này" && thay "Thử lại"; cham "...màn hình xe cũng hiện" $?
google "im|im"; ra=$(gui $KHOA); [[ $ra == "Chưa thử được mã khóa: "*"Xe đã giữ mã, có mạng là tự thử lại."* ]]; cham "Gửi lúc mạng chập chờn: xe giữ mã, hẹn thử lại" $? "$ra"
google trong; cho 200 "[ \"\$(settings get global autokey_gemini)\" = co ]"; cham "...lát sau tự thử lại, không ai bấm gì" $? "$(gia_tri gemini)"
cho 20 "settings get global autokey_giong_doc | grep -qE '^(tai:|xong)'"; cham "Bật được là máy tự tải luôn giọng đọc" $? "$(gia_tri giong_doc)"
thay "Trò chuyện, trả lời thành tiếng" && thay "Tên, vai, văn phong"; cham "Bật được là màn hình tự đổi sang trang chỉnh Gemini" $?
! vao / | grep -q "200 OK"; cham "...và trang cho điện thoại đã đóng" $?

google "401|403|401|trong"; tat_gemini && thay "Lưu và thử" && quet; luc=$SECONDS; ra=$(gui $KHOA); [ "$ra" = ok ]; cham "Mã vừa tạo, Google chưa nhận: xe tự thử lại tới khi được ($((SECONDS - luc)) giây)" $? "$ra"
cu=$TRON; tat_gemini && thay "Mở máy ảnh trên điện thoại, quét hình này" && quet && [ "$TRON" != "$cu" ] && ! $ADB shell "[ -e $NHA/gemini ]"; cham "Tắt: xóa mã khỏi máy, hiện hình mã khác" $? "$(gia_tri gemini)"
$ADB shell input keyevent HOME; sleep 2; ra=$(gui $KHOA); [ "$ra" = ok ]; cham "Xe đang mở app khác mà điện thoại gửi: vẫn nhận" $? "$ra"
$ADB shell "am start -W -n $MAN_HINH" >/dev/null; thay "Trò chuyện, trả lời thành tiếng"; cham "...quay lại AutoKey là thấy đã bật" $?
[ "$($ADB shell "cat $NHA/gemini; stat -c ' %a %U' $NHA/gemini" | tr -d '\r\n')" = "$KHOA 600 system" ] && ! $ADB shell "settings list global; logcat -d" | grep -qE "$KHOA|$TRON"
cham "Mã khóa chỉ nằm trong file riêng, không lọt vào cài đặt chung hay nhật ký" $? "$($ADB shell "ls -l $NHA/gemini")"

google "401|401|trong"; tat_gemini && an "Dán hoặc gõ mã khóa vào đây" && phim && go "$KHOA" && an "Lưu và thử" && thay "Đang thử mã khóa…" && cho 15 "dumpsys input_method | grep -q mInputShown=false"; cham "Không có điện thoại thì gõ thẳng: bàn phím tự cất, thấy ngay là đang thử" $? "$(gia_tri gemini)"
cho 100 "[ \"\$(settings get global autokey_gemini)\" = co ]"; thay "Trò chuyện, trả lời thành tiếng"; cham "...Google nhận là bật" $? "$(gia_tri gemini)"

tat_gemini; thay "Lưu và thử"; $ADB shell svc wifi disable; thay "Xe chưa vào wifi nào" && thay "Cho xe vào wifi.*"; cham "Xe không có wifi: nói rõ phải làm gì" $?
an "Mở cài đặt wifi.*" && sleep 2 && [[ $(dang_o) == *Wifi* ]]; cham "Có nút mở thẳng cài đặt wifi" $? "$(dang_o)"
$ADB shell "input keyevent BACK; svc wifi enable"; cho 60 "ip -4 addr show wlan0 | grep -q inet"; thay "Cho điện thoại vào wifi.*" && quet; cham "Vào wifi rồi thì hình mã tự hiện ra" $?

google 401; luc=$SECONDS; gui $KHOA > "$TAM/ra" & doi=$!; thay "Đang thử mã khóa…" && thay "Mã vừa tạo thì Google cần chừng một phút.*"; cham "Trong lúc chờ Google: màn hình nói rõ là đang chờ gì" $?
wait $doi; ra=$(cat "$TAM/ra"); [[ $ra == "Mã khóa Gemini không dùng được."* ]] && [ $((SECONDS - luc)) -ge 60 ]; cham "Chờ hơn một phút Google vẫn chê: báo hỏng ($((SECONDS - luc)) giây)" $? "$ra"

! sap; cham "Không sập, không treo" $? "$(sap | head -2)"
$ADB shell "for k in autokey_gemini autokey_giong_doc test_gemini; do settings delete global \$k; done; rm -rf $NHA/gemini $NHA/giong-doc; input keyevent HOME" >/dev/null
[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong chỗ hỏng."; exit 1; }
