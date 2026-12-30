package vn.cockpit.keyhook;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Nhờ Gemini hiểu giùm câu mà máy không hiểu. Tùy chọn, mặc định tắt: ai muốn thì tự lấy mã khóa của mình rồi dán vào.
 *
 * Chỉ gửi chữ của câu đó, không gửi tiếng nói, không gửi gì về xe hay người dùng. Gemini chỉ được chọn trong danh sách
 * tên lệnh có sẵn, rồi Phrases.chosen soát lại: nó trả về gì lạ thì bỏ. Kính và cửa sổ trời vẫn phải bấm nút đồng ý.
 */
final class Gemini {
    private static final String TAG = "AutoKey";
    private static final String WHERE = "https://generativelanguage.googleapis.com/v1beta/interactions";
    private static final String MODEL = "gemini-3.5-flash-lite";
    private static final int CONNECT_MS = 3_000, READ_MS = 6_000, MOST_BYTES = 64 * 1024, MOST_WORDS = 40;
    /** Hết lượt thì nghỉ chừng này, kẻo câu nào cũng phải chờ để rồi bị từ chối. */
    private static final long REST_MS = 60_000;

    /** Không dùng được, lời để hiện cho người lái. */
    static final class Refused extends Exception {
        /** Mã khóa sai: hỏi nữa cũng vậy. */
        final boolean badKey;

        Refused(String message, boolean badKey) {
            super(message);
            this.badKey = badKey;
        }
    }

    private static volatile HttpURLConnection calling;
    private static long restUntil;

    private Gemini() {
    }

    // ---------------- mã khóa ----------------

    /** Nằm trong thư mục riêng của app chứ không ở Settings.Global: chỗ đó app nào cũng đọc được. */
    private static File file(Context c) {
        return new File(c.getFilesDir(), "gemini");
    }

    /** @return null nếu chuỗi này không thể là mã khóa */
    static String clean(String typed) {
        String key = typed == null ? "" : typed.replaceAll("\\s+", "");
        return key.matches("[A-Za-z0-9._\\-]{20,200}") ? key : null;
    }

    static void save(Context c, String key) throws IOException {
        restUntil = 0;
        if (key == null) Files.deleteIfExists(file(c).toPath());
        else Files.write(file(c).toPath(), key.getBytes(StandardCharsets.US_ASCII));
    }

    private static String key(Context c) {
        try {
            return clean(new String(Files.readAllBytes(file(c).toPath()), StandardCharsets.US_ASCII));
        } catch (IOException e) {
            return null;
        }
    }

    /** Có bật, có mã khóa và có mạng thì mới đáng hỏi. */
    static boolean ready(Context c) {
        if (!Config.geminiOn(c) || key(c) == null) return false;
        NetworkInfo net = c.getSystemService(ConnectivityManager.class).getActiveNetworkInfo();
        return net != null && net.isConnected();
    }

    // ---------------- hỏi ----------------

    /** @return tên các lệnh, rỗng nếu câu này không phải ra lệnh */
    static List<String> ask(Context c, String heard) throws Refused, IOException, JSONException {
        if (System.currentTimeMillis() < restUntil) throw new Refused("Gemini đang hết lượt, chờ chút", false);
        String key = key(c);
        if (key == null) throw new Refused("Chưa có mã khóa Gemini", true);
        byte[] body = question(heard).getBytes(StandardCharsets.UTF_8);
        String fake = fake(heard);
        if (fake != null) return answer(fake);
        HttpURLConnection http = (HttpURLConnection) new URL(WHERE).openConnection();
        calling = http;
        try {
            http.setConnectTimeout(CONNECT_MS);
            http.setReadTimeout(READ_MS);
            http.setUseCaches(false);
            http.setInstanceFollowRedirects(false); // kẻo mã khóa đi lạc sang chỗ khác
            http.setRequestMethod("POST");
            http.setDoOutput(true);
            http.setFixedLengthStreamingMode(body.length);
            http.setRequestProperty("User-Agent", "AutoKey");
            http.setRequestProperty("Content-Type", "application/json");
            http.setRequestProperty("Api-Revision", "2026-05-20"); // ghim cách trả lời, Google đổi thì không vỡ
            http.setRequestProperty("x-goog-api-key", key);
            try (OutputStream out = http.getOutputStream()) {
                out.write(body);
            }
            int code = http.getResponseCode();
            if (code == 200) return answer(read(http.getInputStream()));
            String why = read(http.getErrorStream());
            Log.w(TAG, "Gemini trả lời " + code + ": " + why.substring(0, Math.min(300, why.length())).replaceAll("\\s+", " "));
            if (code == 429) restUntil = System.currentTimeMillis() + REST_MS;
            throw refusal(code, why);
        } finally {
            calling = null;
            http.disconnect();
        }
    }

