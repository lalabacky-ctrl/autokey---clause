#!/bin/bash
# Đo độ nhanh, độ mượt, độ nhẹ của bản đang cài. Máy ảo nhanh chậm mỗi máy một khác, nên cái gì so được thì so với app Cài đặt
# của chính Android trên cùng máy. Dùng: kich-ban-do-muot.sh
source "$(dirname "$0")/tay.sh"
CALC=com.android.calculator2/com.android.calculator2.Calculator; SO=com.android.settings/.Settings
giua() { sort -n | awk '{a[NR]=$1} END{print a[int((NR+1)/2)]+0}'; }
duoi() { [ -n "$2" ] && [ "$2" -le "$3" ]; cham "$1: $2 (cho phép $3)" $? "đo được: $2"; } # tên, đo được, tối đa
pid() { $ADB shell "pidof $1" | tr -d '\r'; }

$ADB shell "for k in mode home voice; do for n in 1 2 3 giu; do settings delete global autokey_\${k}_\$n; done; done; settings put global autokey_mode_1 app:$CALC
  settings delete global autokey_khoi_dong; input keyevent HOME; sleep 2; logcat -c" >/dev/null

mo() { # app, lệnh tắt hẳn: thời gian mở lại từ đầu, lấy số giữa của 7 lần
  for i in 1 2 3 4 5 6 7; do $ADB shell "input keyevent HOME; sleep 1; $2; sleep 1; am start -W -n $1 | grep TotalTime" | grep -oE '[0-9]+'; done | giua
}
goc=$(mo $SO "am force-stop com.android.settings"); nha=$(mo $MAN_HINH "kill -9 \$(pidof $APP:autokey)")
duoi "Mở màn hình AutoKey từ đầu (ms), app Cài đặt của Android mất $goc" "$nha" $((goc * 3 / 2 + 200))

# Máy ảo chỉ có hơn chục app, danh sách không đủ dài để cuộn: cài thêm một app rỗng có 80 icon.
{ echo '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="test.nhieu"><uses-sdk android:minSdkVersion="28" android:targetSdkVersion="28"/><application android:hasCode="false"><activity android:name="android.app.Activity"/>'
  hinh=(sym_def_app_icon ic_dialog_map ic_menu_camera ic_menu_gallery ic_dialog_email ic_menu_compass ic_menu_call star_big_on)
  for i in $(seq 1 80); do echo "<activity-alias android:name=\"test.nhieu.I$i\" android:targetActivity=\"android.app.Activity\" android:label=\"App thử $i\" android:icon=\"@android:drawable/${hinh[i % 8]}\" android:exported=\"true\"><intent-filter><action android:name=\"android.intent.action.MAIN\"/><category android:name=\"android.intent.category.LAUNCHER\"/></intent-filter></activity-alias>"; done
  echo '</application></manifest>'; } > "$TAM/AndroidManifest.xml"
BT=$ANDROID_HOME/build-tools/34.0.0; KHOA=${KHOA:-$(dirname "$0")/../../keys/platform.p12}
"$BT/aapt" package -f -M "$TAM/AndroidManifest.xml" -I "$JAR" -F "$TAM/nhieu.apk" && "$BT/apksigner" sign --ks "$KHOA" --ks-pass pass:android --ks-key-alias platform "$TAM/nhieu.apk" \
  && $ADB install -r "$TAM/nhieu.apk" >/dev/null || { echo "Không cài được app 80 icon"; exit 1; }

cuon() { # pid: vuốt lên xuống rồi đọc thống kê từng khung hình -> "số khung, khung thứ 90%, % khung trễ"
  $ADB shell "dumpsys gfxinfo $1 reset >/dev/null; for i in 1 2 3 4 5 6; do input swipe 960 800 960 300 250; sleep 0.4; input swipe 960 300 960 800 250; sleep 0.4; done; dumpsys gfxinfo $1" |
    awk '/Total frames rendered/{n=$4} /90th percentile/{p=$3} /^Janky frames/{j=$4} END{gsub(/[^0-9]/,"",p); gsub(/[^0-9.]/,"",j); print n+0, p+0, int(j)}'
}
$ADB shell "am force-stop com.android.settings; am start -W -n $SO; sleep 2" >/dev/null; read -r _ goc goc_tre < <(cuon "$(pid com.android.settings)")
$ADB shell "am start -W -n $MAN_HINH; sleep 1" >/dev/null; an "Bấm 2 lần" && thay "Nút GEELY  ·  bấm 2 lần" && thay "App thử 1"; sleep 1; read -r so nha nha_tre < <(cuon "$(pid $APP:autokey)")
[ "${so:-0}" -gt 60 ]; cham "Cuộn danh sách app: có vẽ thật ($so khung hình)" $? "$so"
duoi "Cuộn danh sách app, 9 trong 10 khung vẽ trong (ms), app Cài đặt $goc" "$nha" $((goc * 3 / 2 + 5))
echo "        khung trễ: AutoKey $nha_tre%, app Cài đặt $goc_tre%"; an "Đóng"

tre=$(for i in 1 2 3 4 5 6 7 8 9; do
  $ADB shell "input keyevent HOME; sleep 1.5; logcat -c"; bam $MODE 1; sleep 1.5
  $ADB shell logcat -d -v epoch | awk '/Nút MODE nhấn/ && !a {a=$1} /START u0.*calculator2/ && !b {b=$1} END{if (a && b) print int((b - a) * 1000)}'
done | giua); duoi "Nhấn nút tới lúc gọi mở app (ms)" "$tre" 100

$ADB shell "input keyevent HOME; kill -9 \$(pidof $APP:autokey) \$(pidof $APP:autokey_noi)" 2>/dev/null; sleep 15
nhip() { $ADB shell "cat /proc/$(pid $APP)/stat" | awk '{print $14 + $15}'; } # số nhịp chip đã xài, mỗi nhịp 10 ms
dau=$(nhip); sleep 40; cuoi=$(nhip); duoi "Để yên 40 giây, phần xử lý phím xài chip (ms)" $(((cuoi - dau) * 10)) 200
duoi "Bộ nhớ của phần xử lý phím lúc để yên (MB)" "$($ADB shell "dumpsys meminfo $(pid $APP)" | awk '/TOTAL/{print int($2 / 1024); exit}')" 60
[ -z "$(pid $APP:autokey_noi)" ]; cham "Không nói gì thì phần giọng nói không chạy" $? "$(pid $APP:autokey_noi)"
giu=$($ADB shell dumpsys power | sed -n '/Wake Locks: size/,/^$/p' | grep -iE "autokey|flyme"); [ -z "$giu" ]; cham "Không giữ máy thức" $? "$giu"
! sap; cham "Hết bài không sập, không treo" $? "$(sap | head -2)"
$ADB shell "settings delete global autokey_mode_1; pm uninstall test.nhieu" >/dev/null
[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong chỗ hỏng."; exit 1; }
