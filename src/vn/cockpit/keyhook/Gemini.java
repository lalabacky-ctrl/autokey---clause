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
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Nhờ Gemini hiểu giùm câu mà máy không hiểu, và trò chuyện nếu câu đó không phải là lệnh. Tùy chọn, mặc định tắt: ai muốn
 * thì tự lấy mã khóa của mình rồi dán vào.
 *
 * Chỉ gửi chữ của câu đó, giờ hiện tại và mấy câu vừa nói trước đó, không gửi tiếng nói, không gửi gì về xe hay người dùng.
 * Muốn làm gì thì Gemini chỉ được chọn trong danh sách tên lệnh có sẵn, rồi Phrases.chosen soát lại: nó trả về gì lạ thì bỏ. Kính và cửa sổ trời vẫn phải bấm nút đồng ý.
 */
final class Gemini {
    private static final String TAG = "AutoKey";
    private static final String WHERE = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions";
    private static final String MODEL = "gemini-3.5-flash-lite";
    private static final int CONNECT_MS = 3_000, READ_MS = 6_000, CHAT_READ_MS = 12_000, MOST_BYTES = 64 * 1024, MOST_WORDS = 40, CHAT_WORDS = 120;
    /** Nhớ chừng này lượt gần nhất. */
    static final int MOST_TURNS = 10;
    /** Hết lượt thì nghỉ chừng này, kẻo câu nào cũng phải chờ để rồi bị từ chối. */
    private static final long REST_MS = 60_000, AGAIN_MS = 700;

    /** Gemini trả lời: hoặc là các lệnh, hoặc là lời để đọc lên. */
    static final class Answer {
        /** Nó hiểu người nói muốn gì. Bắt nó viết ra trước thì chọn lệnh đúng hơn hẳn, khỏi lộn nóng với lạnh. */
        final String wish;
        final List<String> titles;
        final String words;

        Answer(String wish, List<String> titles, String words) {
            this.wish = wish;
            this.titles = titles;
            this.words = words;
        }
    }

    /** Một lượt nói qua nói lại. */
    static final class Turn {
        final String heard;
        final Answer answer;

        Turn(String heard, Answer answer) {
            this.heard = heard;
            this.answer = answer;
        }
    }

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
    /** Người lái đã bấm thôi: đừng hỏi lại nữa. */
    private static volatile boolean dropped;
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

    /** @param before các lượt trò chuyện trước đó, null là chỉ hiểu lệnh, không trò chuyện */
    static Answer ask(Context c, String heard, List<Turn> before) throws Refused, IOException, JSONException {
        dropped = false;
        for (int left = before == null ? 1 : 2; ; left--) {
            try {
                Answer answer = askOnce(c, heard, before);
                if (left == 0 || dropped || !unmarked(answer.words)) return answer;
                Log.w(TAG, "Gemini viết không dấu, hỏi lại");
            } catch (Refused e) {
                if (e.busy && left > 0) SystemClock.sleep(AGAIN_MS); // gói miễn phí hay bị quá tải chốc lát
                if (!e.busy || left == 0 || dropped) throw e;
            }
        }
    }

    /** Lâu lâu nó viết tiếng Việt không dấu, đọc lên không ai hiểu. */
    static boolean unmarked(String words) {
        return words.split(" ").length > 2 && StandardCharsets.US_ASCII.newEncoder().canEncode(words);
    }

