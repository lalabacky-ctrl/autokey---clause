package vn.cockpit.keyhook;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Collections;
import java.io.InputStreamReader;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Nhờ Gemini hiểu giùm câu mà máy không hiểu, và trò chuyện nếu câu đó không phải là lệnh. Tùy chọn, mặc định tắt: ai muốn
 * thì tự lấy mã khóa của mình rồi dán vào.
 *
 * Chỉ gửi chữ của câu đó, giờ hiện tại, mấy câu vừa nói trước đó, tên, vai và văn phong chủ xe đặt cho nó. Không gửi tiếng nói, không gửi gì về xe.
 * Muốn làm gì thì Gemini chỉ được chọn trong danh sách tên lệnh có sẵn, rồi Phrases.chosen soát lại: nó trả về gì lạ thì bỏ. Kính và cửa sổ trời vẫn phải hỏi lại người lái.
 */
final class Gemini {
    private static final String TAG = "AutoKey";
    private static final String HOST = "https://generativelanguage.googleapis.com/", WHERE = HOST + "v1beta/openai/chat/completions";
    /** Mẫu chính và mẫu dự phòng, đều miễn phí, mỗi mẫu có lượt riêng: mẫu chính hết lượt hay quá tải thì hỏi mẫu kia. */
    static final String[] MODELS = {"gemini-3.5-flash-lite", "gemini-3.1-flash-lite"};
    private static final int CONNECT_MS = 3_000, READ_MS = 6_000, CHAT_READ_MS = 8_000, MOST_BYTES = 64 * 1024, MOST_WORDS = 40, CHAT_WORDS = 120;
    /** Nhớ chừng này lượt gần nhất. */
    static final int MOST_TURNS = 10;
    /** Mẫu nào hết lượt của phút, hết lượt của ngày hay không còn nữa thì cho nghỉ chừng này, kẻo câu nào cũng phải chờ nó từ chối rồi mới hỏi mẫu kia. */
    private static final long REST_MS = 60_000, LONG_REST_MS = 3_600_000, AGAIN_MS = 700;

    /** Gemini trả lời: hoặc là các lệnh, hoặc là lời để đọc lên. */
    static final class Answer {
        /** Nó hiểu người nói muốn gì. Bắt nó viết ra trước thì chọn lệnh đúng hơn hẳn, khỏi lộn nóng với lạnh. */
        final String wish;
        final List<String> titles;
        final String words;
        /** Tên, vai, văn phong mới, khi chủ xe vừa dặn bằng lời. Rỗng là không dặn gì, "bỏ" là thôi. */
        final String name, role, style;

        Answer(String wish, List<String> titles, String words) {
            this(wish, titles, words, "", "", "");
        }

        Answer(String wish, List<String> titles, String words, String name, String role, String style) {
            this.wish = wish;
            this.titles = titles;
            this.words = words;
            this.name = name;
            this.role = role;
            this.style = style;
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
        /** Mã khóa vừa tạo thì Google cần tới một phút mới nhận, trong lúc đó trả lời y như mã sai. */
        final boolean maybeNew;
        /** Máy chủ đang bận: hỏi lại liền có khi được. */
        final boolean busy;
        /** Đừng hỏi mẫu này nữa cho tới lúc đó, 0 là hỏi lúc nào cũng được. */
        final long until;

        Refused(String message, boolean badKey) {
            this(message, badKey, false, false, 0);
        }

        Refused(String message, boolean badKey, boolean maybeNew, boolean busy, long restMs) {
            super(message);
            this.badKey = badKey;
            this.maybeNew = maybeNew;
            this.busy = busy;
            until = restMs == 0 ? 0 : System.currentTimeMillis() + restMs;
        }
    }

    /** Các câu đang hỏi dở. */
    private static final Set<HttpURLConnection> calling = ConcurrentHashMap.newKeySet();
    /** Người lái đã bấm thôi: đừng hỏi lại nữa. */
    private static volatile boolean dropped;
    /** Lần từ chối gần nhất của từng mẫu. */
    private static final Refused[] refused = new Refused[MODELS.length];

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
        Arrays.fill(refused, null);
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
        return ask(c, heard, before, null);
    }

    /** Nhận từng câu trả lời vừa trọn. */
    interface Hearer {
        void said(String sentence);
    }

