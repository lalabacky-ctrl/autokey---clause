package vn.cockpit.keyhook;

import android.content.Context;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;


/**
 * Gemini GIẢ, chỉ có ở bản giả lập. Ghi ở test_gemini: tên lệnh cách nhau bằng dấu chấm phẩy, "trong" là không phải lệnh,
 * số là mã lỗi (viết thêm lời báo đằng sau cũng được), "noi:..." là lời trò chuyện, "ten:Bống;vai:...;giong:Xéo xắt;noi:..." là có dặn tên, vai, văn phong, "cham" là 5 giây mới trả lời, "im" là im luôn. Dấu | ngăn các lần hỏi. Không ghi gì thì hỏi Gemini thật.
 */
final class GeminiGia {
    /** Đang có câu trả lời giả để lấy. */
    static boolean on() throws Exception {
        Context app = (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
        String v = android.provider.Settings.Global.getString(app.getContentResolver(), "test_gemini");
        return v != null && !v.isEmpty();
    }

    static String answer(String heard) throws Exception {
        Object app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
        String v = take((Context) app, heard);
        if (v == null || v.isEmpty()) return null;
        SystemClock.sleep(v.equals("cham") ? 5_000 : 700);
        if (v.matches("\\d{3}\\b.*")) throw new Exception(v);
        if (v.equals("im")) throw new java.net.SocketTimeoutException(v);
        if (v.matches("(ten:[^;]*;)?(vai:[^;]*;)?(giong:[^;]*;)?noi:.*")) {
            JSONObject said = new JSONObject().put("lenh", new JSONArray());
            for (String part : v.split(";(?=(?:vai|giong|noi):)")) said.put(part.substring(0, part.indexOf(':')), part.substring(part.indexOf(':') + 1));
            return new JSONObject().put("choices", new JSONArray().put(new JSONObject().put("message", new JSONObject().put("content", said.toString())))).toString();
        }
        String all = v.equals("trong") ? "" : v.equals("cham") ? "\\\"Bật điều hòa\\\"" : "\\\"" + v.replace(";", "\\\",\\\"") + "\\\"";
        return "{\"choices\":[{\"message\":{\"content\":\"{\\\"lenh\\\":[" + all + "]}\"}}]}";
    }

    /** Vừa ngừng nói là app hỏi trước, nghe lại trọn câu mà lệch một chữ thì hỏi lại: vẫn là lượt đó, đừng lấy câu trả lời của lượt sau. Lần trước bị từ chối thì đây là lần hỏi kế. */
    private static final long SAME_TURN_MS = 2_500;
    private static String lastHeard, lastAnswer;
    private static long lastAt;

    private static synchronized String take(Context app, String heard) {
        long now = SystemClock.elapsedRealtime();
        boolean again = lastHeard != null && !heard.equals(lastHeard) && now - lastAt < SAME_TURN_MS;
        if (!again || lastAnswer != null && lastAnswer.matches("\\d{3}\\b.*|im")) lastAnswer = TiengGia.next(app, "test_gemini");
        lastHeard = heard;
        lastAt = now;
        return lastAnswer;
    }
}