    /** Bản giả lập có lớp trả lời giả để thử, bản cho xe không có lớp này. */
    private static String fake(String heard) throws Refused {
        try {
            return (String) Class.forName("vn.cockpit.keyhook.GeminiGia").getDeclaredMethod("answer", String.class).invoke(null, heard);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw refusal(Integer.parseInt(e.getCause().getMessage()), "");
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** Người lái bấm thôi: cắt ngang, khỏi chờ hết giờ. Không gọi ở luồng chính. */
    static void cancel() {
        HttpURLConnection now = calling;
        if (now != null) now.disconnect();
    }

    static Refused refusal(int code, String body) {
        if (code == 401 || code == 403 || code == 400 && body.toLowerCase().contains("api key")) return new Refused("Mã khóa Gemini không dùng được", true);
        if (code == 429) return new Refused("Gemini hết lượt miễn phí, chờ chút", false);
        if (code == 400 && body.toLowerCase().contains("location")) return new Refused("Gemini chưa dùng được ở vùng này", false);
        if (code == 404) return new Refused("Gemini đã đổi, cần cập nhật AutoKey", false);
        return new Refused(code >= 500 ? "Gemini đang quá tải" : "Gemini trả lời lỗi " + code, false);
    }

    static String question(String heard) throws JSONException {
        String[] words = heard.trim().split("\\s+");
        String said = String.join(" ", java.util.Arrays.copyOf(words, Math.min(MOST_WORDS, words.length)));
        JSONObject schema = new JSONObject().put("type", "object").put("additionalProperties", false)
                .put("properties", new JSONObject().put("lenh", new JSONObject().put("type", "array").put("items", new JSONObject().put("type", "string"))))
                .put("required", new JSONArray().put("lenh"));
        return new JSONObject().put("model", MODEL)
                .put("system_instruction", RULES + Phrases.titles())
                .put("input", said)
                .put("response_format", new JSONObject().put("type", "text").put("mime_type", "application/json").put("schema", schema))
                .put("generation_config", new JSONObject().put("thinking_level", "minimal").put("max_output_tokens", 400))
                .put("store", false).toString();
    }

    private static final String RULES = "Bạn là phần hiểu lệnh của một chiếc xe. Người dùng đưa một câu tiếng Việt người trong xe vừa nói, "
            + "do máy nghe giọng ghi lại nên có thể sai chữ hay sai dấu: hãy đoán theo âm gần giống. "
            + "Đổi câu đó thành tên lệnh trong danh sách dưới đây, chép đúng nguyên văn, tối đa 3 lệnh, theo thứ tự cần làm.\n"
            + "Người nói thường nói cảm giác chứ không nói lệnh: nóng, ngộp thì làm mát; rét, run thì làm ấm; chói nắng thì đóng rèm; ồn vì nhạc thì giảm âm lượng.\n"
            + "Trả về danh sách rỗng khi: câu chuyện phiếm, câu hỏi, câu kể chuyện đã qua; câu cấm hay câu phủ định (đừng, khoan, không cần); "
            + "đòi thứ không có trong danh sách (đèn, cốp, cửa xe, phanh, ga, tốc độ, gạt nước, chỉ đường tới nơi nào đó); hoặc không chắc người nói muốn gì. "
            + "Làm sai trên xe đang chạy thì nguy hiểm, thà để rỗng.\n"
            + "Chỉ động tới kính, cửa sổ trời khi câu nói rõ là muốn mở, đóng, hay muốn thoáng gió trời.\n"
            + "Danh sách lệnh:\n";

    static List<String> answer(String body) throws JSONException {
        JSONArray steps = new JSONObject(body).getJSONArray("steps");
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < steps.length(); i++) {
            JSONObject step = steps.getJSONObject(i);
            if (!"model_output".equals(step.optString("type"))) continue; // còn lại là phần nó nghĩ
            JSONArray parts = step.getJSONArray("content");
            for (int k = 0; k < parts.length(); k++) if ("text".equals(parts.getJSONObject(k).optString("type"))) all.append(parts.getJSONObject(k).getString("text"));
        }
        String text = all.toString().trim();
        if (text.startsWith("```")) text = text.replaceAll("^```\\w*|```$", "").trim();
        JSONArray orders = new JSONObject(text).getJSONArray("lenh");
        List<String> titles = new ArrayList<>();
        for (int i = 0; i < orders.length(); i++) titles.add(orders.getString(i).trim());
        return titles;
    }

    private static String read(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        byte[] part = new byte[4096];
        int n;
        while ((n = in.read(part)) > 0) {
            all.write(part, 0, n);
            if (all.size() > MOST_BYTES) throw new IOException("trả lời dài quá");
        }
        return new String(all.toByteArray(), StandardCharsets.UTF_8);
    }
}
