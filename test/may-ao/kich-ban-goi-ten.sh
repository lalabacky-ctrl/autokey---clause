#!/bin/bash
# Thử gọi tên là nghe ("Bống ơi") trên máy ảo đã cài bản giả lập và app giả test.youtube (app-nhac/build.sh):
# kich-ban-goi-ten.sh <thư mục mô hình> <thư mục tiếng nói>
# Lúc chờ gọi tên thì micro của máy ảo mở thật, chỉ tiếng nghe được là lấy trong file, xem TiengGia.
ADB=$ANDROID_HOME/platform-tools/adb
APP=com.flyme.auto.keyserver; NOI=$APP:autokey_noi
NHA=/data/user_de/0/$APP/files
hong=0; NGHI=${NGHI:-15} # nghe xong một câu lạ thì chờ chừng này (giây)
MOI="logcat -c; log -t AutoKeyThu ==moi=="
SAP="Process: com.flyme.auto.keyserver|Fatal signal.*(keyserver|autokey)|ANR in com.flyme"
nk() { $ADB logcat -d -v ${1:-raw} | awk '/==moi==/{s="";next}{s=s $0 "\n"}END{printf "%s", s}'; }
dat() { if [ -z "$2" ]; then echo "ĐẠT   $1"; else echo "HỎNG  $1 | $2"; hong=$((hong + 1)); fi; }
cho() { # chuỗi phải có trong nhật ký, chờ lâu nhất (giây)
  $ADB shell "for i in \$(seq 1 ${2:-60}); do logcat -d -v brief | tac | sed '/==moi==/q' | grep -qE '$1' && exit 0; sleep 1; done; exit 1"
}
thieu() { for m in "$@"; do grep -qE "$m" <<<"$log" || echo -n " thiếu: $m"; done; }
thua() { grep -m1 -E "$1|$SAP" <<<"$log" | sed 's/^/ không được có: /'; }
phat() { $ADB shell "settings put global test_goi '$NHA/tieng/$1.wav|-'"; } # tiếng lọt vào micro lúc đang chờ gọi tên
# Máy ảo không có KVM giải một tiếng mất hàng chục giây, lúc đó gọi là sót: gọi lại vài lần như người thật.
goi() { for _ in 1 2 3 4; do phat $1; cho "$GOI" ${CHO:-30} && return; done; }
DANG="chờ gọi tên: đang nghe"; GOI="có người gọi tên"
giu_mic() { $ADB shell dumpsys media.audio_flinger | grep -A4 "Input thread" | grep -c "Standby: no"; }

$ADB shell "mkdir -p $NHA/giong-noi $NHA/tieng" && $ADB push -q "$1/." $NHA/giong-noi/ && $ADB push -q "$2/." $NHA/tieng/
$ADB shell "chown -R system:system $NHA/giong-noi $NHA/tieng; restorecon -R $NHA; pm grant test.youtube android.permission.RECORD_AUDIO
  settings put global autokey_giong_noi xong; settings put global test_goi -; settings put global test_tieng $NHA/tieng/im-lang.wav
  settings delete global autokey_goi_ten; settings delete global autokey_gemini_ten; input keyevent WAKEUP
  p=\$(pidof $NOI) && kill -9 \$p" >/dev/null 2>&1
may_len() { $ADB shell "cmd activity broadcast -a android.intent.action.BOOT_COMPLETED -n $APP/vn.cockpit.keyhook.WakeReceiver >/dev/null"; }

$ADB shell "$MOI"; may_len; sleep 8; log=$(nk)
dat "Mặc định tắt: máy lên không mở micro, không giữ tiến trình nào" "$(thua "chờ gọi tên")$($ADB shell pidof $NOI | sed 's/^/ còn chạy: /')"

$ADB shell "settings put global autokey_goi_ten 1; $MOI"; may_len; cho "$DANG"; log=$(nk)
dat "Bật rồi thì máy lên là chờ gọi tên" "$(thieu "$DANG")"

$ADB shell "$MOI"; phat goi-nguoi-khac; cho "phát .*goi-nguoi-khac" 20; sleep $NGHI; log=$(nk)
dat "Gọi người khác, nói chuyện thường: im, không ghi lại chữ nào" "$(thieu "phát .*goi-nguoi-khac")$(thua "$GOI|thẻ giọng nói|nghe: |[Mm]ẹ ơi|ăn cơm")"

