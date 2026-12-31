#!/bin/bash
# Thử cập nhật trên máy ảo: tự tải, bấm mới cài, và những lúc mạng hỏng, file hỏng, bị tắt ngang.
# Máy ảo phải chạy với -writable-system và đã adb root. Dùng: kich-ban-cap-nhat.sh <thư mục của cap-nhat/build.sh> <thư mục mô hình>
D=$(realpath "$1"); ADB=$ANDROID_HOME/platform-tools/adb
APP=com.flyme.auto.keyserver; KHO=/data/user_de/0/$APP/files/cap-nhat; VIEC=1263827491
so() { grep -oP '"versionCode": \K[0-9]+' "$D/$1/phien-ban.json"; }
CU=$(so cu); MOI=$(so moi)
hong=0
cham() { if [ "$2" = 0 ]; then echo "ĐẠT   $1"; else echo "HỎNG  $1 | $3"; hong=$((hong + 1)); fi; }

echo > "$D/kieu"
python3 "$(dirname "$0")/cap-nhat/may-chu.py" "$D" > "$D/may-chu.log" 2>&1 & may_chu=$!
CA=/system/etc/security/cacerts/$(openssl x509 -subject_hash_old -noout -in "$D/ca/ca.pem").0
dung_gio() { $ADB shell "date -u $(date -u +%m%d%H%M%Y.%S) >/dev/null; settings put global auto_time 1"; }
trap 'kill $may_chu; dung_gio; $ADB shell "rm -f $CA /data/local/tmp/cu.apk /data/local/tmp/chiem-cho; setprop pm.dexopt.install speed-profile"' EXIT
$ADB shell "mount -o rw,remount / 2>/dev/null; rm -f /data/local/tmp/chiem-cho"; $ADB push -q "$D/ca/ca.pem" "$CA" # lần trước bị dừng ngang thì file chiếm chỗ còn nằm lại
$ADB shell "chmod 644 $CA; setprop pm.dexopt.install extract" # cài nhanh, khỏi biên dịch
$ADB push -q "$D/cu/AutoKey.apk" /data/local/tmp/cu.apk
NGHE=${KHO%/*}/giong-noi; $ADB shell mkdir -p $NGHE; $ADB push -q "$2/." $NGHE/ # có sẵn bộ nghe, kẻo nó tự tải chen vào giữa bài thử
$ADB shell "chown -R system:system $NGHE; restorecon -R $NGHE; settings put global autokey_giong_noi xong" >/dev/null

dua() { for noi in a b; do cp "$D/$1/AutoKey.apk" "$D/$1/phien-ban.json" "$D/www/$noi/"; done; }
# Quay về bản cũ, chưa tải gì. Trục trặc nào thì ghi trong $1, tự cập nhật bật (1) hay tắt (0) là $2.
bat_dau() {
  echo hong > "$D/kieu"
  $ADB shell "settings put global autokey_tu_cap_nhat $2; settings delete global autokey_nhat_ky; pm install -r -d /data/local/tmp/cu.apk
    for i in \$(seq 1 20); do [ -n \"\$(pidof $APP)\" ] && break; sleep 0.5; done; sleep 3; rm -f $KHO/*
    rm -f /data/user_de/0/$APP/shared_prefs/cap_nhat.xml /data/user_de/0/$APP/shared_prefs/da_nhac.xml; kill -9 \$(pidof $APP:autokey); sleep 1" >/dev/null 2>&1
  echo "$1" > "$D/kieu"; : > "$D/may-chu.log"
}
hen() { $ADB shell "cmd jobscheduler run -f $APP $VIEC" >/dev/null 2>&1; } # như Android gọi theo hẹn
may_len() { $ADB shell "cmd activity broadcast -a android.intent.action.BOOT_COMPLETED -n $APP/vn.cockpit.keyhook.WakeReceiver" >/dev/null; }
cho() { $ADB shell "for i in \$(seq 1 $1); do $2 && exit 0; sleep 0.5; done; exit 1"; } # số lần xem, lệnh phải đúng
ban() { $ADB shell dumpsys package $APP | grep -m1 -oP 'versionCode=\K[0-9]+'; }
cham_chu() { # chờ trên màn hình có đúng chữ này rồi chạm vào
  $ADB shell "for i in \$(seq 1 10); do rm -f /data/local/tmp/ui.xml; uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1
      set -- \$(grep -s -o 'text=\"$1\"[^>]*' /data/local/tmp/ui.xml | head -1 | grep -o 'bounds=.*' | tr -c '0-9\n' ' ')
      [ -n \"\$4\" ] && input tap \$(((\$1 + \$3) / 2)) \$(((\$2 + \$4) / 2)) && exit 0
    done; exit 1"
}
mo_man_hinh() { $ADB shell "am start -W -n $APP/vn.cockpit.keyhook.SettingsActivity >/dev/null"; }
dang_mo() { cho 40 "dumpsys activity activities | grep mResumedActivity | grep -q SettingsActivity"; }
co() { $ADB shell ls $KHO | tr -d '\r' | tr '\n' ' '; }
nhat_ky() { $ADB shell settings get global autokey_nhat_ky | grep .; }
day_may() { # chiếm chỗ tới khi app chỉ còn chừng này MB để ghi. Ngoài ra ext4 còn giữ riêng 16 MB
  $ADB shell "set -- $1 \$(df -k /data | tail -1); fallocate -l \$((\$5 - (\$1 + 16) * 1024))k /data/local/tmp/chiem-cho"
}

dua moi; bat_dau "" 1; hen
cho 300 "[ -f $KHO/$MOI.apk ]"; cham "Có bản mới: tự tải về" $? "đang có: $(co)"
[ "$(ban)" = "$CU" ]; cham "Tải xong chưa cài, chờ bấm" $? "đang chạy bản $(ban)"
nhac() { $ADB shell logcat -d | grep -c "báo: AutoKey có bản mới"; }
$ADB shell logcat -c; phim=$($ADB shell pidof $APP); may_len; cho 60 "logcat -d | grep -q 'báo: AutoKey có bản mới'"; cham "Máy lên: nhắc có bản mới" $?
may_len; sleep 20; [ "$(nhac)" = 1 ]; cham "Máy lên lần nữa: không nhắc lại bản đó" $? "$(nhac) lần"
[ "$(ban)" = "$CU" ] && [ "$phim" = "$($ADB shell pidof $APP)" ]; cham "Máy lên không tự cài, phần phím vẫn chạy" $? "bản $(ban)"
$ADB shell setprop pm.dexopt.install speed-profile # như máy thật: cài xong còn biên dịch
mo_man_hinh; cham_chu "Có bản mới" && cham_chu "Cài ngay"; cho 60 "[ -z \"\$(pidof $APP)\" ]"; luc=$SECONDS
cho 80 "[ -n \"\$(pidof $APP)\" ]"; cham "Bấm Cài ngay: cài, phần phím tự sống lại sau $((SECONDS - luc)) giây" $? "phần phím chưa chạy"
$ADB shell "setprop pm.dexopt.install extract"
[ "$(ban)" = "$MOI" ]; cham "Đã là bản mới" $? "đang chạy bản $(ban)"
cho 20 "settings get global autokey_nhat_ky | grep -q 'Bắt đầu chạy bản $MOI'"; cham "Nhật ký ghi bản đang chạy" $? "$(nhat_ky | tail -1)"
cho 20 "[ -z \"\$(ls $KHO)\" ]"; cham "Dọn file đã cài" $? "còn: $(co)"

bat_dau a-hong 1; hen
cho 300 "[ -f $KHO/$MOI.apk ]"; cham "Chỗ hỏi đầu bị chặn: lấy ở chỗ sau" $? "đang có: $(co)"

bat_dau hong 1; hen; sleep 4
$ADB shell dumpsys jobscheduler | grep -A40 "JOB #1000/$VIEC" | grep -m1 "Run time" | grep -q "earliest=+[0-9]*s"
cham "Không có mạng: vài giây sau tự hỏi lại" $? "$($ADB shell dumpsys jobscheduler | grep -A40 "JOB #1000/$VIEC" | grep -m1 "Run time")"
echo > "$D/kieu"; cho 300 "[ -f $KHO/$MOI.apk ]"; cham "Có mạng lại thì tự tải, không cần ai bấm" $? "đang có: $(co)"

bat_dau "" 1; $ADB shell "settings put global auto_time 0; date -u 010100002020 >/dev/null"; hen; sleep 5
[ -z "$(co | sed 's/phien-ban.json.moi //')" ]; cham "Giờ trên máy sai: chưa tải gì" $? "đang có: $(co)"
dung_gio; cho 300 "[ -f $KHO/$MOI.apk ]"; cham "Giờ đúng lại thì tự tải" $? "đang có: $(co)"

bat_dau dut 1; hen
cho 300 "[ -f $KHO/$MOI.apk ]"; khuc=$(grep -c "AutoKey.apk.*bytes=[1-9]" "$D/may-chu.log"); [ -n "$($ADB shell ls $KHO/$MOI.apk 2>/dev/null)" ] && [ "$khuc" -ge 5 ]
cham "Mạng cứ 3 MB lại đứt một lần: tải tiếp $khuc khúc, tới xong" $? "đang có: $(co), $(tail -3 "$D/may-chu.log" | tr '\n' ' ')"

bat_dau cham 1; hen
cho 20 "[ -f $KHO/$MOI.dang-tai ]"; sleep 4; $ADB shell "kill -9 \$(pidof $APP:autokey)"; echo > "$D/kieu"
cho 300 "[ -f $KHO/$MOI.apk ]" && grep -q "AutoKey.apk.*bytes=[1-9]" "$D/may-chu.log"
cham "Bị tắt ngang lúc đang tải: tự tải tiếp, không tải lại từ đầu" $? "đang có: $(co), $(tail -3 "$D/may-chu.log" | tr '\n' ' ')"

bat_dau "" 1; day_may 10; hen; sleep 8
[ "$(co)" = "phien-ban.json " ] && ! grep -q AutoKey.apk "$D/may-chu.log"; cham "Máy gần hết chỗ: không tải, chừa lại cho xe" $? "đang có: $(co)"
$ADB shell rm /data/local/tmp/chiem-cho
cho 300 "[ -f $KHO/$MOI.apk ]"; cham "Có chỗ lại thì tự tải" $? "đang có: $(co)"
mo_man_hinh; cham_chu "Có bản mới"; sleep 3; day_may 3; phim=$($ADB shell pidof $APP); cham_chu "Cài ngay"
cho 30 "settings get global autokey_nhat_ky | grep -q 'Không cài được bản $MOI: máy hết chỗ trống'"; cham "Máy hết chỗ lúc cài: nhật ký ghi lại, nói rõ lý do" $? "$(nhat_ky | tail -1)"
$ADB shell rm /data/local/tmp/chiem-cho
[ "$(ban)" = "$CU" ] && [ "$phim" = "$($ADB shell pidof $APP)" ]; cham "Hết chỗ thì phần phím vẫn chạy như không có gì" $? "bản $(ban)"
cham_chu "Cài ngay"; cho 60 "dumpsys package $APP | grep -q versionCode=$MOI"; cham "Có chỗ lại, bấm lần nữa là cài được" $? "bản $(ban), $(nhat_ky | tail -1)"

bat_dau "" 0; hen; may_len; sleep 5
[ "$(ban)" = "$CU" ] && ! grep -q apk "$D/may-chu.log"; cham "Tắt tự tải: không tải, không cài" $? "bản $(ban), $(cat "$D/may-chu.log")"

bat_dau "" 0
$ADB shell setprop pm.dexopt.install speed-profile; mo_man_hinh
cham_chu "Cài đặt" && cham_chu "Cập nhật" && cham_chu "Cập nhật ngay" && cho 60 "dumpsys package $APP | grep -q versionCode=$MOI"
cham "Đang tắt tự tải mà bấm cập nhật: cài liền" $? "bản $(ban)"
cho 60 "[ -n \"\$(pidof $APP)\" ]"; cham "Còn đang biên dịch, phần phím đã chạy lại" $? "phần phím chưa chạy"
# Biên dịch xong Android tắt app lần nữa: sau lần đó màn hình mới được mở lại.
cho 200 "[ -z \"\$(pidof dex2oat)\" ]"; sleep 2; dang_mo && sleep 3 && dang_mo && [ "$(ban)" = "$MOI" ]
cham "Cài xong hẳn thì tự mở lại màn hình, phần phím vẫn chạy" $? "bản $(ban)"
$ADB shell setprop pm.dexopt.install extract

bat_dau "" 1; hen; cho 300 "[ -f $KHO/$MOI.apk ]"; mo_man_hinh
cham_chu "Có bản mới" && cham_chu "Cài ngay" && cho 60 "dumpsys package $APP | grep -q versionCode=$MOI"
cham "Tải sẵn rồi, bấm Có bản mới rồi Cài ngay: cài liền" $? "bản $(ban)"

co_hen() { $ADB shell dumpsys jobscheduler | grep "JOB #1000/$VIEC" | grep -q .; }
bat_dau hong 1; mo_man_hinh
cham_chu "Cài đặt" && cham_chu "Cập nhật" && cham_chu "Tự tải bản mới" && cho 20 "[ \$(settings get global autokey_tu_cap_nhat) = 0 ]" && sleep 1 && ! co_hen
cham "Chạm dòng Tự tải bản mới: tắt, thôi hẹn giờ" $? "đang là $($ADB shell settings get global autokey_tu_cap_nhat)"
cham_chu "Tự tải bản mới" && cho 20 "[ \$(settings get global autokey_tu_cap_nhat) = 1 ]" && sleep 1 && co_hen
cham "Chạm lần nữa: bật lại, có hẹn giờ" $? "đang là $($ADB shell settings get global autokey_tu_cap_nhat)"

dua la; bat_dau "" 1; hen; cho 300 "[ -f $KHO/$MOI.apk ]"
phim=$($ADB shell pidof $APP); mo_man_hinh; cham_chu "Có bản mới" && cham_chu "Cài ngay"
cho 30 "settings get global autokey_nhat_ky | grep -qE 'Không cài được bản $MOI: (file cài bị hỏng hoặc sai khóa ký|bản này không hợp với bản đang có trên máy)'"; cham "File ký bằng khóa lạ: Android không cho cài, nhật ký nói rõ lý do" $? "$(nhat_ky | tail -1)"
[ "$(ban)" = "$CU" ] && [ "$phim" = "$($ADB shell pidof $APP)" ]; cham "Cài không được thì phần phím vẫn chạy như không có gì" $? "bản $(ban)"

bat_dau hong 1
[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong tình huống hỏng."; exit 1; }
