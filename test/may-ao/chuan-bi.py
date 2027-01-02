"""Chuẩn bị đồ cho mấy bài thử giọng nói: chuan-bi.py <thư mục ra>. Cần: pip install numpy sherpa-onnx==1.12.26

Ra ba thư mục: giong-noi (bộ nghe) và giong-doc (giọng đọc) là đúng mấy file app tải về xe, tieng là các câu thử do giọng đó đọc.
"""
import hashlib
import pathlib
import re
import sys
import time
import urllib.request
import wave

import numpy as np
import sherpa_onnx

# Câu đọc lên, và chữ bộ nghe phải nghe ra khi nó không y như câu đọc.
CAU = {
    "24-do": ("hai mươi bốn độ",),
    "bai-ke": ("bài tiếp theo",),
    "bat-may-lanh": ("bật máy lạnh",),
    "bo-ten": ("thôi bỏ cái tên đó đi",),
    "bong-nong": ("Bống ơi nóng quá", r"\S+ ơi nóng quá"),
    "dat-ten": ("từ giờ em tên là Bống nha", r"từ giờ em tên là bống nh\S+"),
    "dong-y": ("đồng ý",),
    "dung-mo": ("đừng mở cửa sổ trời",),
    "goi-ten": ("Bống ơi", r"(bống|bốn|bông) ơi"),
    "goi-ten-lenh": ("Bống ơi bật máy lạnh", r"(bống|bốn|bông) ơi bật máy lạnh"),
    "goi-nguoi-khac": ("mẹ ơi ăn cơm chưa",),
    "hai-viec": ("đóng cửa sổ trời rồi bật điều hòa",),
    "gio-chin": ("tăng gió lên mức chín",),
    "khong-phai-lenh": ("chiều nay ăn cơm ở đâu",),
    "khoan-da": ("khoan đã", r"khoan đ\S+"),
    "lanh-nhat": ("để mười sáu độ", "(để )?mười sáu độ"),
    "man-hinh-chinh": ("về màn hình chính",),
    "mo-bai": ("mở bài lạc trôi", "mở bài .+"),
    "mo-nhac": ("mở nhạc lên đi", "mở nhạc( lên)?( đi)?"),
    "mo-camera": ("mở ca mê ra", "mở camera"),
    "mo-noc": ("mở cửa sổ trời",),
    "nong-qua": ("nóng quá",),
    "nua-kinh": ("mở kính ba mươi phần trăm",),
    "suoi-ghe": ("mở ghế mát lên", "mở ghế m[áắ]t lên"),
    "tam-su": ("tâm sự",),
    "tang-am-luong": ("tăng âm lượng",),
    "thoi-dung-mo": ("thôi đừng mở",),
    "tat-camera": ("tắt ca mê ra đi", "tắt camera đi"),
    "xeo-xat": ("từ giờ nói xéo xắt nha", "từ giờ nói .*"),
    "youtube": ("mở diu túp", "mở (youtube|you t.*|diu t.*)"),
}
HZ = 16000


def tai(ra):
    """Tải hai bộ file ghi trong Voice.java, đối chiếu SHA-256, rồi sửa y như Voice.Part.fit sửa trên xe."""
    ma = pathlib.Path(__file__).parents[2].joinpath("src/vn/cockpit/keyhook/Voice.java").read_text(encoding="utf-8")
    ten = dict(re.findall(r'(\w+) = "([^"]+)"', ma))
    duoi = b""
    for dong in re.search(r'about\("([^"]+)"\)', ma)[1].split(","):
        a, b = dong.encode().split(b"=")
        mot = b"\n%c%b\x12%c%b" % (len(a), a, len(b), b)
        duoi += b"r%c%b" % (len(mot), mot)
    for bo, nguon, ds in re.findall(r'new Kit\("([^"]+)", "([^"]+)",(.*?)\);\n\n', ma, re.S):
        for file, rieng, sha256 in re.findall(r'new Part\((.+?),\s+(?:"(https://[^"]+)",\s+)?[\d_]+, "([0-9a-f]{64})"\)', ds):
            file = "".join(ten.get(p) or p.strip('"') for p in file.split(" + "))
            cho = ra / bo / file
            if cho.exists():
                continue
            for lan in range(5):  # mạng của máy thử lâu lâu đứt ngang
                try:
                    ruot = urllib.request.urlopen((rieng or nguon) + file, timeout=60).read()
                    break
                except OSError:
                    if lan == 4:
                        raise
                    time.sleep(5 * (lan + 1))
            assert hashlib.sha256(ruot).hexdigest() == sha256, f"{cho} tải về không đúng"
            if file == ten["VOICE"]:
                ruot += duoi
            elif file == ten["SOUNDS"]:
                ruot = ruot.replace(b"\n^ 1\n", b"\n^ 3\n")
            cho.parent.mkdir(parents=True, exist_ok=True)
            cho.write_bytes(ruot)


def nen(giay):
    """Im lặng của micro thật: vẫn có chút tạp âm. Toàn số 0 thì app tưởng app khác đang giữ micro."""
    return np.random.default_rng(1).integers(-3, 4, int(HZ * giay)) / 32768


def ghi(file, tieng):
    with wave.open(str(file), "wb") as w:
        w.setparams((1, 2, HZ, 0, "NONE", ""))
        w.writeframes((np.clip(tieng, -1, 1) * 32767).astype("<i2").tobytes())


def main():
    ra = pathlib.Path(sys.argv[1])
    tai(ra)
    doc, nghe, tieng = ra / "giong-doc", ra / "giong-noi", ra / "tieng"
    tieng.mkdir(exist_ok=True)
    giong = sherpa_onnx.OfflineTts(sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(
        vits=sherpa_onnx.OfflineTtsVitsModelConfig(model=str(next(doc.glob("*.onnx"))), tokens=str(doc / "tokens.txt"),
                                                   data_dir=str(doc / "espeak-ng-data"), noise_scale=.5, noise_scale_w=.333))))
    tai_nghe = sherpa_onnx.OfflineRecognizer.from_transducer(
        *(str(next(nghe.glob(f"{phan}*.onnx"))) for phan in ("encoder", "decoder", "joiner")), tokens=str(nghe / "config.json"))
    for ten, (cau, *mau) in CAU.items():
        for toc_do in (1, .95, .9, 1.05, .85, 1.1) * 10:  # mỗi lần đọc ra một kiểu hơi khác: đọc tới khi nghe rõ
            a = giong.generate(cau, speed=toc_do)
            dai = len(a.samples) * HZ // a.sample_rate
            a = np.fft.irfft(np.fft.rfft(a.samples)[:dai // 2 + 1], dai) * dai / len(a.samples)
            a = np.concatenate([nen(.4), a, nen(.6)])
            # Ra lệnh thì app nghe thêm chừng 1 giây sau câu nói, trò chuyện thì lâu hơn: đoạn im dài ngắn khác nhau cũng phải nghe ra như nhau.
            for them in (0, .6, 1.2):
                luot = tai_nghe.create_stream()
                luot.accept_waveform(HZ, np.concatenate([a, nen(them)]))
                tai_nghe.decode_stream(luot)
                ra_chu = luot.result.text.lower().strip()
                if not re.fullmatch(mau[0] if mau else cau, ra_chu):
                    break
            else:
                break
        else:
            sys.exit(f"{ten}: đọc “{cau}” mà bộ nghe cứ ra “{ra_chu}”")
        print(f"{ten:16} tốc độ {toc_do}: {ra_chu}")
        ghi(tieng / f"{ten}.wav", a)
    ghi(tieng / "im-lang.wav", nen(5))


main()
