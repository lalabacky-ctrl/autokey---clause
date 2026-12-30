package vn.cockpit.keyhook;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Mấy câu đọc sẵn nằm trong APK: máy hỏi lại, máy nhắc, máy chào. Có liền, khỏi mạng, khỏi tải giọng đọc.
 * Muốn thêm câu thì chạy tools/doc-san.py.
 */
final class Clips {
    static final int RATE = 16_000;
    static final String ALL = "Làm hết mấy việc này nha?";

    private Clips() {
    }

    /** "Mở cửa sổ trời nha?" nằm trong file mo-cua-so-troi-nha.adpcm. */
    static String file(String sentence) {
        return Phrases.bare(sentence).replaceAll("[^a-z0-9]+", " ").trim().replace(' ', '-') + ".adpcm";
    }

    /** @return các mẫu tiếng từ -1 tới 1 */
    static float[] read(Context c, String sentence) throws IOException {
        try (InputStream in = c.getAssets().open("autokey/doc/" + file(sentence))) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] some = new byte[8192];
            for (int n = in.read(some); n > 0; n = in.read(some)) all.write(some, 0, n);
            return unpack(all.toByteArray());
        }
    }

    /** Mỗi mẫu 4 bit: đoán theo mẫu trước, chỉ ghi phần lệch (ADPCM). Phải y như nen() trong tools/doc-san.py. */
    static float[] unpack(byte[] packed) {
        float[] all = new float[packed.length * 2];
        int last = 0, step = 0;
        for (int n = 0; n < all.length; n++) {
            int code = packed[n / 2] >> n % 2 * 4 & 15, by = (2 * (code & 7) + 1) * (int) (7 * Math.pow(1.1, step) + 0.5) / 8;
            last = Math.max(-32768, Math.min(32767, code < 8 ? last + by : last - by));
            step = Math.max(0, Math.min(88, step + ((code & 7) < 4 ? -1 : 2 * ((code & 7) - 3))));
            all[n] = last / 32768f;
        }
        return all;
    }

    /** Câu hỏi đọc to trước khi làm việc này: chỉ nói phần kính, vì chỉ phần đó mới phải hỏi. */
    static String question(Iterable<String> actions) {
        String only = null;
        for (String one : actions) {
            if (!Vehicle.needsConfirm(one)) continue;
            if (only != null) return ALL;
            only = Vehicle.asked(one);
            if (only == null) return ALL;
        }
        return only == null ? ALL : only + " nha?";
    }
}
