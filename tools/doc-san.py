"""Đọc sẵn mấy câu máy hỏi, máy nhắc, máy chào thành assets/doc/*.adpcm: doc-san.py <thư mục giọng đọc> <thư mục bộ nghe>

Giọng đọc là đúng bộ mà Voice.java tải về xe (test/may-ao/chuan-bi.py tải giùm). Cần: pip install numpy scipy sherpa-onnx==1.12.26
File ra: 16 kHz, một kênh, mỗi mẫu 4 bit, Clips.java giải. Tên file là câu đó bỏ dấu, nối bằng gạch.
"""
import pathlib
import re
import sys
import unicodedata

import numpy as np
import sherpa_onnx
from scipy.signal import resample_poly

HZ = 16000
KINH = ("cửa sổ trời", "kính bên lái", "kính bên phụ", "kính sau bên trái", "kính sau bên phải", "hết kính")
CAU = [f"{lam} {k} nha?" for k in KINH for lam in ("Mở", "Đóng", "Mở một phần")] + [
    "Hé cửa sổ trời nha?", "Làm hết mấy việc này nha?",
    "Kính còn mở, đóng lại nha?", "Cửa sổ trời còn mở, đóng lại nha?", "Kính với cửa sổ trời còn mở, đóng lại nha?",
    "Chào buổi sáng, chúc đi đường bình an.", "Chào buổi trưa, chúc đi đường bình an.",
    "Chào buổi chiều, chúc đi đường bình an.", "Chào buổi tối, chúc đi đường bình an.", "Chúc đi đường bình an."]


def tron(cau):
    """Bỏ dấu, chữ thường, chỉ còn chữ và khoảng trắng."""
    s = unicodedata.normalize("NFD", cau.lower().replace("đ", "d"))
    return re.sub(r"[^a-z0-9]+", " ", re.sub(r"[\u0300-\u036f]", "", s)).strip()


def buoc(i):
    return int(7 * 1.1 ** i + 0.5)


def nen(mau):
    """Mỗi mẫu 4 bit: đoán theo mẫu trước, chỉ ghi phần lệch (ADPCM). Clips.java làm ngược lại, hai bên phải y nhau."""
    ra, truoc, i = bytearray(), 0, 0
    mau = np.concatenate([mau, np.zeros(len(mau) % 2)])
    for n, m in enumerate(np.clip(np.round(mau * 32767), -32768, 32767).astype(int)):
        lech, b = m - truoc, buoc(i)
        ma = min(7, abs(lech) * 4 // b)
        cong = (2 * ma + 1) * b // 8
        truoc = max(-32768, min(32767, truoc + (-cong if lech < 0 else cong)))
        i = max(0, min(88, i + (-1 if ma < 4 else 2 * (ma - 3))))
        ma |= 8 if lech < 0 else 0
        if n % 2:
            ra[-1] |= ma << 4
        else:
            ra.append(ma)
    return bytes(ra)


def main():
    doc, nghe = map(pathlib.Path, sys.argv[1:3])
    giong = sherpa_onnx.OfflineTts(sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(
        vits=sherpa_onnx.OfflineTtsVitsModelConfig(model=str(next(doc.glob("*.onnx"))), tokens=str(doc / "tokens.txt"),
                                                   data_dir=str(doc / "espeak-ng-data"), noise_scale=.5, noise_scale_w=.333))))
    tai = sherpa_onnx.OfflineRecognizer.from_transducer(
        *(str(next(nghe.glob(f"{phan}*.onnx"))) for phan in ("encoder", "decoder", "joiner")), tokens=str(nghe / "config.json"))
    ra = pathlib.Path(__file__).resolve().parents[1] / "assets/doc" if len(sys.argv) < 4 else pathlib.Path(sys.argv[3])
    ra.mkdir(parents=True, exist_ok=True)
    tong = 0
    for cau in CAU:
        ten = tron(cau).replace(" ", "-") + ".adpcm"
        if (ra / ten).exists():  # muốn đọc lại câu nào thì xóa file câu đó
            continue
        for lan in range(40):  # mỗi lần đọc ra một kiểu hơi khác: đọc tới khi chính bộ nghe trên xe nghe rõ từng chữ
            a = giong.generate(cau, speed=1.0)
            x = resample_poly(np.array(a.samples), HZ, a.sample_rate)
            to = np.flatnonzero(np.abs(x) > .02 * np.abs(x).max())
            x = x[max(0, to[0] - HZ // 50):to[-1] + HZ // 20]
            x = x / np.abs(x).max() * .8
            luot = tai.create_stream()
            luot.accept_waveform(HZ, np.concatenate([np.zeros(HZ // 2), x, np.zeros(HZ // 2)]).astype("f4"))
            tai.decode_stream(luot)
            chu = tron(luot.result.text)
            if chu == tron(cau):
                break
        else:
            print(f"  chưa rõ: {cau} -> {chu}")
        goi = nen(x)
        tong += len(goi)
        (ra / ten).write_bytes(goi)
        print(f"{len(x) / HZ:.2f} giây {len(goi):6} B  lần {lan + 1:2}  {cau}")
    print("cả thảy", tong, "B,", len(CAU), "câu")


main()
