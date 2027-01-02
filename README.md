# AutoKey

Gán **nút vô lăng** trên đầu máy ECARX/Geely (IHU689G): bấm 1, 2, 3 lần hoặc giữ để mở một ứng dụng, về app trước,
mở/tắt camera 360, về màn hình chính, hoặc không làm gì. Dùng được ba nút **MODE**,
**GEELY** và **nút trò chuyện** (hình người nói, góc dưới cụm nút bên trái).

Nút **bài kế**, **bài trước**, **dừng / phát** điều khiển thẳng app đang phát như YouTube, Spotify.

Chọn được một app tự mở lúc máy lên. Có bản mới thì AutoKey tự tải sẵn, bấm một cái là cài.

**Mới chạy trên một xe thật**, chưa thử đủ mọi chức năng. Mục nào ghi "Chưa thử trên xe thật" thì thử lúc đậu xe. Mỗi bản đều chạy thử trên máy ảo Android 9 với "xe giả".

**Chủ sở hữu và phát triển:** Tống Thanh Tâm + Lê Trung Lực. **Nhóm Zalo:** Hội chủ xe Coolray Geely Culy hội.
Trong app xem ở **Cài đặt** → **Thông tin**.

## Một file APK

`AutoKey.apk` là AutoKeyServer (app hệ thống nhận phím vô lăng của xe) đã vá trong
[coon-hub](https://github.com/g-e-n-v/coon-hub) (bản `2026111301`), sửa thêm:

- Phím MODE / GEELY / trò chuyện được đếm số lần bấm rồi làm việc đã gán. MODE và GEELY không gửi sang Coon nữa, nên
  không cần cài Coon.
- Nút nhạc gửi lệnh thẳng tới app cài thêm đang phát (thay vì chỉ gửi tới trung tâm nhạc của xe).
- Thêm icon **AutoKey** để gán nút. Màn hình này chạy tiến trình riêng, có lỗi cũng không kéo theo
  phần xử lý phím.
- Tự chạy ngầm lúc máy vừa lên và lúc vừa cài đè xong, không phải mở app. Cài xong nó tự tải bộ nghe, nút trò chuyện tự thành nút ra lệnh giọng nói.
- Mở app nhanh: bỏ hiệu ứng chuyển cảnh, và nạp sẵn các app đã gán ở phía sau (xem [Mở app nhanh](#mở-app-nhanh)).
- Tự mở một app đã chọn mỗi lần máy lên (xem [Lúc máy lên](#lúc-máy-lên)).
- Tự tải bản mới từ kho này (xem [Tự cập nhật](#tự-cập-nhật)).

Nút chưa gán gì thì xe xử lý y như cũ. Các nút khác (âm lượng, nghe gọi) không bị đụng tới,
code giống hệt AutoKeyServer theo xe `26020313`.

## Nút nhạc

| Lúc bấm | Lệnh vào đâu |
| --- | --- |
| App cài thêm (YouTube, Spotify…) đang phát | App đó |
| Nhạc, đài, Bluetooth của xe đang phát | Xe, như cũ |
| Không cái nào đang phát | Cái phát sau cùng |
| Đang gọi điện, dùng CarPlay, chỉnh HUD | Xe, như cũ |

Giữ bài kế / bài trước thì tua, nếu app có tua. YouTube không có nên giữ nút không làm gì.

Muốn biết lệnh vào đâu, mở AutoKey, bấm **Cài đặt** → **Nhật ký**: `Nút bài kế → YouTube ReVanced`,
hoặc `Nút bài kế → để xe xử lý (lý do)`.

## Nút trò chuyện

Bấm 1 lần là **Ra lệnh giọng nói**: tải xong bộ nghe thì máy tự gán, không phải làm gì. Muốn đổi thì chạm ô **Nút trò chuyện** dưới hình
vô lăng. Gán được như hai nút kia: bấm 1, 2, 3 lần hoặc giữ.

- Đã tự gán ô nào của nút này, hay đã để ra lệnh giọng nói ở nút khác, thì máy không đụng tới.
- Muốn dùng lại trợ lý của xe thì chọn **Gọi trợ lý xe** cho ô **Bấm 1 lần**. Gán nó cho ô **Giữ** thì có cả hai.
- Đang nối CarPlay hay Android Auto mà ô **Giữ** để trống thì giữ nút vẫn gọi trợ lý của điện thoại như cũ.
- Bộ nghe chưa tải xong thì nút vẫn gọi trợ lý của xe như cũ.
- Đang gọi điện thì nút này để xe xử lý, không mở app.
- **Chưa thử trên xe thật.** Máy ảo chỉ biết xe có nhận lệnh gọi trợ lý, không có trợ lý để nghe trả lời.

## Ra lệnh giọng nói

Từ bản `2026122905`. Nói tiếng Việt, máy nghe và làm ngay trên xe, **không cần mạng, không gửi tiếng nói đi đâu, không tốn tiền**.

**Bấm nút trò chuyện, chờ tiếng bíp rồi nói.** Bấm lần nữa là thôi. Không phải cài đặt gì. Từ bản `2026123001`, nói tới đâu chữ hiện
tới đó, nghe đủ lệnh là làm liền, xong thì kêu một tiếng, không được thì kêu tiếng khác: khỏi nhìn màn hình cũng biết.

- Cài app xong, có mạng là máy tự tải bộ nghe (30 MB, một lần), xong nó báo. Mất mạng hay tắt máy giữa chừng thì lần sau nó tải tiếp
  khúc còn thiếu. Tắt **Tự tải bản mới** thì nó không tự tải, vào **Cài đặt** → **Giọng nói** bấm **Tải về**.
- Muốn dùng nút khác thì chạm ô của nút đó ở màn chính rồi chọn **Ra lệnh giọng nói**.
- Chạm ô **Nút trò chuyện** → **Nói được những gì** để xem các câu hay dùng. Chạm vào câu nào là máy làm câu đó.

| Nói | Máy làm |
| --- | --- |
| "mở YouTube", "mở bản đồ", "vào Zalo"… | Mở app đó. App nào có icon ngoài màn hình chính cũng gọi được |
| "mở camera", "tắt camera", "đóng camera 360" | Mở / tắt camera 360 |
| "bật điều hòa", "tắt máy lạnh", "đóng máy lạnh", "hai mươi bốn độ", "nóng quá", "lạnh quá", "lạnh thêm chút nữa", "điều hòa tự động" | Điều hòa. "Nóng quá" là giảm 1 độ, "lạnh quá" là tăng 1 độ |
| "tăng gió", "giảm gió", "gió mức ba", "lấy gió trong", "lấy gió ngoài" | Quạt và đường gió |
| "mở cửa sổ trời", "đóng cửa sổ trời", "hé cửa sổ trời", "hạ kính", "hạ kính bên phụ", "đóng kính sau bên trái", "đóng hết kính" | Máy **hỏi lại bằng tiếng**, bấm nút hay nói "đồng ý" là làm ngay. Để yên hay nói "thôi" thì không làm. Không muốn hỏi thì tắt **Hỏi lại trước khi mở, đóng kính** trong **Cài đặt**: nói là chạy liền, coi chừng kẹt tay; việc do Gemini tự đoán ra thì vẫn hỏi. "Hạ kính" không nói rõ bên nào là kính lái |
| "mở kính một nửa", "hé kính một chút", "mở cửa sổ trời ba mươi phần trăm" | Mở chừng đó, cũng hỏi lại như trên |
| "bật ghế mát", "tắt sưởi ghế", "bật ghế mát bên phụ", "ghế lạnh quá", "nóng mông quá" | Ghế mát, sưởi ghế. Xe nào không có thì nó báo |
| "đóng cửa sổ rồi bật điều hòa" | Tối đa ba việc của xe trong một câu. Nghe ra thiếu một việc thì không làm việc nào |
| "mở rèm", "đóng rèm" | Rèm che nắng. Cửa sổ trời còn mở thì không đóng rèm |
| "về app trước", "về màn hình chính" | Như tên gọi |
| "mở bài lạc trôi", "mở nhạc bolero", "mở YouTube tìm sơn tùng" | Tìm trên YouTube rồi phát luôn video đầu tiên, cần có mạng và app YouTube (bản ReVanced cũng được). Từ bản `2026123101` |
| "mở nhạc", "phát nhạc" | Có gì đang dừng thì phát tiếp, không có thì mở nhạc trên YouTube |
| "bài kế", "bài trước", "dừng nhạc" | Như nút nhạc trên vô lăng |
| "tăng âm lượng", "giảm âm lượng" | Mỗi lần nói đổi 3 nấc |
| "mày nói nhỏ quá", "nói to lên", "giọng to quá" | Giọng máy to lên hay nhỏ lại một mức, không đụng tới nhạc |

### Gọi tên là nghe (mặc định tắt)

Bật trong **Cài đặt** → **Giọng nói**: nói **"Bống ơi"**, chờ tiếng bíp rồi ra lệnh, khỏi bấm nút. Nói liền một hơi "Bống ơi bật điều hòa" cũng
được, nhưng dễ sót hơn.

- Đã đặt tên cho Gemini thì gọi tên đó. Bộ nghe chỉ biết tiếng Việt nên tên kiểu "Jarvis", hay tên ai cũng gọi như "em", "anh", thì vẫn phải gọi "Bống ơi". Dòng bật tắt có ghi đúng câu phải nói.
- Bật lên là **micro mở suốt** lúc màn hình sáng. Tiếng nghe được chỉ nằm trong bộ nhớ vài giây, giải ngay trên xe rồi bỏ: không gửi đi, không lưu, không ghi nhật ký.
- Có điện thoại hay app khác cần micro thì Android lấy lại cho nó ngay, xong thì máy tự nghe lại.
- Nhạc mở to hay đang ồn thì hay sót: thà sót còn hơn đang nói chuyện mà máy tự thưa.
- **Chưa thử trên xe thật.** Bật lên rồi nhớ thử gọi điện, Siri của CarPlay và trợ lý của xe. Có cái nào không nghe được tiếng mình thì tắt mục này đi.

### Giọng máy to nhỏ

Từ bản `2027010104`, máy nói nhỏ quá hay to quá thì vào **Cài đặt** → **Giọng nói** → **Giọng máy nói to cỡ nào**, chọn Nhỏ, Vừa, To, Rất to.
Chạm mức nào là nghe thử liền mức đó. Vặn âm lượng xe thì giọng máy cũng to nhỏ theo.

### Nhắc đóng kính, chào lúc lên xe

Từ bản `2026123001`, bật tắt trong **Cài đặt** → **Kính, lời chào**.

- **Nhắc khi quên đóng kính** (bật sẵn): tắt máy mà kính hay cửa sổ trời còn mở thì máy nói cho biết là cái nào, bấm nút hay nói "đồng ý" là đóng giùm.
- **Chào lúc lên xe**: có nhiệt độ ngoài trời. Đang bật Gemini thì chào đúng tên, đúng vai đã đặt. Không bật Gemini thì mặc định không chào, muốn thì bật,
  nó đọc câu có sẵn. Cách lần chào trước chưa tới một tiếng thì thôi.
- Cả hai dựa vào chuyện xe có cho app biết lúc nổ máy, tắt máy, nhiệt độ hay không. Xe không cho thì mục đó ghi **Xe không báo**. **Chưa thử trên xe thật.**

### Nói tự nhiên và trò chuyện với Gemini (tùy chọn, mặc định tắt)

Từ bản `2026122908`, trong **Cài đặt** → **Gemini**. Câu quen vẫn làm ngay trên máy; câu nào máy không hiểu
mới hỏi Gemini, cần có mạng. Là lệnh thì xe làm. Là chuyện phiếm thì Gemini trả lời **thành tiếng** ngay trên thẻ nhỏ, không mở app nào.

- **Bật bằng điện thoại, làm một lần**: màn Gemini trên xe hiện một hình mã. Cho điện thoại vào chung wifi với xe, mở máy ảnh quét hình đó, trang
  hiện ra chỉ cách lấy mã khóa của Google rồi bấm **Gửi sang xe**. Google bắt mỗi người dùng mã khóa của riêng mình nên không nhét sẵn vào app được.
  Không quét được thì gõ thẳng mã trên màn hình xe. Mã vừa tạo thì Google cần chừng một phút mới nhận, xe tự thử lại trong lúc đó.
- Không bật Gemini thì vẫn ra lệnh giọng nói bình thường, không cần quét gì.
- Bật xong thì máy tự tải thêm giọng đọc (64 MB, một lần) để trả lời thành tiếng. Tắt **Trò chuyện, trả lời thành tiếng** thì Gemini chỉ giúp hiểu lệnh.
- Trả lời xong nó tự nghe tiếp, khỏi bấm nút. Im chừng 7 giây, nói "thôi", "thôi được rồi", "để tao yên", hoặc bấm nút là xong. Nhạc ngưng trong lúc trò chuyện.
- **Tên và vai**: đặt cho nó một cái tên, giao một vai, ví dụ "em gái miền Tây, xưng em gọi anh Hai, hay chọc cười". Có sẵn vài vai để chạm.
  Đặt trong mục **Tên, vai, văn phong**, hoặc nói miệng lúc đang trò chuyện: "từ giờ em tên là Bống nha", "từ giờ xưng em gọi anh nha".
  Đặt một lần là nó nhớ, giữ đúng vai và cách xưng hô. Dặn được cả lệnh: "khi tôi nói đi ngủ thì lấy gió trong, để 26 độ và giảm gió".
  Gọi tên lúc ra lệnh cũng được: "Bống ơi, bật điều hòa". Muốn khỏi bấm nút thì bật gọi tên trong Cài đặt → Giọng nói.
- **Văn phong**: chạm chọn Lịch sự, Xéo xắt, Chuyên nghiệp hay Nhỏ nhẹ, đi chung với tên và vai. Nói miệng cũng được: "từ giờ nói xéo xắt nha",
  "nói bình thường lại đi".
- Đang trò chuyện vẫn ra lệnh cho xe được. Mở app, bật nhạc, có điện thoại, hay đang lùi xem camera thì thôi trò chuyện.
- Gemini không lên mạng tra cứu, không biết xe đang ở đâu: hỏi thời tiết, giá xăng, kẹt xe thì nó nói không biết. Chuyện nó kể có thể sai.
- Mã khóa lấy ở [aistudio.google.com/apikey](https://aistudio.google.com/apikey). Google yêu cầu từ 18 tuổi,
  và điều khoản của họ ghi API này cho người làm phần mềm, không phải cho người tiêu dùng. Gói miễn phí hiện cho 500 câu một ngày, 15 câu một phút.
  Từ bản `2027010102` AutoKey hỏi hai mẫu Gemini cùng lúc, cái nào trả lời trước thì đọc cái đó, nên mỗi câu tốn một lượt của mỗi mẫu. Một mẫu hết lượt hay quá tải thì còn mẫu kia. Tới chừng 3 giờ chiều là có lượt mới.
- Chỉ gửi **chữ** của câu đó, giờ hiện tại, tên, vai và văn phong bạn đặt, mấy câu ngay trước (tối đa 10 lượt, rảnh 5 phút là quên), không gửi tiếng nói, không gửi gì về xe.
  Dùng gói miễn phí thì người của Google có thể đọc câu đã gửi.
- Gemini chỉ được chọn trong danh sách lệnh có sẵn, AutoKey soát lại, lạ là bỏ. Kính và cửa sổ trời thì máy vẫn hỏi lại rồi mới làm.
- Mã khóa đi thẳng từ điện thoại sang xe trong wifi đó, đã trộn với chuỗi chỉ có trong hình mã, ai dùng chung wifi có nghe lén cũng không đọc được. Nó nằm trong
  thư mục riêng của AutoKey, app khác không đọc được. **Tắt** là xóa luôn, phải bấm hai lần. Tên, vai và văn phong thì app khác trên xe đọc được, đừng ghi chuyện riêng tư.

### Nên biết

- Không rõ lệnh thì hiện câu nó nghe được rồi thôi, không đoán bừa. Câu có "đóng", "tắt" thì không bao giờ ra lệnh mở, bật, và ngược lại. Đang gọi điện thì không nghe. Đang lùi thì không mở app, không tắt camera.
- App chỉ đường nói chen vào lúc đang nghe thì khúc đó bỏ, không tưởng là lời người lái. Gemini đang đọc thì ngưng, chờ nó nói xong rồi đọc tiếp.
  Chỉ được với app có xin nhường tiếng theo cách của Android, như Google Maps.
- Kính và điều hòa đi qua dịch vụ xe chuẩn của Android ô tô (`CarPropertyManager`), đúng dịch vụ AutoKeyServer đang dùng. Mỗi lần
  làm xong nó hỏi lại xe rồi ghi vào Nhật ký, ví dụ "Xe: cửa sổ trời 100%". **Chưa thử trên xe thật**: lần đầu thử lúc đậu xe.
- "Đừng mở cửa sổ", "ai mở cửa sổ vậy": có chữ cấm hay chữ hỏi thì không làm. Xe nhận lệnh mà không làm thì báo "Xe chưa làm".
- Có xe báo sai nhiệt độ đang đặt (màn hình 26° mà trả 4). Từ bản `2027010103` AutoKey chỉ tin số từ 15 tới 33. Không có số nào tin được thì "tăng nhiệt độ"
  không đoán, mà nhờ nói luôn số, như "hai mươi bốn độ". Nhật ký ghi lại xe đã trả gì.
- Không có lệnh mở khóa cửa, và không đụng tới phanh, lái, số.
- Mỗi bản xe có đồ khác nhau: trước khi làm, AutoKey hỏi xe có món đó không, chia vùng ra sao, chỉnh được tới đâu, rồi làm theo. Xe không có
  cửa sổ trời hay ghế mát thì nó nói là không có.
- **Chưa thử trên xe thật**: micro của xe có cho app dùng không, tiếng ồn trong xe ảnh hưởng tới đâu thì phải thử mới biết.
- Phần nghe chạy ở tiến trình riêng, có sập cũng không ảnh hưởng nút vô lăng. Cần đầu máy chip ARM 64 bit.
- Dùng thư viện [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Apache 2.0) và mô hình
  [Zipformer-30M-RNNT-6000h](https://huggingface.co/hynt/Zipformer-30M-RNNT-6000h) của hynt. Mô hình này theo giấy phép
  CC BY-NC-ND 4.0: dùng miễn phí thì được, **không được bán kèm**.
- Giọng đọc là [vais1000 của Piper](https://huggingface.co/rhasspy/piper-voices/tree/main/vi/vi_VN/vais1000/medium) (CC BY 4.0), qua espeak-ng (GPL 3.0) nằm sẵn trong sherpa-onnx. Đọc ngay trên máy.

## Về app trước

**Cách 1: gán hẳn việc "Về app trước" cho một nút**, ví dụ giữ MODE. Đang ở app nào bấm cũng về app vừa xem trước đó, bấm
lần nữa thì quay lại, cứ thế qua lại giữa hai app. Màn hình chính không tính là app: nằm chen giữa thì bỏ qua, đang ở
màn hình chính mà bấm thì ra app xem gần nhất. Chỉ mới mở một app thì về màn hình chính. Camera 360 đang phủ lên thì bấm
là tắt camera, thấy lại app.

**Cách 2: bấm lại chính nút đã mở app**, không phải gán gì thêm. Ví dụ MODE gán YouTube: đang xem bản đồ, bấm MODE ra
YouTube, bấm MODE lần nữa là về lại bản đồ. YouTube mở từ màn hình chính thì bấm lại là về màn hình chính. Bấm 2, 3 lần
hay giữ nút cũng vậy, miễn nút đó gán một app.

- App vừa mở thì chờ 1 giây (app chưa chạy sẵn: 3 giây) rồi mới bấm lại được. Nhờ vậy lỡ tay bấm liền hai cái, hay thấy
  app lên chậm mà bấm thêm, thì nó không bật ngược lại.
- App đang thu nhỏ trên góc, đang chia đôi màn hình, hoặc bị camera 360 phủ lên thì bấm là mở app đó ra, không quay về.
- Đang xem camera 360 mà bấm mở app hay về màn hình chính thì camera tự tắt. Đang lùi xe thì camera giữ nguyên.

## Giữ nút

Ô **Giữ** là việc làm thêm khi giữ nút 0,7 giây, làm ngay lúc còn đang giữ. Nút nào có gán ô này thì **bấm 1 lần** phải
chờ nhả tay ra mới làm, vì lúc vừa nhấn xuống chưa biết là bấm hay giữ. Để trống thì bấm 1 lần vẫn ăn ngay như cũ.

## Lúc máy lên

Ô **Lúc máy lên** dưới vô lăng chọn một app tự mở, ví dụ bản đồ. Màn hình chính hiện vài giây thì app mở ra.

- Xe đỗ một lúc, đầu máy ngủ rồi thức dậy (ngủ từ 1 phút trở lên) thì cũng mở. Chỉ tắt rồi bật màn hình thì không.
  Máy ảo không ngủ được, nên riêng chỗ này mới kiểm tra bằng test trên máy tính.
- Đang số lùi hoặc đang xem camera 360 thì chờ xong mới mở. Bấm nút mở app khác trước thì thôi, không giành màn hình.
- Mỗi lần máy lên chỉ mở một lần. Vừa chọn app xong thì lần máy lên sau mới có tác dụng.

## Mở app nhanh

- Nút chỉ gán **bấm 1 lần**: app mở ngay lúc ngón tay vừa nhấn xuống.
- Có gán thêm bấm 2 hoặc 3 lần: bấm 1 lần phải chờ 0,3 giây xem có bấm tiếp không. Chỉnh ở **Cài đặt** → **Nhịp bấm**:
  muốn ăn nhanh hơn thì chọn **Rất nhanh** (0,2 giây), hay bị tính thiếu lần thì chọn chậm hơn.
- App hiện ra liền, không trượt như lúc bấm icon (Android 9 mất tới 0,6 giây cho đoạn trượt).
- Máy lên được chừng 20 giây thì các app đã gán được nạp sẵn, nằm chờ phía sau chứ không hiện lên, nên lần mở đầu
  tiên cũng đỡ chờ. App nặng như YouTube thì thấy rõ, app nhẹ thì gần như không khác. Vừa gán app nào thì app đó
  cũng được nạp sẵn luôn. App bị **Buộc dừng**, chưa mở lần nào, hoặc lúc máy đang thiếu bộ nhớ thì không nạp.
  Máy cần bộ nhớ thì vẫn dọn các app này như thường.

## Tự cập nhật

Mỗi lần máy lên, rồi cứ 6 tiếng một lần, AutoKey hỏi thư mục `apk/` trên nhánh `main` của kho này xem có bản mới không.
Có thì tải về để đó, lần máy lên sau nhắc một lần. **Chỉ cài khi có người bấm**, vì lúc cài nút vô lăng ngưng chừng 20 giây.
Các nút đã gán còn nguyên.

- Muốn cài thì đỗ xe, mở AutoKey, bấm **Có bản mới** ở góc trên bên phải → **Cài ngay**. Chưa thấy nút đó thì vào
  **Cài đặt** → **Cập nhật** để hỏi lại. Tắt tự tải cũng ở đó.
- Bản `2026123002` trở về trước thì khác: tải xong, lần máy lên sau là tự cài.
- Đầu máy phải có mạng. Không có mạng, hoặc tắt máy lúc đang tải, thì lần sau tự tải lại.
- File phải đúng cỡ và đúng mã SHA-256 ghi trong `apk/phien-ban.json`, đúng khóa ký, thì mới được cài. Không cài được thì
  bản cũ vẫn chạy, lý do ghi trong **Nhật ký**.
- Bản `2026122402` trở về trước chưa có phần này, phải cài tay lên bản mới một lần.
- **Ai đẩy được lên nhánh `main` thì đổi được app trên xe**: khóa ký là khóa công khai của Android, không giữ cửa được.
  Giữ kỹ tài khoản GitHub, bật xác thực hai bước.

Phát hành bản mới: tăng `NEW_VERSION`, sửa `NEWS` trong `patch.py`, đẩy mã lên cho GitHub dựng, rồi chép `AutoKey.apk` và
`phien-ban.json` vừa dựng vào `apk/` trên `main`. Hai file phải đi chung.

## Cài

1. Tải [**AutoKey.apk**](apk/AutoKey.apk?raw=true) (bản `2027010106`, chừng 24 MB), chép vào USB.
2. Cài `AutoKey.apk` đè lên AutoKeyServer (trình quản lý file, hoặc `adb install -r AutoKey.apk`).
   Đừng gỡ bản cũ trước. Phần xử lý phím tự chạy lại, không cần khởi động lại đầu máy.
3. Bấm **Mở** ngay trên màn hình cài xong, hoặc mở icon **AutoKey**. Góc trên bên trái phải là **● Đang chạy từ …**.
4. Bấm nút MODE trên vô lăng, nút đó phải nháy sáng trên hình.
5. Chạm một ô, ví dụ **MODE · Bấm 2 lần**, rồi chạm app ở bên phải hoặc việc khác ở bên trái là xong.
   Từ bản `2026123001` khỏi tìm ô: đang mở AutoKey, bấm MODE 2 lần trên vô lăng thì đúng ô đó tự mở ra.

Vẫn báo **Chưa chạy** thì khởi động lại đầu máy một lần.

Từ đó nó tự chạy ngầm mỗi lần máy lên, không hiện gì trên màn hình trừ app chọn ở ô **Lúc máy lên**. Muốn kiểm tra:
khởi động lại đầu máy, bấm nút trên vô lăng trước, rồi mở AutoKey xem giờ ở **● Đang chạy từ …** có đúng lúc máy lên
không. **Nhật ký** cũng có dòng `Bắt đầu chạy bản …, … giây sau khi bật máy`.

File trong thư mục `apk/` là bản GitHub dựng và đã chạy thử trên máy ảo. Bản dựng của từng lần sửa code nằm ở
tab **Actions** → lần chạy "Build APK" → mục **AutoKey** cuối trang.

Không thấy icon trên màn hình thì mở bằng máy tính:

```
adb shell am start -n com.flyme.auto.keyserver/vn.cockpit.keyhook.SettingsActivity
```

## Gỡ, quay về bản gốc

Gỡ bản cập nhật rồi khởi động lại đầu máy, xe dùng lại AutoKeyServer có sẵn:

```
adb uninstall com.flyme.auto.keyserver
```

Không có máy tính: thử vào Cài đặt → Ứng dụng → AutoKeyServer → Gỡ bản cập nhật.

## Lưu ý

- Bấm lố tay thì cái dư bị bỏ qua: nút gán tới 2 lần mà bấm liền 3, 4 cái thì vẫn chỉ tính là 2 lần.
- App đã gán mà bị gỡ khỏi máy: bấm nút thì hiện dòng báo, và ô đó thành chữ đỏ trong AutoKey.
- Bản vá dựa trên AutoKeyServer `26020313`. Đầu máy chạy bản khác (ví dụ `260107718`) thì cài xong
  phải thử lại **tất cả** nút vô lăng (âm lượng, chuyển bài, nghe gọi, giọng nói). Có nút lỗi thì gỡ ra.
- Nếu đang dùng **Coon**, Coon sẽ không nhận được MODE / GEELY nữa.
- Nếu Coon cài một bản AutoKeyServer mới hơn, nó ghi đè bản này và AutoKey mất.
- Chưa gán ô **Giữ** thì giữ lâu tính như bấm 1 lần. Riêng khi 1 lần đang để "như xe": giữ MODE từ 1,2 giây không làm gì,
  giống xe.
- App đã gán mà đổi icon (YouTube ReVanced có mục này) hay cập nhật bản mới thì nút vẫn mở được, không phải gán lại.
- Đang số lùi và camera 360 đang toàn màn hình thì không mở app khác.
- Phím không ăn: mở AutoKey, **Cài đặt** → **Nhật ký**, bấm thử vài lần rồi chụp màn hình gửi để sửa.

## Chạy thử trên máy ảo, phần mềm giả lập

Cài `AutoKey.apk` lên giả lập thì mở được màn hình gán nút, nhưng báo **Máy này không phải xe, nút không chạy**:
giả lập thiếu thư viện `android.car` và `com.ecarx.xui` của xe. AutoKeyServer gốc của xe thì sập luôn.

`test/may-ao/build.sh` ghép thêm một "xe giả" thành bản giả lập, icon tên **AutoKey giả lập**. Bản này có bảng nút
nổi trên mọi app: bấm GEELY, MODE, nút trò chuyện, nút nhạc bằng chuột như bấm nút thật. Kéo bảng để dời chỗ, bấm dấu trừ để thu gọn.
Camera 360 thì hiện một hình giả. Có bản mới thì nó chỉ báo, phải cài tay. **Chỉ dùng cho giả lập, đừng cài lên ô tô.**

Cài mới thì **mở AutoKey một lần**, từ đó bảng nút tự hiện mỗi lần giả lập khởi động. Android không cho app vừa cài,
chưa mở lần nào, tự chạy. Trên xe AutoKey là app hệ thống nên không bị luật này.

```
sdkmanager "emulator" "platform-tools" "system-images;android-28;default;x86_64"
avdmanager create avd -n hu9 -k "system-images;android-28;default;x86_64"
emulator -avd hu9 &
python3 patch.py
bash test/may-ao/build.sh AutoKey.apk AutoKey-gia-lap.apk keys/platform.p12
adb install -r AutoKey-gia-lap.apk
```

Giả lập phải dùng khóa platform của AOSP thì mới cài được. Mới thử trên Android 9, giống xe.

`mvn -f test/don-vi test` thử từng phần của mã trên máy tính, không cần máy ảo, chừng nửa phút. GitHub cũng chạy nó mỗi lần
đẩy mã lên.

### Chấm tự động

Trên GitHub: tab **Actions** → **Build APK** → **Run workflow**, hoặc ghi `[thử máy ảo]` trong lời nhắn commit. GitHub dựng APK rồi thử
chính file đó trên hơn một tá máy ảo cùng lúc, mỗi máy một nhóm bài. Trang của lần chạy hiện từng máy tới đâu, bài nào hỏng.

Trên máy tính có KVM thì cũng chạy y vậy (cần Android SDK, Java 17, Python 3):

```bash
bash test/may-ao/chay.sh chuan-bi AutoKey.apk
```

```bash
bash test/may-ao/chay.sh nut nhac man-hinh noi
```

| Nhóm | Thử gì |
|---|---|
| `cai-xong` | Như người vừa cài lần đầu: máy trắng, không bấm gì, bộ nghe thật phải tự tải rồi nút trò chuyện nói được liền; mạng chậm, mạng đứt hoài, mất mạng, tắt ngang thì tải tiếp (`mang-cham.py`) |
| `dien-thoai` | Gửi mã khóa Gemini từ điện thoại: giải hình mã trên màn hình xe, mở trang, gửi mã; mã sai, mã mới tạo, mất mạng, không có wifi |
| `nut`, `nhac` | MODE / GEELY / trò chuyện, cả lúc đang lùi xe; nút nhạc với hai app nhạc giả, một cái đóng vai YouTube, một cái đóng vai app theo xe |
| `man-hinh`, `may-len` | Chạm từng ô, từng mục như người dùng; khởi động lại máy để thử ô "Lúc máy lên" |
| `soat` | Đi hết mọi màn ở bốn cỡ màn hình, tìm chữ bị cắt, chữ mờ, nút nhỏ quá, câu lỗi của máy lọt ra; thử nút quay lại |
| `do-muot` | Đo thời gian mở, độ mượt lúc cuộn, độ trễ từ nút tới app, chip và bộ nhớ lúc để yên; so với app Cài đặt của Android trên cùng máy |
| `nam-y` | Nói "đồng ý" thay cho bấm nút, chữ hiện theo lời nói, bấm nút nào mở ô đó, nhắc đóng kính lúc tắt máy, chào lúc lên xe |
| `noi`, `xe-loi`, `gemini`, `tro-chuyen` | Phát câu nói thử vào micro giả: ra lệnh, xe trở chứng, câu lạ nhờ Gemini, trò chuyện. Gemini ở đây là giả, không cần mã khóa |
| `goi-ten` | "Bống ơi" thay cho bấm nút: gọi người khác thì im, app khác mở micro thì nhường, màn hình tắt, sập, tắt đi thì trả hết máy |
| `cap-nhat` | Tự cập nhật với hai bản cũ / mới và một GitHub giả: lúc suôn sẻ, và lúc mất mạng, mạng đứt hoài, tắt ngang, máy hết chỗ, giờ sai, file ký lạ |
| `ben` | Bấm loạn xạ và ra lệnh liên tục, coi có sập, treo, phình bộ nhớ không |

Máy không có KVM vẫn chạy được (chậm):
`ANDROID_I_WANT_MY_TCG=yes emulator -avd hu9 -accel off -no-window`.

## Mã nguồn

| Chỗ | Là gì |
| --- | --- |
| `apk/` | File APK để cài, và tờ khai `phien-ban.json` để app trên xe biết có bản mới |
| `patch.py` | Tải APK gốc, sửa chỗ nhận nút và chỗ gửi lệnh nhạc, thêm mã và màn hình, ký lại |
| `axml.py` | Thêm vào manifest màn hình AutoKey, chỗ nhận tin máy vừa lên, việc tự cập nhật |
| `arsc.py`, `icon/` | Đổi icon app sang icon AutoKey |
| `src/` | Đếm số lần bấm, làm việc đã gán, quay về app trước, tự mở app lúc máy lên, nạp sẵn app, chọn app cho nút nhạc, tự cập nhật, màn hình cài đặt |
| `assets/` | Ảnh vô lăng trên màn hình gán nút (lấy từ app Coon), trang hiện trên điện thoại lúc gửi mã khóa Gemini, mấy câu hỏi lại và lời nhắc đọc sẵn (`doc/`, làm bằng `tools/doc-san.py`) |
| `stubs/` | Khai báo giả các lớp có sẵn trong AutoKeyServer, chỉ để biên dịch |
| `test/don-vi/` | Thử từng phần của mã: đếm bấm, mở app, nút nhạc, tự cập nhật, màn hình cài đặt |
| `test/may-ao/` | "Xe giả" có bảng nút trên màn hình, app nhạc giả, GitHub giả và kịch bản chạy thử trên máy ảo |

Build trên máy tính: `bash tools/tao-khoa-platform.sh tai`, rồi `python3 patch.py`
(cần JDK, Maven, Android SDK trong `ANDROID_HOME`).