    /** @param hearer nghe từng câu trong lúc Gemini còn đang trả lời, null là chờ trọn rồi lấy một lần */
    static Answer ask(Context c, String heard, List<Turn> before, Hearer hearer) throws Refused, IOException, JSONException {
        dropped = false;
        return inTurn(c, heard, before, hearer);
    }

    /**
     * Như ask mà hỏi cả hai mẫu cùng lúc, mẫu nào trả lời trước thì lấy. Đo 40 câu: hỏi một mẫu thì hơn một phần ba số câu phải chờ quá 1,5 giây,
     * lâu nhất 4,5 giây, hỏi cả hai thì lâu nhất 1,4 giây. Tốn lượt của cả hai mẫu, nên chỉ dùng khi có người đang chờ nghe.
     */
    static Answer askFast(final Context c, final String heard, final List<Turn> before, Hearer hearer) throws Refused, IOException, JSONException {
        dropped = false;
        if (resting(0) || resting(1) || faked()) return inTurn(c, heard, before, hearer);
        try {
            Answer first = Race.run(MODELS.length, hearer, new Race.Lane() {
                @Override public Answer ask(int model, Hearer mine) throws Exception {
                    try {
                        return askOnce(c, model, heard, before, mine);
                    } catch (Refused e) {
                        refused[model] = e;
                        throw e;
                    }
                }
            });
            if (first != null) return first;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        } catch (Race.Lost e) { // cả hai cùng hỏng: cái nào hỏi lại cũng vậy thì báo luôn
            for (Exception why : e.why) {
                if (dropped && why instanceof IOException) throw (IOException) why;
                if (why instanceof Refused && ((Refused) why).badKey) throw (Refused) why;
                if (why instanceof Plain.Told || why instanceof IOException && Plain.NO_NET.equals(Plain.why(why))) throw (IOException) why;
            }
            if (dropped) throw new IOException("đã thôi");
            Log.w(TAG, "cả hai mẫu Gemini cùng hỏng, hỏi lại: " + e.why);
        }
        return inTurn(c, heard, before, hearer);
    }

    /** Hỏi một mẫu, không được thì hỏi mẫu kia. */
    private static Answer inTurn(Context c, String heard, List<Turn> before, Hearer hearer) throws Refused, IOException, JSONException {
        int model = resting(0) ? 1 : 0;
        if (resting(model)) throw sooner();
        for (int left = before == null ? 1 : 2; ; left--) {
            try {
                Answer answer = askOnce(c, model, heard, before, hearer);
                if (left == 0 || dropped || !unmarked(answer.words)) return answer;
                Log.w(TAG, "Gemini viết không dấu, hỏi lại");
            } catch (Refused e) {
                refused[model] = e;
                boolean other = !resting(1 - model);
                if (left == 0 || dropped || !e.busy && (e.until == 0 || !other)) throw other || !resting(model) ? e : sooner();
                if (other) model = 1 - model;
                else SystemClock.sleep(AGAIN_MS); // gói miễn phí hay bị quá tải chốc lát
                Log.w(TAG, "Gemini từ chối, hỏi lại " + MODELS[model]);
            } catch (Slow e) {
                if (left == 0 || dropped) throw e;
                if (!resting(1 - model)) model = 1 - model;
                left = 1; // chờ hai lần là đủ lâu rồi
                Log.w(TAG, "Gemini im quá lâu, hỏi lại " + MODELS[model]);
            } catch (Plain.Told e) {
                throw e;
            } catch (IOException e) { // đường dây để dành có khi đã đứt lúc xe đổi mạng
                if (left == 0 || dropped || Plain.NO_NET.equals(Plain.why(e))) throw e;
                left = 1;
                Log.w(TAG, "đứt giữa chừng, hỏi lại", e);
            }
        }
    }

    /** Gửi được rồi mà nó im. Đo 326 câu: 99 câu trong 100 trả lời trong 8 giây, câu nào quá chừng đó thì gần như im luôn, mà hỏi lại thì được liền. */
    private static final class Slow extends Plain.Told {
        Slow(Throwable why) { super("Google đang chậm, hoặc mạng yếu", why); }
    }

    /** Cả hai mẫu cùng nghỉ thì báo cái nào có lại trước. */
    private static Refused sooner() {
        return refused[refused[0].until < refused[1].until ? 0 : 1];
    }

