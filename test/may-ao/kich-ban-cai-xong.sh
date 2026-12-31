#!/bin/bash
# Như người vừa cài lần đầu: máy trắng, không bấm gì. Bộ nghe thật (30 MB) phải tự tải, nút trò chuyện phải nói được liền.
# Rồi tới lúc mất mạng, lúc bị tắt ngang, và lúc chủ xe đã tự chọn. Máy ảo phải có mạng.
# Dùng: kich-ban-cai-xong.sh <APK giả lập> <thư mục tiếng nói>
source "$(dirname "$0")/tay.sh"
NHA=/data/user_de/0/$APP/files; MANG=$NHA/giong-noi
cho() { $ADB shell "for i in \$(seq 1 $(($1 * 2))); do $2 && exit 0; sleep 0.5; done; exit 1"; } # số giây, lệnh phải đúng
trang() { # như máy chưa cài bao giờ
  $ADB shell "for k in \$(settings list global | grep -o '^autokey_[^=]*'); do settings delete global \$k; done; kill -9 \$(pidof $APP:autokey_noi) \$(pidof $APP:autokey) 2>/dev/null
    sleep 1; rm -rf $MANG $NHA/giong-doc $NHA/gemini; input keyevent HOME" >/dev/null
}
may_len() { $ADB shell "cmd activity broadcast -a android.intent.action.BOOT_COMPLETED -n $APP/vn.cockpit.keyhook.WakeReceiver" >/dev/null; }
mang() { $ADB shell "svc wifi $1; svc data $1"; } # enable, disable
DK=$(mktemp); echo "0 0" > "$DK"; python3 "$(dirname "$0")/mang-cham.py" 8899 "$DK" & MC=$!; trap 'kill $MC $TAY_PID 2>/dev/null; rm -rf "$DK" "$TAM"; $ADB shell "rm -f /data/local/tmp/tay.jar; settings put global http_proxy :0"' EXIT
qua_cong() { echo "$1 $2" > "$DK"; $ADB shell "settings put global http_proxy 10.0.2.2:8899"; } # KB mỗi giây, cứ mấy KB thì đứt; 0 là không
di_thang() { # máy chủ chạy bài này mà phải qua cổng mới ra mạng được thì máy ảo cũng vậy
  if [ -n "$HTTPS_PROXY" ]; then qua_cong 0 0; return; fi
  $ADB shell "settings put global http_proxy :0; for k in http_proxy global_http_proxy_host global_http_proxy_port global_http_proxy_exclusion_list; do settings delete global \$k; done" >/dev/null
}
XONG="[ \"\$(settings get global autokey_giong_noi)\" = xong ]"
phan_tram() { gia_tri giong_noi | grep -oP '^tai:\K[0-9]+'; }
mo() { $ADB shell "am start -W -n $MAN_HINH >/dev/null"; }

$ADB shell "logcat -c; mkdir -p $NHA/tieng"; $ADB push -q "$2/." $NHA/tieng/; $ADB shell "chown -R system:system $NHA/tieng; restorecon -R $NHA"

# ---- cài lên máy trắng, mạng chậm vừa phải để còn kịp nhìn ----
trang; qua_cong 800 0; $ADB install -r "$1" >/dev/null
cho 90 "settings get global autokey_giong_noi | grep -q ^tai:"; cham "Vừa cài xong, không bấm gì: máy tự tải bộ nghe" $? "$(gia_tri giong_noi)"
mo; thay "Nút trò chuyện  ·  đang tải giọng nói [0-9]+%"; cham "Mở AutoKey ra thấy đang tải tới đâu" $?
[ "$(gia_tri voice_1)" = null ]; cham "Chưa tải xong thì chưa giành nút của xe" $? "$(gia_tri voice_1)"
cho 60 "p=\$(settings get global autokey_giong_noi); [ \"\${p#tai:}\" -ge 20 ] 2>/dev/null"; cu=$(phan_tram)
$ADB shell "kill -9 \$(pidof $APP:autokey_noi)"; sleep 1; may_len; it=100
for i in $(seq 1 12); do sleep 0.5; moi=$(phan_tram); [ -n "$moi" ] && [ "$moi" -lt "$it" ] && it=$moi; done
[ -n "$cu" ] && [ "$it" -ge "$cu" ]; cham "Tắt máy lúc đang tải ${cu}%: lên lại thì tải tiếp, không tải lại từ đầu" $? "tụt về $it%, đang ghi: $(gia_tri giong_noi)"
qua_cong 0 3000 # xe chạy ngoài đường, sóng chập chờn
$ADB shell "for i in \$(seq 1 300); do case \"\$(settings get global autokey_giong_noi)\" in xong) exit 0;; loi*) exit 1;; esac; sleep 0.5; done; exit 1"
cham "Mạng cứ 3 MB lại đứt một lần: vẫn tải một mạch tới xong" $? "$(gia_tri giong_noi)"
cho 400 "$XONG"; cham "Tải xong bộ nghe" $? "$(gia_tri giong_noi)"; di_thang
[ "$(gia_tri voice_1)" = nghe_lenh ]; cham "Nút trò chuyện tự thành ra lệnh giọng nói" $? "$(gia_tri voice_1)"
$ADB shell logcat -d -v raw | grep -q "^báo: Bấm nút trò chuyện rồi nói, ví dụ"; cham "Có báo cho người lái biết bấm gì, nói gì" $?
thay "Nút trò chuyện  ·  bấm 1 lần" && thay "Ra lệnh giọng nói" && thay ".*Bấm nút trò chuyện rồi nói, ví dụ “bật điều hòa”.*"; cham "Màn hình đang mở cũng đổi theo" $?
$ADB shell "input keyevent HOME; settings put global test_tieng $NHA/tieng/bat-may-lanh.wav; logcat -c"; bam $NOI 1
cho 200 "logcat -d -v raw | grep -q 'gửi xe 0x15200510'"; cham "Bấm nút, nói “bật máy lạnh”: xe làm" $? "$($ADB shell logcat -d -v raw | grep -E '^(nghe:|thẻ|báo:)' | tail -3 | tr '\n' ' ')"

