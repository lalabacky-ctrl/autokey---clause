package vn.cockpit.keyhook;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.SystemClock;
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
import java.text.Normalizer;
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
    private static final String WHERE = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions";
    private static final String MODEL = "gemini-3.5-flash-lite";
    private static final int CONNECT_MS = 3_000, READ_MS = 6_000, MOST_BYTES = 64 * 1024, MOST_WORDS = 40;
    /** Hết lượt thì nghỉ chừng này, kẻo câu nào cũng phải chờ để rồi bị từ chối. */
    private static final long REST_MS = 60_000, AGAIN_MS = 700;

    /** Không dùng được, lời để hiện cho người lái. */
    static final class Refused extends Exception {
        /** Mã khóa sai: hỏi nữa cũng vậy. */
        final boolean badKey;
        /** Máy chủ đang bận: hỏi lại liền có khi được. */
        final boolean busy;

        Refused(String message, boolean badKey) {
            this(message, badKey, false);
        }

        Refused(String message, boolean badKey, boolean busy) {
            super(message);
            this.badKey = badKey;
            this.busy = busy;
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
        try {
            return askOnce(c, heard);
        } catch (Refused e) {
            if (!e.busy) throw e;
            SystemClock.sleep(AGAIN_MS); // gói miễn phí hay bị quá tải chốc lát
            return askOnce(c, heard);
        }
    }

    private static List<String> askOnce(Context c, String heard) throws Refused, IOException, JSONException {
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
            http.setRequestProperty("Authorization", "Bearer " + key);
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
        return new Refused(code >= 500 ? "Gemini đang quá tải" : "Gemini trả lời lỗi " + code, false, code >= 500);
    }

    static String question(String heard) throws JSONException {
        String[] words = heard.trim().split("\\s+");
        String said = String.join(" ", java.util.Arrays.copyOf(words, Math.min(MOST_WORDS, words.length)));
        JSONObject schema = new JSONObject().put("type", "object").put("additionalProperties", false)
                .put("properties", new JSONObject().put("lenh", new JSONObject().put("type", "array").put("items", new JSONObject().put("type", "string"))))
                .put("required", new JSONArray().put("lenh"));
        return new JSONObject().put("model", MODEL)
                .put("messages", new JSONArray()
                        .put(new JSONObject().put("role", "system").put("content", RULES + Phrases.titles()))
                        .put(new JSONObject().put("role", "user").put("content", said)))
                .put("response_format", new JSONObject().put("type", "json_schema")
                        .put("json_schema", new JSONObject().put("name", "lenh").put("strict", true).put("schema", schema)))
                .put("max_tokens", 400).toString();
    }

    private static final String RULES = "Bạn là phần hiểu lệnh của một chiếc xe. Người dùng đưa một câu tiếng Việt người trong xe vừa nói, "
            + "do máy nghe giọng ghi lại nên có thể sai chữ hay sai dấu: hãy đoán theo âm gần giống. "
            + "Đổi câu đó thành tên lệnh trong danh sách dưới đây, chép đúng nguyên văn, tối đa 3 lệnh, theo thứ tự cần làm.\n"
            + "Người nói thường nói cảm giác chứ không nói lệnh: nóng, ngộp thì làm mát; rét, run thì làm ấm (người khác trong xe nóng hay lạnh cũng vậy); chói nắng thì đóng rèm; ồn thì giảm âm lượng; mưa thì đóng hết kính và đóng cửa sổ trời, để yên rèm.\n"
            + "Trả về danh sách rỗng khi: câu chuyện phiếm, câu hỏi, câu kể chuyện đã qua; câu cấm hay câu phủ định (đừng, khoan, không cần); "
            + "đòi thứ không có trong danh sách (đèn, cốp, cửa xe, phanh, ga, tốc độ, gạt nước, chỉ đường tới nơi nào đó); hoặc không chắc người nói muốn gì. "
            + "Làm sai trên xe đang chạy thì nguy hiểm, thà để rỗng.\n"
            + "Chỉ động tới kính, cửa sổ trời khi câu nói rõ là muốn mở, đóng, hay muốn thoáng gió trời.\n"
            + "Danh sách lệnh:\n";

    static List<String> answer(String body) throws JSONException {
        String text = new JSONObject(body).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim();
        if (text.startsWith("```")) text = text.replaceAll("^```\\w*|```$", "").trim();
        JSONArray orders = new JSONObject(text).getJSONArray("lenh");
        List<String> titles = new ArrayList<>();
        for (int i = 0; i < orders.length(); i++) titles.add(tidy(orders.getString(i)));
        return titles;
    }

    /** Có khi nó viết "độ" bằng chữ Hán, hay thêm dấu chấm ở cuối. */
    private static String tidy(String title) {
        return Normalizer.normalize(title, Normalizer.Form.NFC).replaceAll("\\s*度", " độ").replaceAll("[\\s.]+$", "").replaceAll("\\s+", " ").trim();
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