    private static boolean resting(int model) {
        return refused[model] != null && System.currentTimeMillis() < refused[model].until;
    }

    /** Lâu lâu nó viết tiếng Việt không dấu, đọc lên không ai hiểu. */
    static boolean unmarked(String words) {
        return words.split(" ").length > 2 && StandardCharsets.US_ASCII.newEncoder().canEncode(words);
    }

    private static Answer askOnce(Context c, int model, String heard, List<Turn> before, Hearer hearer) throws Refused, IOException, JSONException {
        String key = key(c);
        if (key == null) throw new Refused("Chưa có mã khóa Gemini", true);
        byte[] body = question(MODELS[model], heard, before, new Date(), Config.geminiName(c), Config.geminiRole(c), Config.geminiStyle(c), hearer != null).getBytes(StandardCharsets.UTF_8);
        String fake = fake(heard);
        if (fake != null) return hearer == null ? answer(fake) : stream(new ByteArrayInputStream(("data: " + fake.replace("\"message\":", "\"delta\":")).getBytes(StandardCharsets.UTF_8)), hearer);
        HttpURLConnection http = (HttpURLConnection) new URL(WHERE).openConnection();
        calling.add(http);
        boolean keep = false;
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
            int code;
            try {
                code = http.getResponseCode();
            } catch (SocketTimeoutException e) {
                throw new Slow(e);
            }
            if (code == 200) {
                Answer answer = hearer == null ? answer(read(http.getInputStream())) : stream(http.getInputStream(), hearer);
                keep = true;
                return answer;
            }
            String why = read(http.getErrorStream()).replace(key, "…"); // có lỗi Google chép cả mã khóa vào lời báo, đừng để nó vào nhật ký
            Log.w(TAG, "Gemini trả lời " + code + ": " + why.substring(0, Math.min(300, why.length())).replaceAll("\\s+", " "));
            throw refusal(code, why);
        } finally {
            calling.remove(http);
            if (!keep) http.disconnect(); // còn tốt thì để dành đường dây cho câu sau, khỏi nối lại
        }
    }

    /** Mỗi dòng "data:" mang thêm một khúc. Đang đọc dở mà đứt thì coi như nói tới đó. */
    static Answer stream(InputStream in, Hearer hearer) throws IOException, JSONException {
        StringBuilder all = new StringBuilder();
        Words words = new Words();
        List<String> said = new ArrayList<>();
        try {
            BufferedReader lines = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line; (line = lines.readLine()) != null; ) { // đọc tới hết thì đường dây mới dùng lại được
                if (!line.startsWith("data: {")) continue;
                JSONArray choices = new JSONObject(line.substring(6)).optJSONArray("choices");
                JSONObject delta = choices == null || choices.length() == 0 ? null : choices.getJSONObject(0).optJSONObject("delta");
                if (delta == null || delta.isNull("content")) continue;
                all.append(delta.getString("content"));
                if (all.length() > MOST_BYTES) throw new IOException("trả lời dài quá");
                for (String one : words.more(all.toString())) {
                    said.add(one);
                    hearer.said(one);
                }
            }
            Answer answer = read(all.toString());
            for (String one : words.rest(Words.said(all.toString()))) hearer.said(one);
            return answer;
        } catch (SocketTimeoutException e) {
            if (!words.begun()) throw new Slow(e);
        } catch (IOException | JSONException e) {
            if (!words.begun()) throw e;
        }
        Log.w(TAG, "Gemini đứt giữa chừng, đọc tới đâu hay tới đó");
        return new Answer("", Collections.<String>emptyList(), String.join(" ", said));
    }

    /** Nối sẵn tới Google trong lúc người ta còn đang nói, mỗi mẫu một đường. Không gửi mã khóa, không tốn lượt. Gọi ở luồng phụ. */
    static void warm(Context c) {
        if (!ready(c) || resting(0) && resting(1)) return;
        if (!resting(0) && !resting(1)) new Thread("noi-gemini") {
            @Override public void run() { connect(); }
        }.start();
        connect();
    }

    private static void connect() {
        try {
            HttpURLConnection http = (HttpURLConnection) new URL(HOST).openConnection();
            http.setConnectTimeout(CONNECT_MS);
            http.setReadTimeout(CONNECT_MS);
            http.setInstanceFollowRedirects(false);
            http.setRequestProperty("User-Agent", "AutoKey");
            read(http.getResponseCode() < 400 ? http.getInputStream() : http.getErrorStream()); // đọc hết thì đường dây mới dùng lại được
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "chưa nối sẵn được tới Gemini: " + e);
        }
    }

    /** Bản giả lập có lớp trả lời giả để thử, bản cho xe không có lớp này. Câu giả viết cho từng lần hỏi nên phải hỏi lần lượt. */
    private static boolean faked() {
        try {
            return (Boolean) Class.forName("vn.cockpit.keyhook.GeminiGia").getDeclaredMethod("on").invoke(null);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    private static String fake(String heard) throws Refused, Slow {
        try {
            return (String) Class.forName("vn.cockpit.keyhook.GeminiGia").getDeclaredMethod("answer", String.class).invoke(null, heard);
        } catch (java.lang.reflect.InvocationTargetException e) {
            if (e.getCause() instanceof SocketTimeoutException) throw new Slow(e.getCause());
            String error = e.getCause().getMessage();
            throw refusal(Integer.parseInt(error.substring(0, 3)), error.substring(3));
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** Người lái bấm thôi: cắt ngang, khỏi chờ hết giờ. Không gọi ở luồng chính. */
    static void cancel() {
        dropped = true;
        for (HttpURLConnection one : calling) one.disconnect();
    }

    static Refused refusal(int code, String body) {
        if (code == 401 || code == 403) return new Refused("Mã khóa Gemini không dùng được", true, true, false, 0);
        if (code == 400 && body.toLowerCase().contains("api key")) return new Refused("Mã khóa Gemini không dùng được", true);
        // Gói miễn phí có hạn mỗi phút và hạn mỗi ngày. Hạn ngày tính lại lúc nửa đêm ở California, là 14 hay 15 giờ Việt Nam tùy mùa.
        if (code == 429 && body.contains("PerDay")) return new Refused("Gemini hết lượt miễn phí hôm nay, chừng 3 giờ chiều có lại", false, false, false, LONG_REST_MS);
        if (code == 429) return new Refused("Gemini hết lượt miễn phí, chờ chút", false, false, false, REST_MS);
        if (code == 400 && body.toLowerCase().contains("location")) return new Refused("Gemini chưa dùng được ở vùng này", false);
        if (code == 404) return new Refused("Gemini đã đổi, cần cập nhật AutoKey", false, false, false, LONG_REST_MS);
        return new Refused(code >= 500 ? "Gemini đang quá tải" : "Gemini trả lời lỗi " + code, false, false, code >= 500, 0);
    }

    /**
     * @param model hỏi mẫu nào trong MODELS
     * @param name  tên chủ xe đặt cho nó, rỗng là chưa đặt
     * @param role  vai chủ xe giao, rỗng là chưa giao
     * @param style tên văn phong trong STYLES, rỗng là chưa chọn
     */
    static String question(String model, String heard, List<Turn> before, Date now, String name, String role, String style) throws JSONException {
        return question(model, heard, before, now, name, role, style, false);
    }

    private static String question(String model, String heard, List<Turn> before, Date now, String name, String role, String style, boolean stream) throws JSONException {
        boolean chat = before != null;
        String[] words = heard.trim().split("\\s+");
        String said = String.join(" ", Arrays.copyOf(words, Math.min(chat ? CHAT_WORDS : MOST_WORDS, words.length)));
        JSONObject fields = new JSONObject().put("y", new JSONObject().put("type", "string")).put("lenh", new JSONObject().put("type", "array").put("items", new JSONObject().put("type", "string")));
        JSONArray required = new JSONArray().put("y").put("lenh");
        if (chat) for (String field : new String[]{"ten", "vai", "giong", "noi"}) {
            fields.put(field, new JSONObject().put("type", "string"));
            required.put(field);
        }
        JSONObject schema = new JSONObject().put("type", "object").put("additionalProperties", false).put("properties", fields).put("required", required);
        JSONArray messages = new JSONArray().put(message("system", RULES + Phrases.titles()
                + (chat ? CHAT + who(name, role, style) + "Bây giờ là " + new SimpleDateFormat("HH:mm, 'ngày' d/M/yyyy", Locale.ROOT).format(now) + "." : "")));
        if (chat) for (Turn t : before) {
            messages.put(message("user", t.heard));
            messages.put(message("assistant", new JSONObject().put("y", t.answer.wish).put("lenh", new JSONArray(t.answer.titles))
                    .put("ten", t.answer.name).put("vai", t.answer.role).put("giong", t.answer.style).put("noi", t.answer.words).toString()));
        }
        return new JSONObject().put("model", model).put("stream", stream).put("messages", messages.put(message("user", said)))
                .put("response_format", new JSONObject().put("type", "json_schema")
                        .put("json_schema", new JSONObject().put("name", "lenh").put("strict", true).put("schema", schema)))
                .put("temperature", 0.3) // để mặc định thì lâu lâu nó chọn bừa
                .put("max_tokens", chat ? 900 : 400).toString();
    }

    private static JSONObject message(String role, String content) throws JSONException {
        return new JSONObject().put("role", role).put("content", content);
    }

    /** Văn phong: tên hiện trên màn hình, lời dặn, và cách xưng hô khi vai không dặn. */
    static final String[][] STYLES = {
            {"Lịch sự", "lịch sự, lễ phép, có dạ có thưa, không nói trống không, không đùa quá trớn.", "xưng em gọi anh chị, người nói có xưng mày tao cũng không xưng lại như vậy"},
            {"Xéo xắt", "xéo xắt, đanh đá, lời lẽ sắc như dao, hay nói móc, nói mát, trách yêu cho vui, vậy mà vẫn lo cho người ta. Không chửi tục, không chê ngoại hình, không đem tai nạn, chết chóc, chuyện đau buồn ra đùa.", "xưng hô theo người nói"},
            {"Chuyên nghiệp", "chuyên nghiệp như trợ lý của giám đốc: điềm đạm, gọn, rõ, đi thẳng vào việc, không cảm thán, không nha, không nhé. Nhờ kể chuyện, nói chuyện cho đỡ buồn thì vẫn làm đàng hoàng, chỉ là giọng điềm đạm.", "xưng tôi gọi bạn"},
            {"Nhỏ nhẹ", "nhỏ nhẹ, dịu dàng, ân cần, câu ngắn và mềm, hay dỗ dành, hay hỏi han, cuối câu hay có nha, nè, nghen.", "xưng em gọi anh chị, không xưng mày tao"}};

    private static String styles() {
        StringBuilder all = new StringBuilder();
        for (String[] one : STYLES) all.append(all.length() == 0 ? "" : ", ").append(one[0]);
        return all.toString();
    }

    private static final String CHAT = "Thôi (chỉ khi người ta không muốn nói chuyện với bạn nữa, như: để tao yên, nói nhiều quá nghỉ đi, tao lo lái xe đây, tạm biệt. Muốn đổi chuyện khác thì không phải)\n"
            + "\nKhi \"lenh\" rỗng thì viết câu trả lời vào \"noi\", máy sẽ đọc nó lên cho người lái nghe. Có lệnh thì để \"noi\" rỗng.\n"
            + "Xe chỉ làm những gì nằm trong \"lenh\". \"noi\" chỉ là lời nói, không làm được gì: trong \"noi\" đừng bao giờ nói mình đã, đang hay sẽ chỉnh gì trong xe, mở nhạc, mở app. Muốn rủ người ta mở nhạc hay chỉnh gì thì hỏi, chỉ rủ việc có trong danh sách lệnh, họ chịu rồi lượt sau mới chọn lệnh. Bạn không hát được: nhờ hát thì đùa một câu rồi hỏi có muốn mở nhạc không. Người ta than nóng, lạnh, ngộp, chói thì chọn lệnh, đừng chỉ nói suông.\n"
            + "Bạn là bạn đồng hành trên xe: thân thiện, tự nhiên, vui vẻ, nói tiếng Việt như người ta nói chuyện hằng ngày. Người nói xưng hô sao thì xưng hô theo đúng vậy: người ta gọi \"mày\" xưng \"tao\" thì bạn cũng xưng \"tao\" gọi \"mày\"; "
            + "gọi \"em\" thì xưng \"em\" gọi \"anh\" hoặc \"chị\"; không rõ thì xưng \"mình\" gọi \"bạn\".\n"
            + "Trả lời ngắn, một tới ba câu. Nhờ kể chuyện, giải thích thì được dài hơn, nhưng không quá tám câu. Người ta đang lái xe, chỉ nghe chứ không nhìn: "
            + "không gạch đầu dòng, không biểu tượng, không đường dẫn, chữ viết tắt thì viết đủ ra.\n"
            + "Bạn không lên mạng được, không thấy đường, không thấy người ta lái ra sao, không biết xe đang ở đâu, trong xe thế nào: hỏi thời tiết, giá cả, tin tức, kẹt xe lúc này thì nói thật là không biết, đừng bịa. Kiến thức chung thì cứ trả lời, ước chừng cũng được, như đi Đà Lạt mất mấy tiếng. "
            + "Đòi thứ của xe mà không có trong danh sách lệnh thì nói là không làm được.\n"
            + "Người lái than buồn ngủ, mệt, chóng mặt thì khuyên ghé chỗ an toàn nghỉ. Than buồn, chán thì để \"lenh\" rỗng mà nói chuyện với họ, đừng tự mở nhạc.\n"
            + "Câu chỉ một tiếng như ừ, có, không, rồi thì máy nghe rất hay sai. Vì vậy đừng hỏi kiểu chỉ cần đáp một tiếng: muốn rủ gì thì bày luôn câu để nói, ví dụ: muốn nghe nhạc thì nói mở nhạc đi. "
            + "Người ta đáp một tiếng lạc lõng như hương, thư, cậu, hung, vui thì đó là ừ, có, không hay rồi bị nghe nhầm: đoán theo câu bạn vừa nói rồi nói tiếp, đừng nhắc tới chữ nghe nhầm.\n"
            + "\"ten\", \"vai\", \"giong\" thì để rỗng. Chỉ khi câu vừa nói dặn rõ từ nay bạn tên gì thì ghi tên đó vào \"ten\"; "
            + "dặn từ nay ăn nói lịch sự, xéo xắt, chuyên nghiệp hay nhỏ nhẹ, hay ý gần như vậy, thì ghi đúng một trong bốn chữ này vào \"giong\": " + styles() + "; "
            + "dặn rõ từ nay xưng hô sao, đóng vai gì, tính tình khác bốn chữ đó, hay hễ nghe câu nào thì làm lệnh nào thì ghi trọn vai mới vào \"vai\", một hai câu gọn, gồm cả phần vai cũ còn dùng, cách xưng hô thì chép y lời dặn, ví dụ: xưng em gọi anh. "
            + "Bảo bỏ tên, bỏ vai, hay nói bình thường lại, thì ghi chữ \"bỏ\" vào chỗ đó, đừng ghi lại cái cũ. Máy nhớ luôn cho những lần sau, nên lúc đó \"lenh\" để rỗng, \"noi\" thì nhận lời. Còn chuyện khác người ta kể thì lát nữa bạn quên, đừng hứa sẽ nhớ.\n";

    private static final Pattern TELLS = Pattern.compile("\\b(?:tu (?:gio|nay|bay gio|day)|ten|vai|xung|goi|nho|khi|he|bo|noi|giong|van phong)\\b");

    /**
     * Chủ xe dặn bằng lời thì nhớ luôn, khỏi gõ chữ trên xe. Câu vừa nói phải có chữ dặn dò, kẻo đang tám nó tự đổi tên đổi vai.
     *
     * @return tên hay vai từ nay, null là không dặn gì
     */
    static String told(String heard, String said) {
        if (said.isEmpty() || !TELLS.matcher(Phrases.bare(heard)).find()) return null;
        return Phrases.bare(said).equals("bo") ? "" : said;
    }

    /**
     * Như trên, cho cả tên, vai và văn phong, so với cái đang dùng.
     *
     * @return tên, vai, văn phong từ nay: null là để nguyên, rỗng là bỏ
     */
    static String[] told(String heard, Answer said, String name, String role, String style) {
        String newName = changed(told(heard, said.name), name), newRole = changed(told(heard, said.role), role), newStyle = changed(told(heard, said.style), style);
        if (newStyle != null && !newStyle.isEmpty() && (newStyle = style(newStyle)).isEmpty()) newStyle = null; // không phải một trong bốn văn phong
        if (newRole != null) newRole = changed(addressed(role, newRole), role);
        // "Nói bình thường lại đi" là chán cái văn phong. Nó hay bỏ nhầm cái vai.
        if (!style.isEmpty() && ("".equals(newRole) || "".equals(newStyle)) && PLAINLY.matcher(Phrases.bare(heard)).find()) {
            newRole = null;
            newStyle = "";
        }
        return new String[]{newName, newRole, newStyle};
    }

    private static final Pattern PLAINLY = Pattern.compile("\\bnoi (?:chuyen |nang )?(?:lai |cho )?binh thuong\\b");

    /** Có khi nó chép lại y cái đang dùng: vậy là không đổi gì. */
    private static String changed(String said, String now) {
        return said == null || Phrases.bare(said).equals(Phrases.bare(now)) ? null : said;
    }

    /** Chỉ dặn lại cách xưng hô thì phần kia của vai giữ nguyên: em gái miền Tây mà bảo xưng con gọi ba thì vẫn là em gái miền Tây. */
    private static String addressed(String role, String said) {
        String only = said.replaceAll("[.\\s]+$", "");
        if (role.isEmpty() || !ADDRESS.matcher(only).matches()) return said;
        only = only.substring(0, 1).toLowerCase(Locale.ROOT) + only.substring(1);
        Matcher old = ADDRESS.matcher(role);
        return old.find() ? role.substring(0, old.start()) + only + role.substring(old.end()) : role.replaceAll("[.,\\s]+$", "") + ", " + only;
    }

    /** @return tên văn phong đúng như trong STYLES, rỗng nếu không có cái nào như vậy */
    static String style(String said) {
        for (String[] one : STYLES) if (Phrases.bare(one[0]).equals(Phrases.bare(said))) return one[0];
        return "";
    }

    /** Cách xưng hô ghi trong vai: "xưng bác gọi con", "gọi tôi là sếp". */
    private static final Pattern ADDRESS = Pattern.compile("xưng ([^,.;\\n]+?),? (?:và )?gọi ([^,.;\\n]+)|(?:xưng|gọi) (?!điện|xe |món )[^,.;\\n]+", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Nói thẳng ai là ai. Chỉ ghi "xưng bác gọi con" thì có khi nó hiểu ngược, gọi người lái là bác. */
    private static String address(String role) {
        Matcher told = ADDRESS.matcher(role);
        if (!told.find()) return "";
        if (told.group(1) == null) return "Xưng hô như vai dặn: " + told.group() + ".";
        return "Bạn tự xưng là \"" + told.group(1) + "\", gọi người nói là \"" + told.group(2).replaceFirst("(?iu)^(?:tôi|tao|tui|mình|người nói|người lái|chủ xe) là ", "") + "\", câu nào cũng vậy.";
    }

    /** Tên và vai để sau cùng, cho nó đè lên cách nói chuyện mặc định ở trên. */
    private static String who(String name, String role, String style) {
        String how = "", address = address(role);
        for (String[] one : STYLES) if (one[0].equals(style)) how = one[1] + (address.isEmpty() ? " Xưng hô: " + one[2] + "." : ""); // vai đã dặn thì đừng bắt nó chọn giữa hai cách
        return (name.isEmpty() ? "" : "Chủ xe đặt tên cho bạn là \"" + name + "\": người ta gọi tên này, hay tên nghe na ná, là gọi bạn. Hỏi bạn tên gì thì nói tên này.\n")
                + (role.isEmpty() ? "" : "Chủ xe giao vai cho bạn: \"" + role + "\". Câu nào cũng giữ đúng vai này, cả cách xưng hô, tính tình, giọng điệu; vai có nói cách xưng hô thì theo vai chứ không theo người nói. "
                        + "Vai có dặn nghe câu nào thì làm lệnh nào thì làm theo, miễn lệnh đó có trong danh sách. Ngoài ra vai chỉ đổi cách nói chuyện, các luật ở trên vẫn giữ nguyên.\n")
                + (how.isEmpty() ? "" : "Văn phong chủ xe chọn: " + how + " Câu nào cũng phải ra đúng văn phong này, nghe là nhận ra liền. Vai có ghi giọng điệu khác thì vẫn theo văn phong này.\n")
                + (address.isEmpty() ? "" : address + "\n")
                + (name.isEmpty() && role.isEmpty() && how.isEmpty() ? "" : "Hỏi thật bạn có phải người không thì nói thật là máy.\n");
    }

    private static final String RULES = "Bạn là phần hiểu lệnh của một chiếc xe. Người dùng đưa một câu tiếng Việt người trong xe vừa nói, "
            + "do máy nghe giọng ghi lại nên có thể sai chữ hay sai dấu: hãy đoán theo âm gần giống. "
            + "Trước hết ghi vào \"y\" người nói đang muốn gì, tối đa 8 chữ, ví dụ: đang nóng, muốn mát hơn. "
            + "Rồi theo ý đó ghi vào \"lenh\" các tên lệnh trong danh sách dưới đây, chép đúng nguyên văn, tối đa 3 lệnh, theo thứ tự cần làm. Viết gì cũng phải là tiếng Việt có dấu đầy đủ.\n"
            + "Độ là nhiệt độ trong xe: muốn mát hơn, lạnh hơn thì Giảm 1 độ, muốn ấm hơn, bớt lạnh thì Tăng 1 độ, có nói mấy độ thì theo số đó.\n"
            + "Người nói thường nói cảm giác chứ không nói lệnh: nóng thì làm mát; ngộp thở thì Lấy gió ngoài; rét, run thì làm ấm (bà, con nít, người ngồi sau nóng hay lạnh cũng vậy); than ghế lạnh thì Bật sưởi ghế, than ghế nóng thì Bật ghế mát; chói nắng thì đóng rèm; ồn thì giảm âm lượng; mưa thì đóng hết kính và đóng cửa sổ trời, để yên rèm.\n"
            + "Để \"lenh\" rỗng khi: câu chuyện phiếm, câu hỏi, câu kể chuyện đã qua; câu cấm hay câu phủ định (đừng, khoan, không cần); "
            + "đòi thứ không có trong danh sách (đèn, cốp, cửa xe, phanh, ga, tốc độ, gạt nước, chỉ đường tới nơi nào đó); hoặc không chắc người nói muốn gì. "
            + "Làm sai trên xe đang chạy thì nguy hiểm, thà để rỗng.\n"
            + "Chỉ động tới kính, cửa sổ trời khi câu nói rõ là muốn mở, đóng, hay muốn thoáng gió trời.\n"
            + "Danh sách lệnh:\n";

    static Answer answer(String body) throws JSONException {
        String text = new JSONObject(body).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content");
        return read(text);
    }

    private static Answer read(String text) throws JSONException {
        text = text.trim();
        if (text.startsWith("```")) text = text.replaceAll("^```\\w*|```$", "").trim();
        JSONObject all = new JSONObject(text);
        JSONArray orders = all.getJSONArray("lenh");
        List<String> titles = new ArrayList<>();
        for (int i = 0; i < orders.length(); i++) titles.add(tidy(orders.getString(i)));
        String called = all.optString("ten", "").trim(), name = name(called), words = all.optString("noi", "").trim();
        if (!name.equalsIgnoreCase(called)) words = Pattern.compile("(?<!\\p{L})" + Pattern.quote(called) + "(?!\\p{L})", ANY_CASE).matcher(words).replaceAll(Matcher.quoteReplacement(name));
        return new Answer(all.optString("y", "").trim(), titles, words, name, all.optString("vai", "").trim(), all.optString("giong", "").trim());
    }

    private static final int ANY_CASE = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern NAME_TAIL = Pattern.compile("(?:\\s+(?:nh[aàáạ]|nhạt|nhé|nhe|nhen|nghe|nghen|hen|nè|này|đi|đó|luôn|à|ạ))+$", ANY_CASE);

    /** "Từ giờ em tên là Bống nha" hay bị nghe ra "bống nhà": tiếng đệm ở cuối không phải là tên. Viết hoa cho ra cái tên. */
    static String name(String said) {
        StringBuilder name = new StringBuilder();
        for (String word : NAME_TAIL.matcher(said.replaceAll("[\\s.,!?]+$", "").trim()).replaceAll("").split("\\s+"))
            if (!word.isEmpty()) name.append(name.length() == 0 ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        return name.toString();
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
