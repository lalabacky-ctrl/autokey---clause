"""Chuẩn bị đồ cho mấy bài thử giọng nói: chuan-bi.py <thư mục ra>. Cần: pip install numpy sherpa-onnx==1.12.26

Ra ba thư mục: giong-noi (bộ nghe) và giong-doc (giọng đọc) là đúng mấy file app tải về xe, tieng là các câu thử do giọng đó đọc.
"""
import hashlib
import pathlib
import re
import sys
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
    "dat-ten": ("từ giờ em tên là Bống nha", "từ giờ em tên là .*"),
    "dung-mo": ("đừng mở cửa sổ trời",),
    "hai-viec": ("đóng cửa sổ trời rồi bật điều hòa",),
    "khong-phai-lenh": ("chiều nay ăn cơm ở đâu",),
    "man-hinh-chinh": ("về màn hình chính",),
    "mo-camera": ("mở ca mê ra", "mở camera"),
    "mo-noc": ("mở cửa sổ trời",),
    "nong-qua": ("nóng quá",),
    "nua-kinh": ("mở kính ba mươi phần trăm",),
    "suoi-ghe": ("mở ghế mát lên", "mở ghế m[áắ]t lên"),
    "tam-su": ("tâm sự",),
    "tang-am-luong": ("tăng âm lượng",),
    "tat-camera": ("đóng ca mê ra lại", "đóng camera lại"),
    "xeo-xat": ("từ giờ nói xéo xắt nha", "từ giờ nói .*"),
    "youtube": ("mở diu túp", "mở (youtube|you t.*|diu t.*)"),
}
HZ = 16000


def tai(ra):
    """Tải hai bộ file ghi trong Voice.java, đối chiếu SHA-256."""
    ma = pathlib.Path(__file__).parents[2].joinpath("src/vn/cockpit/keyhook/Voice.java").read_text(encoding="utf-8")
    ten = dict(re.findall(r'(\w+) = "([^"]+)"', ma))
    for bo, nguon, ds in re.findall(r'new Kit\("([^"]+)", "([^"]+)",(.*?)\);', ma, re.S):
        for file, sha256 in re.findall(r'new Part\((.+?), [\d_]+, "([0-9a-f]{64})"\)', ds):
            file = "".join(ten.get(p) or p.strip('"') for p in file.split(" + "))
            cho = ra / bo / file
            if not cho.exists():
                cho.parent.mkdir(parents=True, exist_ok=True)
                urllib.request.urlretrieve(nguon + file, cho)
            assert hashlib.sha256(cho.read_bytes()).hexdigest() == sha256, f"{cho} tải về không đúng"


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
                                                   data_dir=str(doc / "espeak-ng-data")))))
    tai_nghe = sherpa_onnx.OfflineRecognizer.from_transducer(
        *(str(next(nghe.glob(f"{phan}*.onnx"))) for phan in ("encoder", "decoder", "joiner")), tokens=str(nghe / "config.json"))
    for ten, (cau, *mau) in CAU.items():
        for toc_do in (1, .95, .9, 1.05, .85, 1.1) * 10:  # mỗi lần đọc ra một kiểu hơi khác: đọc tới khi nghe rõ
            a = giong.generate(cau, speed=toc_do)
            dai = len(a.samples) * HZ // a.sample_rate
            a = np.fft.irfft(np.fft.rfft(a.samples)[:dai // 2 + 1], dai) * dai / len(a.samples)
            a = np.concatenate([np.zeros(HZ * 4 // 10), a, np.zeros(HZ * 6 // 10)])
            luot = tai_nghe.create_stream()
            luot.accept_waveform(HZ, a)
            tai_nghe.decode_stream(luot)
            ra_chu = luot.result.text.lower().strip()
            if re.fullmatch(mau[0] if mau else cau, ra_chu):
                break
        else:
            sys.exit(f"{ten}: đọc “{cau}” mà bộ nghe cứ ra “{ra_chu}”")
        print(f"{ten:16} tốc độ {toc_do}: {ra_chu}")
        ghi(tieng / f"{ten}.wav", a)
    ghi(tieng / "im-lang.wav", np.zeros(HZ * 5))


main()
