package vn.cockpit.keyhook;

import android.content.Context;
import android.provider.Settings;

/** Kết quả tìm bài GIẢ, chỉ có ở bản giả lập: mã video ghi ở test_bai. Không ghi gì thì tìm trên YouTube thật. */
final class BaiGia {
    static String id() throws ReflectiveOperationException {
        Object app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
        String v = Settings.Global.getString(((Context) app).getContentResolver(), "test_bai");
        return v == null || v.isEmpty() || v.equals("null") ? null : v;
    }
}
