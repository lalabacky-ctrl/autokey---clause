#!/bin/bash
# Khởi động lại máy ảo thật sự, chấm xem app chọn ở ô "Lúc máy lên" có tự mở không, có mở lại lung tung không, và có chào một lần không.
# Máy ảo đã cài bản xe giả. Mất chừng một phút, không có KVM thì vài phút.
ADB=$ANDROID_HOME/platform-tools/adb
APP=com.flyme.auto.keyserver; CLOCK=com.android.deskclock
hong=0
dang_o() { timeout 10 $ADB shell dumpsys activity activities 2>/dev/null | grep -m1 mResumedActivity; }
cham() { if [ "$2" = 0 ]; then echo "ĐẠT   $1"; else echo "HỎNG  $1 | đang ở: $(dang_o)"; hong=$((hong + 1)); fi; }

# Android gom cài đặt vài giây mới ghi xuống máy: khởi động lại liền là mất cái vừa đặt.
$ADB shell "settings delete global autokey_nhat_ky; settings put global autokey_chao 1; settings delete global autokey_chao_luc; settings put global autokey_khoi_dong app:$CLOCK/com.android.deskclock.DeskClock
  sleep 3; sync" >/dev/null
timeout 60 $ADB reboot; timeout 60 $ADB wait-for-disconnect
len=0
for _ in $(seq 1 300); do [ "$(timeout 5 $ADB shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && len=1 && break; sleep 2; done
if [ $len = 0 ]; then # đừng treo cả tiếng: ghi lại xem máy ảo chết hay app làm kẹt
  echo "HỎNG  Khởi động lại mà máy không lên"; timeout 10 $ADB devices; timeout 10 $ADB shell "getprop | grep -E 'boot|svc.zygote|svc.surfaceflinger'"
  timeout 20 $ADB logcat -d -v time -b main,system,crash 2>/dev/null | grep -E "AndroidRuntime|Fatal signal|ANR in|Watchdog|AutoKey" | tail -60; exit 1
fi
for _ in $(seq 1 90); do dang_o | grep -q $CLOCK && break; sleep 2; done
sleep 10 # màn hình chính lên trễ thì cũng đã lên
dang_o | grep -q $CLOCK; cham "Máy vừa lên: app đã chọn tự mở ra và còn nguyên đó" $?
$ADB shell settings get global autokey_nhat_ky | grep -q "Máy lên → Mở"; cham "Nhật ký ghi lại lúc tự mở" $?

for _ in $(seq 1 30); do $ADB shell logcat -d -v raw | grep -q "^chào: " && break; sleep 2; done
$ADB shell settings get global autokey_nhat_ky | grep -q "Lên xe, chào, ngoài trời 31 độ"; cham "Máy lên thì chào, đọc được nhiệt độ ngoài trời của xe" $?
$ADB shell logcat -d -v raw | grep -qE "^chào: (Chào buổi [a-zàâáảãạăắằẳẵặấầẩẫậéèẻẽẹêếềểễệíìỉĩịóòỏõọôốồổỗộơớờởỡợúùủũụưứừửữựýỳỷỹỵđ]+, c|C)húc đi đường bình an"; cham "...nói thành tiếng câu có sẵn, không cần mạng, không cần Gemini" $?

$ADB root >/dev/null; sleep 3; $ADB wait-for-device
$ADB shell "input keyevent HOME; sleep 2; kill -9 \$(pidof $APP); sleep 2
  am startservice -n $APP/.service.AutoKeyService >/dev/null; sleep 15"
! dang_o | grep -q $CLOCK; cham "Phần phím sập rồi chạy lại: không mở app thêm lần nữa" $?
[ "$($ADB shell settings get global autokey_nhat_ky | grep -c "Lên xe, chào")" = 1 ]; cham "...và không chào thêm lần nữa" $?
$ADB shell "settings delete global autokey_khoi_dong; settings delete global autokey_chao" >/dev/null
[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong tình huống hỏng."; exit 1; }
