package vn.cockpit.keyhook;

import android.content.Context;
import android.provider.Settings;

/** Giọng đọc GIẢ, chỉ có ở bản giả lập: ghi 1 ở test_doc thì mỗi chữ cái là 60 ms tiếng "tu". Không ghi thì đọc giọng thật. */
final class GiongGia implements Speaker.Reader {
    private static final int RATE = 22_050;

    static Speaker.Reader open(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), "test_doc", 0) == 1 ? new GiongGia() : null;
    }

    @Override public int rate() {
        return RATE;
    }

    @Override public float[] read(String sentence) {
        float[] all = new float[RATE * 60 / 1000 * sentence.length()];
        for (int i = 0; i < all.length; i++) all[i] = (float) (0.2 * Math.sin(i * 0.08));
        return all;
    }
}
