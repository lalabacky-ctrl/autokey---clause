package vn.cockpit.keyhook;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.provider.Settings;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Cài đặt: mỗi nút vô lăng bấm 1 / 2 / 3 lần hoặc giữ thì làm gì, lúc máy lên thì mở app nào.
 *
 * Lưu trong Settings.Global vì màn hình cài đặt chạy ở tiến trình khác (có thể khác người dùng)
 * với phần xử lý phím, mà Settings.Global thì chung cho cả máy.
 */
final class Config {
    static final String MODE = "mode";
    /** Nút GEELY: AutoKeyServer gọi là "home". */
    static final String HOME = "home";
    /** Nút trò chuyện (hình người nói): xe dùng để gọi trợ lý. */
    static final String VOICE = "voice";
    /** Các nút gán được. */
    static final String[] ASSIGNABLE = {HOME, MODE, VOICE};
    /** Cụm nút nhạc: không gán được, chỉ để ghi nhật ký và nháy trên hình vô lăng. */
    static final String NEXT = "next", PREVIOUS = "previous", PLAY = "play";
    static final String[] KEYS = {MODE, HOME, VOICE, NEXT, PREVIOUS, PLAY};
    static final int MAX_CLICKS = 3;
    /** Ô "giữ nút", đứng chung hàng với các ô bấm 1, 2, 3 lần. */
    static final int HOLD = 0;
    static final int[] SLOTS = {1, 2, MAX_CLICKS, HOLD};

    static final String DEFAULT = "mac_dinh";
    static final String NONE = "khong";
    static final String CAMERA_360 = "cam360";
    static final String GO_HOME = "man_hinh_chinh";
    /** Về app xem ngay trước app đang hiện. */
    static final String LAST_APP = "app_truoc";
    /** Nghe lệnh nói rồi làm theo. */
    static final String LISTEN = "nghe_lenh";
    static final String APP_PREFIX = "app:";
    /** Các việc chỉ ra lệnh bằng giọng nói mới có. */
    static final String SAY_CAMERA_ON = "noi:mo_cam", SAY_CAMERA_OFF = "noi:tat_cam", SAY_NEXT = "noi:bai_ke",
            SAY_PREVIOUS = "noi:bai_truoc", SAY_PAUSE = "noi:dung", SAY_PLAY = "noi:phat",
            SAY_LOUDER = "noi:to", SAY_QUIETER = "noi:nho",
            SAY_VOICE_UP = "noi:giong_to", SAY_VOICE_DOWN = "noi:giong_nho";
    /** Phát bài này trên YouTube, theo sau là chữ để tìm. */
    static final String SONG = "noi:bai:";
    private static final String ASK_GLASS = "autokey_hoi_kinh";
    /** Trong nhật ký: app nhận lệnh của nút nhạc. */
    static final String PLAYER_PREFIX = "phat:";
    /** Trong nhật ký: quay về app này. */
    static final String BACK_PREFIX = "ve:";

    /** Nhịp bấm: chờ lần bấm kế tiếp bao lâu (ms) và tên gọi. */
    static final int[] WINDOWS = {200, 300, 400, 500, 700};
    private static final String[] WINDOW_NAMES = {"Rất nhanh", "Nhanh", "Vừa", "Chậm", "Rất chậm"};
    /** Android cũng chờ chừng này khi đếm số lần bấm phím cứng. */
    private static final int DEFAULT_WINDOW = 300;
    private static final String WINDOW = "autokey_thoi_gian_cho";
    private static final String START_APP = "autokey_khoi_dong";
    private static final String AUTO_UPDATE = "autokey_tu_cap_nhat";
    private static final String TALK = "autokey_tro_chuyen";
    private static final String VOICE_STATE = "autokey_giong_noi";
    private static final String READER_STATE = "autokey_giong_doc";
    private static final String LOG = "autokey_nhat_ky";
    private static final int LOG_LINES = 40;
    private static final String STARTED = "Bắt đầu chạy";
    /** Dòng thô: nút nhấn xuống, nhả ra, đang giữ, hay lúc bắt đầu chạy. Kết quả của lần bấm nằm ở dòng khác. */
    private static final Pattern RAW = Pattern.compile(
            "[^→]*( nhấn| nhả( — .*)?| \\(\\d+\\)( — .*)?| " + STARTED + ".*)");
    /** Lúc máy vừa lên, app chưa mở được cũng phải tìm ra, kẻo hiện tên gói thay cho tên app. */
    static final int ANY_APP = PackageManager.MATCH_DIRECT_BOOT_AWARE | PackageManager.MATCH_DIRECT_BOOT_UNAWARE;