# ---- lúc cài không có mạng ----
trang; mang disable; cho 30 "dumpsys connectivity | grep -q 'default network: none'"; may_len
cho 90 "settings get global autokey_giong_noi | grep -q ^loi:"; [ "$(gia_tri giong_noi)" = "loi:không có mạng" ]; cham "Không có mạng: ghi rõ lý do" $? "$(gia_tri giong_noi)"
mo; thay "Nút trò chuyện  ·  chưa tải được giọng nói" && an "Cài đặt" && an "Ra lệnh giọng nói" && thay "Không có mạng. Lát nữa máy tự tải lại."; cham "Màn hình nói rõ, và hứa tự tải lại" $?
$ADB shell "input keyevent HOME; settings put global autokey_mode_1 nghe_lenh; logcat -c"; bam $MODE 1
cho 40 "logcat -d -v raw | grep -q 'thẻ giọng nói: Đang tải bộ nghe'"; cham "Bấm nút ra lệnh lúc chưa có bộ nghe: báo đang tải, không đuổi ai vào cài đặt" $? "$($ADB shell logcat -d -v raw | grep -E '^(thẻ|báo:)' | tail -3 | tr '\n' ' ')"
$ADB shell "settings delete global autokey_mode_1" >/dev/null; luc=$SECONDS; mang enable
cho 600 "$XONG"; cham "Có mạng lại: $((SECONDS - luc)) giây sau tự tải xong, không ai bấm gì" $? "$(gia_tri giong_noi)"

# ---- chủ xe đã tự chọn việc cho nút trò chuyện ----
$ADB shell "settings delete global autokey_giong_noi; settings put global autokey_voice_1 mac_dinh" >/dev/null; may_len; cho 120 "$XONG"
[ "$(gia_tri voice_1)" = mac_dinh ]; cham "Chủ xe đã chọn để như xe: không giành nút" $? "$(gia_tri voice_1)"
$ADB shell "for n in 1 2 3 giu; do settings delete global autokey_voice_\$n; done" >/dev/null; may_len; cho 20 "[ \"\$(settings get global autokey_voice_1)\" = nghe_lenh ]"
cham "Đã tải từ bản trước mà chưa gán nút nào: tự gán" $? "$(gia_tri voice_1)"
trang; $ADB shell "settings put global autokey_tu_cap_nhat 0"; may_len; mo; sleep 8
[ "$(gia_tri giong_noi)" = null ]; cham "Tắt “Tự tải bản mới”: không tự tải gì" $? "$(gia_tri giong_noi)"
an "Nút trò chuyện.*" && an "Bấm 1 lần.*" && an "Ra lệnh giọng nói" && thay "Đang tải  ·  [0-9]+%|.*Đã sẵn sàng"; cham "...nhưng chọn “Ra lệnh giọng nói” cho nút thì tải ngay, khỏi bấm thêm" $? "$(gia_tri giong_noi)"
cho 400 "$XONG" && thay ".*Đã sẵn sàng"; cham "...và tải tới xong" $? "$(gia_tri giong_noi)"

! sap; cham "Không sập, không treo" $? "$(sap | head -2)"
$ADB shell "for k in test_tieng autokey_voice_1; do settings delete global \$k; done; rm -rf $NHA/tieng; input keyevent HOME" >/dev/null
[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong chỗ hỏng."; exit 1; }
