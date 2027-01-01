#!/bin/bash
# Trò chuyện với Gemini giả (GeminiGia). Nhóm "that" đọc bằng giọng thật (chậm), các nhóm khác dùng giọng giả GiongGia: kich-ban-tro-chuyen.sh <thư mục mô hình> <thư mục tiếng nói> <thư mục giọng đọc>
ADB=$ANDROID_HOME/platform-tools/adb; APP=com.flyme.auto.keyserver; NHA=/data/user_de/0/$APP/files; hong=0
K='cmd activity broadcast -a test.fakecar.KEY --ei prop 1090651392 --ei clicks 1 --ei hold 80 --ei gap 100'
LOI='noi:Chào bạn, hôm nay đi đâu vậy? Lái xe cẩn thận nha.'; CHUYEN=khong-phai-lenh; T=$NHA/tieng
$ADB shell "setprop ctl.stop goldfish-logcat; rm -rf $NHA/giong-doc; mkdir -p $NHA/giong-noi $T $NHA/giong-doc"
$ADB push -q "$1/." $NHA/giong-noi/ && $ADB push -q "$2/." $T/ && $ADB push -q "$3/tokens.txt" "$3/vi_VN-vais1000-medium.onnx" "$3/espeak-ng-data" $NHA/giong-doc/
$ADB shell "echo -n gia-gia-gia-gia-gia-gia-gia > $NHA/gemini; chown -R system:system $NHA; chmod 600 $NHA/gemini; restorecon -R $NHA
  settings put global autokey_voice_1 nghe_lenh; settings put global autokey_giong_noi xong; settings put global autokey_giong_doc xong; settings delete global autokey_tro_chuyen
  settings put global autokey_gemini co; settings put global test_doc 1; settings delete global test_xe; input keyevent HOME" >/dev/null
