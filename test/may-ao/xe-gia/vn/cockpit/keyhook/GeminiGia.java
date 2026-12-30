package vn.cockpit.keyhook;

import android.content.Context;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * Gemini GIẢ, chỉ có ở bản giả lập. Ghi ở test_gemini: tên lệnh cách nhau bằng dấu chấm phẩy, "trong" là không phải lệnh,
 * số là mã lỗi, "cham" là 5 giây mới trả lời. Không ghi gì thì hỏi Gemini thật.
 */
final class GeminiGia {
    static String answer(String heard) throws Exception {
        Object app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
        String v = Settings.Global.getString(((Context) app).getContentResolver(), "test_gemini");
        if (v == null || v.isEmpty()) return null;
        SystemClock.sleep(v.equals("cham") ? 5_000 : 700);
        if (v.matches("\\d{3}")) throw new Exception(v);
        String all = v.equals("trong") ? "" : v.equals("cham") ? "\\\"Bật điều hòa\\\"" : "\\\"" + v.replace(";", "\\\",\\\"") + "\\\"";
        return "{\"steps\":[{\"type\":\"model_output\",\"content\":[{\"type\":\"text\",\"text\":\"{\\\"lenh\\\":[" + all + "]}\"}]}]}";
    }
}