    private static Answer askOnce(Context c, String heard, List<Turn> before) throws Refused, IOException, JSONException {
        if (System.currentTimeMillis() < restUntil) throw new Refused("Gemini đang hết lượt, chờ chút", false);
        String key = key(c);
        if (key == null) throw new Refused("Chưa có mã khóa Gemini", true);
        byte[] body = question(heard, before, new Date()).getBytes(StandardCharsets.UTF_8);
        String fake = fake(heard);
        if (fake != null) return answer(fake);
        HttpURLConnection http = (HttpURLConnection) new URL(WHERE).openConnection();
        calling = http;
        try {
            http.setConnectTimeout(CONNECT_MS);
            http.setReadTimeout(before == null ? READ_MS : CHAT_READ_MS);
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
        dropped = true;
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

    static String question(String heard, List<Turn> before, Date now) throws JSONException {
        boolean chat = before != null;
        String[] words = heard.trim().split("\\s+");
        String said = String.join(" ", java.util.Arrays.copyOf(words, Math.min(chat ? CHAT_WORDS : MOST_WORDS, words.length)));
        JSONObject fields = new JSONObject().put("y", new JSONObject().put("type", "string")).put("lenh", new JSONObject().put("type", "array").put("items", new JSONObject().put("type", "string")));
        JSONArray required = new JSONArray().put("y").put("lenh");
        if (chat) {
            fields.put("noi", new JSONObject().put("type", "string"));
            required.put("noi");
        }
        JSONObject schema = new JSONObject().put("type", "object").put("additionalProperties", false).put("properties", fields).put("required", required);
        JSONArray messages = new JSONArray().put(message("system", RULES + Phrases.titles()
                + (chat ? CHAT + new SimpleDateFormat("HH:mm, 'ngày' d/M/yyyy", Locale.ROOT).format(now) + "." : "")));
        if (chat) for (Turn t : before) {
            messages.put(message("user", t.heard));
            messages.put(message("assistant", new JSONObject().put("y", t.answer.wish).put("lenh", new JSONArray(t.answer.titles)).put("noi", t.answer.words).toString()));
        }
        return new JSONObject().put("model", MODEL).put("messages", messages.put(message("user", said)))
                .put("response_format", new JSONObject().put("type", "json_schema")
                        .put("json_schema", new JSONObject().put("name", "lenh").put("strict", true).put("schema", schema)))
                .put("temperature", 0.3) // để mặc định thì lâu lâu nó chọn bừa
                .put("max_tokens", chat ? 900 : 400).toString();
    }

    private static JSONObject message(String role, String content) throws JSONException {
        return new JSONObject().put("role", role).put("content", content);
    }

    private static final String CHAT = "\nKhi \"lenh\" rỗng thì viết câu trả lời vào \"noi\", máy sẽ đọc nó lên cho người lái nghe. Có lệnh thì để \"noi\" rỗng.\n"
            + "Xe chỉ làm những gì nằm trong \"lenh\". \"noi\" chỉ là lời nói, không làm được gì: trong \"noi\" đừng bao giờ nói mình đã, đang hay sẽ chỉnh gì trong xe, mở nhạc, mở app. Muốn rủ người ta mở nhạc hay chỉnh gì thì hỏi, họ chịu rồi lượt sau mới chọn lệnh. Bạn không hát được: nhờ hát thì đùa một câu rồi hỏi có muốn mở nhạc không. Người ta than nóng, lạnh, ngộp, chói thì chọn lệnh, đừng chỉ nói suông.\n"
            + "Bạn là bạn đồng hành trên xe: thân thiện, tự nhiên, vui vẻ, nói tiếng Việt như người ta nói chuyện hằng ngày. Người nói xưng hô sao thì xưng hô theo đúng vậy: người ta gọi \"mày\" xưng \"tao\" thì bạn cũng xưng \"tao\" gọi \"mày\"; "
            + "gọi \"em\" thì xưng \"em\" gọi \"anh\" hoặc \"chị\"; không rõ thì xưng \"mình\" gọi \"bạn\".\n"
            + "Trả lời ngắn, một tới ba câu. Nhờ kể chuyện, giải thích thì được dài hơn, nhưng không quá tám câu. Người ta đang lái xe, chỉ nghe chứ không nhìn: "
            + "không gạch đầu dòng, không biểu tượng, không đường dẫn, chữ viết tắt thì viết đủ ra.\n"
            + "Bạn không lên mạng được, không biết xe đang ở đâu, trong xe ra sao: hỏi thời tiết, giá cả, tin tức, kẹt xe lúc này thì nói thật là không biết, đừng bịa. Kiến thức chung thì cứ trả lời, ước chừng cũng được, như đi Đà Lạt mất mấy tiếng. "
            + "Đòi thứ của xe mà không có trong danh sách lệnh thì nói là không làm được.\n"
            + "Người lái than buồn ngủ, mệt, chóng mặt thì khuyên ghé chỗ an toàn nghỉ.\nBây giờ là ";

    private static final String RULES = "Bạn là phần hiểu lệnh của một chiếc xe. Người dùng đưa một câu tiếng Việt người trong xe vừa nói, "
            + "do máy nghe giọng ghi lại nên có thể sai chữ hay sai dấu: hãy đoán theo âm gần giống. "
            + "Trước hết ghi vào \"y\" người nói đang muốn gì, tối đa 8 chữ, ví dụ: đang nóng, muốn mát hơn. "
            + "Rồi theo ý đó ghi vào \"lenh\" các tên lệnh trong danh sách dưới đây, chép đúng nguyên văn, tối đa 3 lệnh, theo thứ tự cần làm. Viết gì cũng phải là tiếng Việt có dấu đầy đủ.\n"
            + "Độ là nhiệt độ trong xe: muốn mát hơn thì Giảm 1 độ, muốn ấm hơn thì Tăng 1 độ, có nói mấy độ thì theo số đó.\n"
            + "Người nói thường nói cảm giác chứ không nói lệnh: nóng thì làm mát; ngộp thở thì Lấy gió ngoài; rét, run thì làm ấm (bà, con nít, người ngồi sau nóng hay lạnh cũng vậy); than ghế lạnh thì Bật sưởi ghế, than ghế nóng thì Bật ghế mát; chói nắng thì đóng rèm; ồn thì giảm âm lượng; mưa thì đóng hết kính và đóng cửa sổ trời, để yên rèm.\n"
            + "Để \"lenh\" rỗng khi: câu chuyện phiếm, câu hỏi, câu kể chuyện đã qua; câu cấm hay câu phủ định (đừng, khoan, không cần); "
            + "đòi thứ không có trong danh sách (đèn, cốp, cửa xe, phanh, ga, tốc độ, gạt nước, chỉ đường tới nơi nào đó); hoặc không chắc người nói muốn gì. "
            + "Làm sai trên xe đang chạy thì nguy hiểm, thà để rỗng.\n"
            + "Chỉ động tới kính, cửa sổ trời khi câu nói rõ là muốn mở, đóng, hay muốn thoáng gió trời.\n"
            + "Danh sách lệnh:\n";

    static Answer answer(String body) throws JSONException {
        String text = new JSONObject(body).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim();
        if (text.startsWith("```")) text = text.replaceAll("^```\\w*|```$", "").trim();
        JSONObject all = new JSONObject(text);
        JSONArray orders = all.getJSONArray("lenh");
        List<String> titles = new ArrayList<>();
        for (int i = 0; i < orders.length(); i++) titles.add(tidy(orders.getString(i)));
        return new Answer(all.optString("y", "").trim(), titles, all.optString("noi", "").trim());
    }

    /** Có khi nó thêm dấu chấm ở cuối. Viết không dấu, viết "độ" bằng tiếng khác thì Phrases.chosen lo. */
    private static String tidy(String title) {
        return title.replaceAll("[\\s.]+$", "").replaceAll("\\s+", " ").trim();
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