# "logcat -c" có khi xóa không hết (máy bận, có người đang đọc), nên mỗi bài ghi một mốc rồi chỉ xét từ mốc đó.
MOI="logcat -c; log -t AutoKeyThu ==moi=="
SAP="Process: com.flyme.auto.keyserver|Fatal signal.*(keyserver|autokey)|ANR in com.flyme" # chỉ tính AutoKey: trên máy ảo mấy phần khác của Android lâu lâu cũng sập
nk() { $ADB logcat -d -v ${1:-raw} | awk '/==moi==/{s="";next}{s=s $0 "\n"}END{printf "%s", s}'; }
cho() { $ADB shell "for i in \$(seq 1 ${2:-900}); do logcat -d -v raw | tac | sed '/==moi==/q' | grep -qE '$1' && break; sleep 0.5; done"; }
# noi <Gemini trả lời từng lượt, cách nhau bằng |> <file tiếng từng lượt>
noi() { local t=""; for f in ${@:2}; do [ $f = - ] && t+="|-" || t+="|$T/$f.wav"; done; $ADB shell "$MOI; settings put global test_gemini '$1'; settings put global test_tieng '${t#|}'; $K >/dev/null"; }
xet() { # tên, phải có (đúng thứ tự, cách nhau bằng @; có dấu ~ đứng trước thì chỗ nào cũng được), không được có, app phải đang hiện
  local log loi="" rest can n; log=$(nk)
  rest=$log; IFS=@ read -ra can <<<"$2"
  for c in "${can[@]}"; do [[ $c == "~"* ]] && { grep -qE "${c#"~"}" <<<"$log" || loi+=" thiếu: ${c#"~"}"; continue; }; n=$(grep -nE -m1 "$c" <<<"$rest" | cut -d: -f1); [ -z "$n" ] && loi+=" thiếu: $c" || rest=$(tail -n +$((n + 1)) <<<"$rest"); done
  [ -n "$3" ] && grep -qE "$3" <<<"$log" && loi+=" không được có: $(grep -m1 -E "$3" <<<"$log")"
  grep -qE "$SAP" <<<"$log" && loi+=" sập: $(grep -m1 -A2 -E "$SAP" <<<"$log" | tr '\n' ' ')"
  [ -n "$4" ] && ! $ADB shell dumpsys activity activities | grep -m1 mResumedActivity | grep -q "$4" && loi+=" app đang hiện không phải $4"
  if [ -z "$loi" ]; then echo "ĐẠT   $1"; else echo "HỎNG  $1 | $loi"; hong=$((hong + 1)); grep -E "^(nghe:|đọc:|Gemini|thẻ giọng|hỏi lại|Xe:|báo:|không )" <<<"$log" | tail -12 | sed 's/^/        /'; fi
}
dem() { [ "$(nk | grep -cE "$2")" = "$3" ] && echo "ĐẠT   $1" || { echo "HỎNG  $1 | đếm được $(nk | grep -cE "$2")"; hong=$((hong + 1)); }; }
XONG="thẻ giọng nói: Nói chuyện xong"
goi() { $ADB emu gsm call 5550100 >/dev/null; cho "có điện thoại" 60; }
thoi_goi() { $ADB emu gsm cancel 5550100 >/dev/null; sleep 4; }
co_ban() {
  noi "$LOI" $CHUYEN -; cho "$XONG"; sleep 2
  xet "Nói chuyện phiếm: Gemini trả lời thành tiếng, nghe tiếp, im thì thôi" "nghe: @đọc: Chào bạn@đọc: Lái xe@$XONG" "gửi xe|Không rõ lệnh"
  $ADB shell dumpsys audio | sed -n '/Audio Focus stack/,/^$/p' | grep -q "pack: $APP" && { echo "HỎNG  Nói xong thì trả tiếng lại cho nhạc"; hong=$((hong + 1)); } || echo "ĐẠT   Nói xong thì trả tiếng lại cho nhạc"
  noi "$LOI|noi:Ừ, vậy cũng vui." $CHUYEN $CHUYEN -; cho "$XONG"; sleep 1
  xet "Nói qua nói lại hai lượt" "đọc: Chào@nghe: @đọc: Ừ, vậy@$XONG" "gửi xe"
  noi "$LOI" $CHUYEN nong-qua -; cho "$XONG"; sleep 1
  xet "Đang trò chuyện mà ra lệnh cho xe: làm rồi nghe tiếp" "đọc: @Xe: nhiệt độ@$XONG" ""
  noi "$LOI|Thôi" $CHUYEN $CHUYEN; cho "$XONG"; sleep 5
  xet "Đang trò chuyện, Gemini hiểu là người ta không muốn nói nữa: thôi" "đọc: @Gemini: .Thôi@$XONG" "gửi xe"; dem "...không tự nghe tiếp" "^nghe: " 2
  noi "$LOI|Bật điều hòa" $CHUYEN $CHUYEN -; cho "$XONG"; sleep 1
  xet "Đang trò chuyện, Gemini hiểu câu sau là lệnh: làm rồi nghe tiếp" "đọc: @Gemini: .Bật điều hòa@Xe: điều hòa bật@$XONG" ""
  noi "$LOI" $CHUYEN mo-noc -; cho "$XONG"; sleep 1
  xet "Đang trò chuyện đòi mở cửa sổ trời: vẫn hỏi lại, không ai đồng ý thì không mở, rồi nói chuyện tiếp" "đọc: @hỏi lại: Mở@không ai trả lời@$XONG" "gửi xe"
  noi "$LOI" $CHUYEN mo-noc dong-y -; cho "$XONG"; sleep 1
  xet "...nói “đồng ý”: mở, rồi nghe tiếp" "đọc: @hỏi lại: Mở@nghe trả lời: đồng ý@Xe: cửa sổ trời 100%@$XONG" ""
}
ngat() {
  noi "$LOI" $CHUYEN $CHUYEN; cho "đọc: "; $ADB shell "sleep 1; $K >/dev/null"; sleep 9
  xet "Đang nghe trả lời mà bấm nút: thôi liền" "đọc: @$XONG" "gửi xe"; dem "...và không tự nghe tiếp" "^nghe: " 1
  noi "$LOI" $CHUYEN youtube; cho "START u0 .*test.youtube" 200; sleep 12
  xet "Đang trò chuyện mà “mở YouTube”: mở rồi thôi nghe" "đọc: @START u0 .*test.youtube" "" test.youtube; dem "...không tự nghe tiếp" "^nghe: " 2
  $ADB shell input keyevent HOME; noi "$LOI|429" $CHUYEN $CHUYEN -; cho "Gemini hết lượt"; sleep 8
  xet "Đang trò chuyện thì Gemini hết lượt: báo rõ rồi thôi" "đọc: @Không rõ lệnh. Gemini hết lượt" "gửi xe"; dem "...không tự nghe tiếp" "^nghe: " 2
  $ADB shell "kill \$(pidof $APP:autokey_noi); sleep 2"
  $ADB shell "f=$T/$CHUYEN.wav; cat \$f > $T/dai.wav; for i in 1 2 3 4 5 6; do tail -c +45 \$f >> $T/dai.wav; done; chown system:system $T/dai.wav; restorecon $T/dai.wav" # nói liền 15 giây
  noi "$LOI Đường còn xa, cứ thong thả mà đi. Khi nào mệt thì tấp vào nghỉ một chút, uống miếng nước rồi đi tiếp. Tới nơi trễ một chút cũng không sao đâu." $CHUYEN $CHUYEN; cho "đọc: "; goi; sleep 4
  xet "Có điện thoại gọi tới lúc đang trả lời: im ngay, thôi nghe" "đọc: @có điện thoại" "$XONG"; dem "...không tự nghe tiếp" "^nghe: " 1; thoi_goi
  noi "$LOI" $CHUYEN dai; cho "đọc: Lái"; sleep 5; goi; sleep 4
  xet "Có điện thoại gọi tới lúc đang nghe: thôi nghe" "đọc: Lái@có điện thoại" "$XONG"; dem "...không gửi gì cho Gemini" "^Gemini: " 1; thoi_goi
  noi "$LOI" dai; sleep 1; goi; sleep 4
  xet "Vừa bấm nút thì có điện thoại: thôi nghe" "có điện thoại" "nghe: |gửi xe"; thoi_goi
}
chen() { # app chỉ đường nói chen vào
  local DAI="$LOI Đường còn xa, cứ thong thả mà đi. Khi nào mệt thì tấp vào nghỉ một chút, uống miếng nước rồi đi tiếp. Tới nơi trễ một chút cũng không sao đâu."
  $ADB shell "(head -c 64044 $T/im-lang.wav; tail -c +45 $T/khoan-da.wav) > $T/chen.wav; chown system:system $T/chen.wav; restorecon $T/chen.wav; settings put global test_chen $T/chen.wav" # máy đọc được 2 giây thì nói
  noi "$DAI" $CHUYEN nong-qua -; cho "$XONG"; sleep 1
  xet "Đang đọc mà nói “khoan đã”: nín, nghe người ta nói" "đọc: Chào@nói chen: khoan đã@nghe: nóng quá@Xe: nhiệt độ" "đọc: Tới nơi"
  $ADB shell "settings put global test_chen $T/$CHUYEN.wav"
  noi "$LOI" $CHUYEN -; cho "$XONG"; sleep 1
  xet "Đang đọc mà có tiếng nói khác trong xe: cứ đọc cho hết" "đọc: Chào@đọc: Lái xe@$XONG" "nói chen"
  $ADB shell "settings put global test_chen -"
  local CHEN='cmd activity broadcast -a test.fakecar.CHEN --ei ms 6000 >/dev/null'
  noi "$LOI" $CHUYEN -; cho "đọc: Chào"; $ADB shell "$CHEN"; cho "$XONG"; sleep 1
  xet "Đang trả lời mà app chỉ đường nói chen vào: nhường, rồi đọc tiếp cho hết" "đọc: Chào@app khác nói chen vào@app khác nói xong@$XONG" "gửi xe"
  xet "...và có đọc hết" "đọc: Chào@đọc: Lái xe" ""
  $ADB shell "(head -c 115244 $T/im-lang.wav; tail -c +45 $T/youtube.wav) > $T/tre.wav; chown system:system $T/tre.wav; restorecon $T/tre.wav; input keyevent HOME" # im 3,6 giây rồi mới nói
  noi trong tre; cho "requestAudioFocus.*req=4" 120; $ADB shell "$CHEN"; cho "thẻ giọng nói: Không"; sleep 2
  xet "App chỉ đường nói “mở YouTube” lúc đang nghe: không tưởng lầm là người lái" "app khác nói chen vào@thẻ giọng nói: Không" "START u0 .*test.youtube"
  noi trong tre; cho "START u0 .*test.youtube|thẻ giọng nói: Không"; sleep 2
  xet "...còn người lái nói đúng câu đó thì mở" "START u0 .*test.youtube" "app khác nói chen vào"; $ADB shell input keyevent HOME
}
ten() { # đặt tên, giao vai, đổi văn phong bằng lời
  nho() { local co=$($ADB shell "for k in ten vai giong; do settings get global autokey_gemini_\$k; done" | tr '\n' '|'); [ "$co" = "$2|" ] && echo "ĐẠT   $1" || { echo "HỎNG  $1 | đang nhớ: $co"; hong=$((hong + 1)); }; }
  $ADB shell "for k in ten vai giong; do settings delete global autokey_gemini_\$k; done; input keyevent HOME" >/dev/null
  noi "ten:bống nhà;vai:Xưng em gọi anh;noi:Dạ, từ giờ em tên bống nhà nè.|$LOI" dat-ten $CHUYEN -; cho "$XONG"; sleep 1
  xet "“Từ giờ em tên là Bống nha” mà nghe ra “bống nhà”: nhớ đúng tên và vai, trả lời, rồi nói tiếp được" "nghe: @~báo: Đã nhớ tên Bống, nhớ vai mới@đọc: Dạ, từ giờ em tên Bống nè@nghe: @đọc: Chào@$XONG" "gửi xe"; nho "...lưu lại cho lần sau" "Bống|Xưng em gọi anh|"
  noi trong bong-nong; cho "Xe: nhiệt độ|thẻ giọng nói: Không"; sleep 1
  xet "“Bống ơi, nóng quá”: bỏ tên ra mà hiểu, không hỏi Gemini" "nghe: .* ơi @Xe: nhiệt độ" "Gemini: "
  noi "vai:Bác tài già;$LOI" $CHUYEN -; cho "$XONG"; sleep 1
  xet "Đang tám mà Gemini tự đổi vai: không nghe theo" "đọc: Chào@$XONG" "báo: Đã"; nho "...vẫn giữ tên và vai cũ" "Bống|Xưng em gọi anh|"
  noi "giong:Xéo xắt;noi:Rồi, xéo thì xéo." xeo-xat -; cho "$XONG"; sleep 1
  xet "“Từ giờ nói xéo xắt nha”: đổi văn phong" "~báo: Đã đổi văn phong xéo xắt@đọc: Rồi@$XONG" ""; nho "...lưu lại, tên và vai còn nguyên" "Bống|Xưng em gọi anh|Xéo xắt"
  noi "ten:Bống;giong:Xéo xắt;noi:Ừ, thì đang xéo đây." xeo-xat -; cho "$XONG"; sleep 1
  xet "Dặn lại y cái đang dùng: không báo đổi gì" "đọc: Ừ@$XONG" "báo: Đã"
  $ADB shell "settings put global autokey_gemini_vai 'Em gái miền Tây, xưng em gọi anh, hay chọc cười'" >/dev/null
  noi "vai:xưng con gọi ba;noi:Dạ, con nghe ba." dat-ten -; cho "$XONG"; sleep 1
  xet "Chỉ dặn lại cách xưng hô: đổi đúng chỗ đó" "~báo: Đã nhớ vai mới@đọc: Dạ@$XONG" ""; nho "...phần kia của vai còn nguyên" "Bống|Em gái miền Tây, xưng con gọi ba, hay chọc cười|Xéo xắt"
  noi "ten:bỏ;vai:bỏ;noi:Dạ, bỏ rồi nha." bo-ten -; cho "$XONG"; sleep 1
  xet "“Bỏ cái tên đó đi”: bỏ" "~báo: Đã bỏ tên, bỏ vai@đọc: Dạ@$XONG" ""; nho "...không còn tên và vai, văn phong thì còn" "||Xéo xắt"; $ADB shell settings delete global autokey_gemini_giong >/dev/null
}
chao() { # lên xe thì chào
  local LEN="am startservice -n $APP/vn.cockpit.keyhook.VoiceService -a chao --es do 31 >/dev/null"
  $ADB shell "$MOI; input keyevent HOME; settings put global test_tieng -; settings put global test_gemini 'noi:Chào anh Hai, ngoài trời 31 độ, nắng dữ đa.'; $LEN"; cho "chào: Chào"; sleep 8
  xet "Lên xe: Gemini chào đúng vai, có nhiệt độ, chào xong thì thôi chứ không nghe" "chào: Chào anh Hai, ngoài trời 31 độ, nắng dữ đa" "nghe: |Không rõ lệnh|$XONG"
  $ADB shell "$MOI; settings put global test_gemini 429; $LEN"; cho "chào: "; sleep 6
  xet "Gemini hết lượt: vẫn chào bằng câu có sẵn, không báo lỗi gì" "chào: Chào .*ngoài trời 31 độ, chúc đi đường bình an" "thẻ giọng nói: Không"
  $ADB shell "kill \$(pidof $APP:autokey_noi); sleep 2; $MOI; settings put global test_gemini '$LOI Đường còn xa, cứ thong thả mà đi.'; settings put global test_tieng $T/nong-qua.wav; $LEN"; cho "chào: "; $ADB shell "$K >/dev/null"; cho "Xe: " 200; sleep 2
  xet "Đang chào mà bấm nút: nín liền, nghe lệnh" "chào: @nghe: nóng quá@Xe: nhiệt độ" "chào: Đường còn xa"
}
that() { # giọng đọc thật, chờ lâu
  $ADB shell "settings delete global test_doc; kill \$(pidof $APP:autokey_noi); sleep 2"
  noi "$LOI" $CHUYEN -; cho "$XONG" 2400; sleep 2
  xet "Giọng đọc thật: đọc hết câu trả lời rồi nghe tiếp" "nghe: @đọc: Chào bạn@đọc: Lái xe@$XONG" "gửi xe|Không rõ lệnh"
  $ADB shell "settings put global test_doc 1; kill \$(pidof $APP:autokey_noi); sleep 2"
}
tat() {
  $ADB shell "input keyevent HOME; settings put global autokey_tro_chuyen 0"; noi "$LOI" $CHUYEN; cho "Không rõ lệnh"; sleep 2
  xet "Tắt trò chuyện: câu chuyện phiếm thì đứng yên" "Không rõ lệnh" "đọc: "
  $ADB shell "settings delete global autokey_tro_chuyen; mv $NHA/giong-doc $NHA/cat"; noi "$LOI" $CHUYEN; cho "thẻ giọng nói: "; sleep 2
  xet "Mất giọng đọc: nói rõ là đang tải lại, không sập" "thẻ giọng nói: Đang tải giọng đọc" "đọc: |Không rõ lệnh"
  # App đã tạo lại thư mục giong-doc rỗng: bỏ nó đi rồi mới trả bộ cũ về, không thì bộ cũ chui vào trong nó.
  $ADB shell "kill \$(pidof $APP:autokey_noi); settings put global autokey_giong_doc xong; settings delete global test_doc; rm -rf $NHA/giong-doc; mv $NHA/cat $NHA/giong-doc; cp -rp $NHA/giong-doc $NHA/cat; f=$NHA/giong-doc/vi_VN-vais1000-medium.onnx; n=\$(stat -c %s \$f); head -c \$n /dev/zero > \$f; sleep 3"
  # Gặp file hỏng thì thư viện báo lỗi, hoặc làm sập cả phần giọng nói. Tới lần mở thứ ba là máy phải biết mà tải lại.
  for i in 1 2 3; do noi "$LOI" $CHUYEN; cho "thẻ giọng nói: |^đọc: |$SAP" 80; sleep 2; nk | grep -qE "thẻ giọng nói: Đang tải giọng đọc|^đọc: " && break; done
  # Mạng nhanh thì tải lại xong trước khi tới lượt đọc, khỏi hiện chữ gì: lúc đó file toàn số 0 phải đã thành file đúng, và đọc được.
  if nk | grep -q "^đọc: " && $ADB shell "cmp -s $NHA/giong-doc/vi_VN-vais1000-medium.onnx $NHA/cat/vi_VN-vais1000-medium.onnx"; then echo "ĐẠT   Giọng đọc hỏng ruột: máy tự tải lại xong rồi đọc luôn"
  else xet "Giọng đọc hỏng ruột: máy tự thấy rồi tự tải lại, nói rõ là đang tải" "thẻ giọng nói: Đang tải giọng đọc" ""; fi
  $ADB shell "kill \$(pidof $APP:autokey_noi); sleep 2" # đọc được thì còn đang trò chuyện, bấm nút là thôi chứ không phải ra lệnh
  noi "$LOI" nong-qua; cho "Xe: |Không "; sleep 1
  xet "...lúc đó ra lệnh vẫn được" "Xe: nhiệt độ" ""
  # Mạng nhanh thì tải lại xong rồi, chậm thì đang tải, không có mạng thì ghi lý do. Miễn đừng ghi là tốt mà file còn hỏng.
  $ADB shell "for i in \$(seq 1 90); do case \"\$(settings get global autokey_giong_doc)\" in tai:*) sleep 1;; *) break;; esac; done; cd $NHA; f=vi_VN-vais1000-medium.onnx; [ \"\$(settings get global autokey_giong_doc)\" != xong ] || cmp -s giong-doc/\$f cat/\$f"
  [ $? = 0 ] && echo "ĐẠT   ...ghi là tốt thì file đúng từng byte" || { echo "HỎNG  ...Cài đặt ghi là tốt mà file còn hỏng"; hong=$((hong + 1)); }
  $ADB shell "kill \$(pidof $APP:autokey_noi); rm -rf $NHA/giong-doc; mv $NHA/cat $NHA/giong-doc; settings put global autokey_giong_doc xong"
}
for p in ${@:4}; do $p; done; [ $# -lt 4 ] && { co_ban; ngat; chen; chao; ten; that; tat; }
$ADB shell "for k in autokey_gemini autokey_giong_doc autokey_tro_chuyen test_gemini test_tieng test_chen test_doc; do settings delete global \$k; done; rm -rf $NHA/gemini $NHA/giong-doc" >/dev/null
[ $hong = 0 ] && echo "Tất cả đều đạt." || echo "$hong tình huống hỏng."; exit $((hong > 0))
