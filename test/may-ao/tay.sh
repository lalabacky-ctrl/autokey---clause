# Mắt và tay dùng chung cho các bài thử màn hình (nạp bằng "source"): dựng Tay.java, chạy sẵn trong máy ảo rồi ra lệnh cho nó.
ADB=$ANDROID_HOME/platform-tools/adb
APP=com.flyme.auto.keyserver; MAN_HINH=$APP/vn.cockpit.keyhook.SettingsActivity
MODE=1090719744; GEELY=1090719232; NOI=1090651392 # NOI là nút trò chuyện
hong=0
cham() { if [ "$2" = 0 ]; then echo "ĐẠT   $1"; else echo "HỎNG  $1 | $3"; hong=$((hong + 1)); fi; }

# Dựng Tay.java, chạy sẵn trong máy ảo, nói chuyện với nó qua đường ống.
TAM=$(mktemp -d); JAR=$ANDROID_HOME/platforms/android-34/android.jar
trap 'kill $TAY_PID 2>/dev/null; rm -rf "$TAM"; $ADB shell rm -f /data/local/tmp/tay.jar' EXIT
javac -nowarn -encoding utf-8 -source 8 -target 8 -cp "$JAR" -d "$TAM" "$(dirname "${BASH_SOURCE[0]}")/Tay.java" 2>/dev/null \
  && "$ANDROID_HOME/build-tools/34.0.0/d8" --min-api 28 --lib "$JAR" --output "$TAM/tay.jar" "$TAM"/*.class 2>/dev/null \
  && $ADB push -q "$TAM/tay.jar" /data/local/tmp/tay.jar || { echo "Không dựng được Tay.java"; exit 1; }
coproc TAY { $ADB shell "CLASSPATH=/system/framework/uiautomator.jar:/data/local/tmp/tay.jar exec app_process /system/bin Tay"; }
read -r -t 60 dong <&"${TAY[0]}"; [ "$dong" = "san sang" ] || { echo "Tay.java không chạy được: $dong"; exit 1; }
hoi() { local dong=; echo "$1|$2|$3" >&"${TAY[1]}"; read -r -t 60 dong <&"${TAY[0]}"; [ "$dong" = co ]; }
thay() { hoi thay 1 "$1"; }        # chữ (mẫu) phải hiện trên màn hình
an() { hoi cham "${2:-1}" "$1"; }  # chạm vào chữ này, cái thứ mấy
an_lai() { hoi lai; }              # chạm lại chỗ vừa rồi
go() { hoi go "" "$1"; }           # thay hết chữ trong ô đang gõ
phim() { hoi phim; }               # bàn phím ảo phải đang hiện
soat() { # tên màn: soát màn đang hiện, xem lệnh "soat" trong Tay.java
  local dong=; sleep 0.6; echo "soat||" >&"${TAY[1]}"; read -r -t 60 dong <&"${TAY[0]}"; [ "$dong" = co ]; cham "$1" $? "${dong#khong|}"
}
tat_gemini() { an "Tắt" && sleep 0.7 && an "Bấm lần nữa để xóa mã"; } # xóa mã khóa nên phải bấm hai lần
gia_tri() { $ADB shell settings get global "autokey_$1"; }
dang_o() { $ADB shell dumpsys activity activities | grep -m1 mResumedActivity; }
bam() { # nút, số lần, giữ (ms)
  $ADB shell "cmd activity broadcast -a test.fakecar.KEY --ei prop $1 --ei clicks $2 --ei hold ${3:-80} --ei gap 120 >/dev/null"
}
sap() { $ADB shell logcat -d -v brief | grep -E "FATAL EXCEPTION|ANR in com.flyme"; }