    private Config() {}

    static String keyName(String key) {
        switch (key) {
            case MODE: return "Nút MODE";
            case HOME: return "Nút GEELY";
            case VOICE: return "Nút trò chuyện";
            case NEXT: return "Nút bài kế";
            case PREVIOUS: return "Nút bài trước";
            default: return "Nút dừng / phát";
        }
    }

    /** Việc xe vẫn làm khi bấm nút này. */
    static String factoryJob(String key) {
        return MODE.equals(key) ? "Đổi nguồn nhạc" : VOICE.equals(key) ? "Gọi trợ lý xe" : "Về màn hình chính";
    }

    static String get(Context c, String key, int clicks) {
        String v = Settings.Global.getString(c.getContentResolver(), name(key, clicks));
        if (v == null) return clicks == 1 ? DEFAULT : NONE;
        return v;
    }

    static void set(Context c, String key, int clicks, String action) {
        Settings.Global.putString(c.getContentResolver(), name(key, clicks), action);
    }

    private static String name(String key, int clicks) {
        return "autokey_" + key + "_" + (clicks == HOLD ? "giu" : clicks);
    }

    /**
     * Có giành nút này không. Chưa gán gì thì không, để xe xử lý y như bình thường.
     */
    static boolean claims(Context c, String key) {
        return !DEFAULT.equals(get(c, key, 1)) || maxClicks(c, key) > 1 || holds(c, key);
    }

    /** Bấm gì để ra lệnh giọng nói, null là chưa nút nào gọi được. */
    static String howToTalk(Context c) {
        for (String key : new String[]{VOICE, MODE, HOME}) {
            for (int n : SLOTS) {
                if (!LISTEN.equals(get(c, key, n))) continue;
                String button = "nút" + keyName(key).substring(3);
                return n == HOLD ? "Giữ " + button : "Bấm " + button + (n == 1 ? "" : " " + n + " lần");
            }
        }
        return null;
    }

    /**
     * Cài xong là dùng được: chưa nút nào gọi giọng nói mà nút trò chuyện chưa ai đụng tới thì gán luôn cho nó.
     * Chủ xe đã tự chọn việc cho một ô của nút đó, kể cả chọn "như xe", thì thôi.
     */
    static void giveTalkButton(Context c) {
        if (howToTalk(c) != null) return;
        for (int n : SLOTS) if (Settings.Global.getString(c.getContentResolver(), name(VOICE, n)) != null) return;
        set(c, VOICE, 1, LISTEN);
    }