$ADB shell "settings put global test_tieng $NHA/tieng/bat-may-lanh.wav; $MOI"; goi goi-ten; cho "Giọng nói: " 200; cho "Xe: điều hòa bật" 20; log=$(nk)
dat "“Bống ơi”, chờ bíp, “bật máy lạnh”: làm y như bấm nút" "$(thieu "$GOI\$" "Giọng nói: Bật điều hòa" "Xe: điều hòa bật")$(thua "nói luôn lệnh")"
$ADB shell "$MOI"; cho "$DANG" 90; log=$(nk); dat "...làm xong thì chờ gọi tiếp" "$(thieu "$DANG")"

$ADB shell "$MOI"; goi goi-ten-lenh; cho "Giọng nói: " 200; log=$(nk)
dat "“Bống ơi bật máy lạnh” một hơi: làm luôn, khỏi bíp" "$(thieu "nói luôn lệnh" "Giọng nói: Bật điều hòa")"
$ADB shell "$MOI"; cho "$DANG" 90; sleep 2

# App khác mở micro: Android phải đưa cho nó liền, mình thì lùi ra rồi tự quay lại.
$ADB shell "$MOI; am startservice -n test.youtube/test.nhac.Player -a thu >/dev/null"; cho "thu xong" 40; cho "$DANG" 60; log=$(nk)
dat "App khác mở micro lúc đang chờ: nó thu được trọn, mình nhường" "$(thieu "test.youtube thu: dang thu" "thu xong: du tieng" "chờ gọi tên: (nhường|mất) micro")$(awk '/thu: dang thu/{exit} /gọi tên/' <<<"$log" | sed 's/^/ chưa ai lấy mà đã: /')"
dat "...nó xong thì tự chờ gọi tiếp" "$(awk '/thu xong/{p=1} p' <<<"$log" | grep -q "$DANG" || echo "không nghe lại")"

$ADB shell "$MOI; input keyevent SLEEP"; cho "nhường micro, màn hình tắt" 20; sleep 1; log=$(nk)
dat "Màn hình tắt: đóng micro cho máy ngủ" "$(thieu "nhường micro, màn hình tắt")$([ "$(giu_mic)" = 0 ] || echo " micro còn mở")"
$ADB shell "$MOI; input keyevent WAKEUP; input keyevent MENU"; cho "$DANG" 30; log=$(nk); dat "...sáng lại thì chờ tiếp" "$(thieu "$DANG")"

cu=$($ADB shell pidof $NOI)
$ADB shell "$MOI; kill -9 $cu"; cho "$DANG" 90; log=$(nk); moi=$($ADB shell pidof $NOI)
dat "Phần giọng nói bị tắt ngang: Android gọi dậy, chờ gọi tiếp" "$(thieu "$DANG")$([ -n "$moi" ] && [ "$moi" != "$cu" ] || echo " tiến trình: $cu → $moi")"

phat goi-nguoi-khac; sleep $((NGHI + 30)) # nghe một câu cho nó mở bộ nghe ra đã
ve() { $ADB shell "cat /proc/$1/stat" | awk '{print $14 + $15}'; } # chip đã dùng, tính bằng 1/100 giây
t=$(ve $moi); sleep 30; t=$(($(ve $moi) - t)); echo "      để yên 30 giây tốn $((t / 30)).$((t % 30 * 10 / 30))% một nhân, bộ nhớ $($ADB shell dumpsys meminfo $moi | awk '/TOTAL:/{print int($2/1024)}') MB"

$ADB shell "$MOI; settings put global autokey_goi_ten 0"; cho "chờ gọi tên: tắt" 15; sleep 4; log=$(nk)
dat "Tắt trong Cài đặt: nhả micro liền, trả hết bộ nhớ" "$(thieu "chờ gọi tên: tắt")$($ADB shell pidof $NOI | sed 's/^/ còn chạy: /')$([ "$(giu_mic)" = 0 ] || echo " micro còn mở")"
sleep 15; dat "...và không tự sống dậy" "$($ADB shell pidof $NOI | sed 's/^/ còn chạy: /')"

$ADB shell "settings delete global autokey_goi_ten; settings delete global test_goi; settings delete global test_tieng; settings delete global autokey_giong_noi; rm -rf $NHA/tieng" >/dev/null
[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong tình huống hỏng."; exit 1; }
