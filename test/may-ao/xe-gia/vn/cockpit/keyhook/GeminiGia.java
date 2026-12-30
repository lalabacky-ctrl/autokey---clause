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
    static String answer(String heard) throws Exception {
        Object app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
        String v = TiengGia.next((Context) app, "test_gemini");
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
}