    /** Điện thoại đang nối với xe qua CarPlay, Android Auto… Xe tự ghi số này. */
    static boolean phoneLinked(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), "connect_brand", 0) != 0;
    }

    /** Số lần bấm lớn nhất có gán việc. */
    static int maxClicks(Context c, String key) {
        for (int n = MAX_CLICKS; n > 1; n--) {
            if (!NONE.equals(get(c, key, n))) return n;
        }
        return 1;
    }

    /** Có gán việc cho "giữ nút" không. */
    static boolean holds(Context c, String key) {
        return !NONE.equals(get(c, key, HOLD));
    }

    /** App tự mở lúc máy lên, hoặc NONE. */
    static String startApp(Context c) {
        String v = Settings.Global.getString(c.getContentResolver(), START_APP);
        return v == null ? NONE : v;
    }

    static void setStartApp(Context c, String action) {
        Settings.Global.putString(c.getContentResolver(), START_APP, action);
    }

    /** Có bản mới thì tự tải sẵn, chờ bấm mới cài; thiếu bộ nghe thì tự tải. Mặc định là có. */
    static boolean autoUpdate(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), AUTO_UPDATE, 1) != 0;
    }

    static void setAutoUpdate(Context c, boolean on) {
        Settings.Global.putInt(c.getContentResolver(), AUTO_UPDATE, on ? 1 : 0);
    }

    /** Gemini có trả lời thành tiếng khi câu nói không phải là lệnh không. Mặc định là có, miễn là đã tải giọng đọc. */
    static boolean talks(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), TALK, 1) != 0;
    }

    static void setTalks(Context c, boolean on) {
        Settings.Global.putInt(c.getContentResolver(), TALK, on ? 1 : 0);
    }

    /** Máy nói to cỡ nào so với giọng gốc. Giọng gốc là "Vừa", nhỏ hơn nhạc nhiều nên mặc định là "To". */
    static final String[] LOUDNESS = {"Nhỏ", "Vừa", "To", "Rất to"};
    private static final float[] GAINS = {0.5f, 1, 2, 5};
    private static final String VOICE_LOUDNESS = "autokey_giong_to";

    static int loudness(Context c) {
        int chosen = Settings.Global.getInt(c.getContentResolver(), VOICE_LOUDNESS, 2);
        return chosen >= 0 && chosen < LOUDNESS.length ? chosen : 2;
    }

    static void setLoudness(Context c, int which) {
        Settings.Global.putInt(c.getContentResolver(), VOICE_LOUDNESS, which);
    }

    static float gain(Context c) {
        return GAINS[loudness(c)];
    }

    private static final String REMIND = "autokey_nhac_kinh", GREET = "autokey_chao", GREETED = "autokey_chao_luc", TELLS_PARKED = "autokey_xe_bao_tat_may";

    /** Tắt máy mà kính còn mở thì nhắc. Mặc định là có. */
    /** Mở, đóng kính với cửa sổ trời thì có hỏi lại không. Mặc định là có. */
    static boolean asksGlass(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), ASK_GLASS, 1) != 0;
    }

    static void setAsksGlass(Context c, boolean on) {
        Settings.Global.putInt(c.getContentResolver(), ASK_GLASS, on ? 1 : 0);
    }

    static boolean reminds(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), REMIND, 1) != 0;
    }

    static void setReminds(Context c, boolean on) {
        Settings.Global.putInt(c.getContentResolver(), REMIND, on ? 1 : 0);
    }

    /** Lên xe thì chào. Chưa ai chọn thì theo Gemini: có nó trò chuyện thì nó chào, không thì im. */
    static boolean greets(Context c) {
        int chosen = Settings.Global.getInt(c.getContentResolver(), GREET, -1);
        return chosen < 0 ? geminiOn(c) && talks(c) : chosen != 0;
    }

    static void setGreets(Context c, boolean on) {
        Settings.Global.putInt(c.getContentResolver(), GREET, on ? 1 : 0);
    }

    /** Lần chào gần nhất, theo giờ của máy. */
    static long greetedAt(Context c) {
        return Settings.Global.getLong(c.getContentResolver(), GREETED, 0);
    }

    static void setGreetedAt(Context c, long at) {
        Settings.Global.putLong(c.getContentResolver(), GREETED, at);
    }

    /** Xe có cho biết lúc tắt máy và kính đang mở không. Chưa hỏi được thì coi như có. */
    static boolean tellsParked(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), TELLS_PARKED, 1) != 0;
    }

    static void setTellsParked(Context c, boolean can) {
        if (tellsParked(c) != can) Settings.Global.putInt(c.getContentResolver(), TELLS_PARKED, can ? 1 : 0);
    }

    private static final String WAKES = "autokey_goi_ten";

    /** Gọi tên là nghe, khỏi bấm nút, xem {@link Wake}. Mặc định là không: bật lên thì micro mở suốt. */
    static boolean wakes(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), WAKES, 0) != 0;
    }

    static void setWakes(Context c, boolean on) {
        Settings.Global.putInt(c.getContentResolver(), WAKES, on ? 1 : 0);
    }

    static Uri wakesUri() {
        return Settings.Global.getUriFor(WAKES);
    }

    private static final String CHOOSE = "autokey_chon";

    /** Màn hình AutoKey đang mở mà bấm trúng ô còn trống: nhờ nó mở hộp chọn của ô đó. Ghi cả giờ để bấm lại đúng ô cũ vẫn tính là mới. */
    static void choose(Context c, String key, int slot) {
        Settings.Global.putString(c.getContentResolver(), CHOOSE, key + ":" + slot + ":" + System.currentTimeMillis());
    }

    /** @return nút, số của ô */
    static String[] choosing(Context c) {
        String v = Settings.Global.getString(c.getContentResolver(), CHOOSE);
        return v == null ? null : v.split(":");
    }

    static Uri chooseUri() {
        return Settings.Global.getUriFor(CHOOSE);
    }

    /** Nhờ Gemini hiểu câu lạ: rỗng là tắt, còn lại là một trong ba trạng thái dưới. Mã khóa không nằm ở đây, xem Gemini. */
    static final String GEMINI_ON = "co", GEMINI_TRYING = "thu", GEMINI_FAILED = "loi:";
    private static final String GEMINI = "autokey_gemini";

    static String geminiState(Context c) {
        String v = Settings.Global.getString(c.getContentResolver(), GEMINI);
        return v == null ? "" : v;
    }

    static boolean geminiOn(Context c) {
        return GEMINI_ON.equals(geminiState(c));
    }

    /** Mã khóa đã lưu mà chưa thử được vì mất mạng. */
    static final String GEMINI_UNTRIED = GEMINI_FAILED + "Chưa thử được mã khóa: ";

    static boolean geminiUntried(Context c) {
        return geminiState(c).startsWith(GEMINI_UNTRIED);
    }

    static void setGeminiState(Context c, String state) {
        Settings.Global.putString(c.getContentResolver(), GEMINI, state);
    }

    static Uri geminiUri() {
        return Settings.Global.getUriFor(GEMINI);
    }

    /** Tên, vai, văn phong chủ xe đặt cho Gemini, rỗng là chưa đặt. App khác đọc được như mọi cài đặt ở đây, hộp đặt tên có dặn đừng ghi chuyện riêng tư. */
    private static final String GEMINI_NAME = "autokey_gemini_ten", GEMINI_ROLE = "autokey_gemini_vai", GEMINI_STYLE = "autokey_gemini_giong";
    static final int MOST_NAME = 24, MOST_ROLE = 400;

    static String geminiName(Context c) {
        return tidy(Settings.Global.getString(c.getContentResolver(), GEMINI_NAME), MOST_NAME);
    }

    static String geminiRole(Context c) {
        return tidy(Settings.Global.getString(c.getContentResolver(), GEMINI_ROLE), MOST_ROLE);
    }

    /** Một trong các tên ở Gemini.STYLES. */
    static String geminiStyle(Context c) {
        return Gemini.style(tidy(Settings.Global.getString(c.getContentResolver(), GEMINI_STYLE), MOST_NAME));
    }

    static void setGeminiRole(Context c, String name, String role, String style) {
        Settings.Global.putString(c.getContentResolver(), GEMINI_NAME, tidy(name, MOST_NAME));
        Settings.Global.putString(c.getContentResolver(), GEMINI_ROLE, tidy(role, MOST_ROLE));
        Settings.Global.putString(c.getContentResolver(), GEMINI_STYLE, style);
    }

    /** Gọn trong một dòng, không có dấu ngoặc kép: chữ này nằm giữa hai dấu ngoặc trong lời dặn Gemini. */
    static String tidy(String s, int most) {
        String one = s == null ? "" : s.replaceAll("[\\s\"“”]+", " ").trim();
        return one.length() <= most ? one : one.substring(0, most).trim();
    }

    /** Mô hình giọng nói: rỗng là chưa tải, còn lại là một trong ba trạng thái dưới. */
    static final String VOICE_READY = "xong", VOICE_LOADING = "tai:", VOICE_FAILED = "loi:";

    static String voiceState(Context c) {
        String v = Settings.Global.getString(c.getContentResolver(), VOICE_STATE);
        return v == null ? "" : v;
    }

    static void setVoiceState(Context c, String state) {
        Settings.Global.putString(c.getContentResolver(), VOICE_STATE, state);
    }

    /** Giọng đọc của Gemini, cùng kiểu trạng thái với bộ nghe. */
    static String readerState(Context c) {
        String v = Settings.Global.getString(c.getContentResolver(), READER_STATE);
        return v == null ? "" : v;
    }

    static void setReaderState(Context c, String state) {
        Settings.Global.putString(c.getContentResolver(), READER_STATE, state);
    }

    static Uri readerUri() {
        return Settings.Global.getUriFor(READER_STATE);
    }

    static Uri voiceUri() {
        return Settings.Global.getUriFor(VOICE_STATE);
    }

    /** Bản AutoKey đang cài trên máy. */
    static int version(Context c) {
        return installed(c).versionCode;
    }

    static PackageInfo installed(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e); // chính mình đang chạy đây
        }
    }

    static int window(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), WINDOW, DEFAULT_WINDOW);
    }

    static void setWindow(Context c, int ms) {
        Settings.Global.putInt(c.getContentResolver(), WINDOW, ms);
    }

    static String windowName(int ms) {
        int i = WINDOWS.length - 1;
        while (i > 0 && ms < WINDOWS[i]) i--;
        return WINDOW_NAMES[i];
    }

    /**
     * Đọc sẵn các ô đã gán, gọi sau mỗi lần ghi nhật ký. Android nhớ giúp các giá trị đã đọc, nhưng có ai ghi vào cài đặt
     * chung của máy là nó quên hết, lần bấm sau lại phải chờ hỏi từng ô.
     */
    static void warm(Context c) {
        apps(c);
        window(c);
    }

    /** Các app đã gán cho nút, mỗi app một lần. */
    static Set<String> apps(Context c) {
        Set<String> apps = new LinkedHashSet<>();
        for (int n : SLOTS) {
            for (String key : ASSIGNABLE) {
                String action = get(c, key, n);
                if (action.startsWith(APP_PREFIX)) apps.add(action);
            }
        }
        return apps;
    }

    static String logLine(long at, String line) {
        return new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date(at)) + " " + line + "\n";
    }

    /** Ghi thêm các dòng vào nhật ký, giữ lại các dòng gần nhất. */
    static synchronized void log(Context c, String newLines) {
        String[] lines = (readLog(c) + newLines).split("\n");
        StringBuilder sb = new StringBuilder();
        for (int i = Math.max(0, lines.length - LOG_LINES); i < lines.length; i++) {
            sb.append(lines[i]).append('\n');
        }
        Settings.Global.putString(c.getContentResolver(), LOG, sb.toString());
    }

    static String readLog(Context c) {
        String v = Settings.Global.getString(c.getContentResolver(), LOG);
        return v == null ? "" : v;
    }

    /**
     * Dòng nhật ký lúc phần xử lý phím bắt đầu chạy: nhìn là biết nó tự chạy lúc máy lên hay chờ mở app mới chạy.
     *
     * @param uptime máy đã mở được bao lâu (ms)
     */
    static String started(int version, long uptime) {
        long seconds = uptime / 1000;
        return STARTED + " bản " + version + ", "
                + (seconds < 120 ? seconds + " giây" : seconds / 60 + " phút") + " sau khi bật máy";
    }

    static boolean isRaw(String line) {
        return RAW.matcher(line).matches();
    }

    /** Dòng mới nhất trong nhật ký, rỗng nếu chưa có. */
    static String lastLine(String log) {
        String all = log.trim();
        return all.substring(all.lastIndexOf('\n') + 1);
    }

    /** Trong nhật ký, từ chỗ này trở đi là lời gốc của máy, để dò lỗi. Màn hình chính không hiện khúc này. */
    static final String WHY = "  ·  máy báo ";

    /** Dòng mới nhất báo kết quả một lần bấm, rỗng nếu chưa có. */
    static String lastResult(String log) {
        String[] lines = log.split("\n");
        for (int i = lines.length - 1; i >= 0; i--) if (!isRaw(lines[i])) return lines[i].split(WHY)[0];
        return "";
    }

    /** Địa chỉ để theo dõi khi nhật ký có dòng mới. */
    static Uri logUri() {
        return Settings.Global.getUriFor(LOG);
    }

    /** Hỏi tìm các app có icon ngoài màn hình chính. */
    static Intent launcher() {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
    }

    /** Tên gói của app đã gán. */
    static String appOf(String action) {
        return action.substring(APP_PREFIX.length()).split("/")[0];
    }

    /**
     * Cửa vào của app đã gán. Đổi icon (YouTube ReVanced có mục này) hay cập nhật thì app có thể tắt cửa cũ,
     * mở cửa khác. Khi đó lấy cửa đang có icon ngoài màn hình chính, khỏi phải gán lại.
     *
     * @param action việc đã gán, bắt đầu bằng APP_PREFIX
     * @return null nếu app đã gỡ
     */
    static ActivityInfo entry(PackageManager pm, String action) {
        ComponentName saved = ComponentName.unflattenFromString(action.substring(APP_PREFIX.length()));
        if (saved == null) return null;
        try {
            return pm.getActivityInfo(saved, ANY_APP);
        } catch (PackageManager.NameNotFoundException e) {
            List<ResolveInfo> icons = pm.queryIntentActivities(launcher().setPackage(saved.getPackageName()), ANY_APP);
            return icons.isEmpty() ? null : icons.get(0).activityInfo;
        }
    }

    /** Tên hiển thị của một việc đã gán. */
    static String label(Context c, String action) {
        if (DEFAULT.equals(action)) return "Như xe";
        if (NONE.equals(action)) return "Không làm gì";
        if (CAMERA_360.equals(action)) return "Mở / tắt camera 360";
        if (GO_HOME.equals(action)) return "Về màn hình chính";
        if (LAST_APP.equals(action)) return "Về app trước";
        if (LISTEN.equals(action)) return "Ra lệnh giọng nói";
        if (action.startsWith(APP_PREFIX)) {
            PackageManager pm = c.getPackageManager();
            ActivityInfo entry = entry(pm, action);
            if (entry != null) return "Mở " + entry.loadLabel(pm);
            return "App đã gỡ (" + appOf(action) + ")";
        }
        if (action.startsWith(BACK_PREFIX)) return "Về " + appName(c, action.substring(BACK_PREFIX.length()));
        if (action.startsWith(PLAYER_PREFIX)) return appName(c, action.substring(PLAYER_PREFIX.length()));
        return action;
    }

    /** Tên người ta vẫn gọi app đó. App đã gỡ thì đành trả lại tên gói. */
    static String appName(Context c, String packageName) {
        PackageManager pm = c.getPackageManager();
        try {
            return pm.getApplicationInfo(packageName, ANY_APP).loadLabel(pm).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return packageName;
        }
    }
}
