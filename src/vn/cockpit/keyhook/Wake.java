package vn.cockpit.keyhook;

import android.content.Context;
import android.database.ContentObserver;
import android.media.AudioManager;
import android.media.AudioRecordingConfiguration;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Gọi tên là nghe: "Bống ơi" thay cho bấm nút. Mặc định tắt, vì bật lên là micro mở suốt.
 *
 * Android 9 chỉ cho một app thu tiếng một lúc. Ở đây xin micro theo kiểu "chờ gọi tên" (HOTWORD): app khác mở micro, hay có
 * điện thoại, là Android lấy lại liền và app đó không hề biết. Bị lấy rồi thì chờ người ta xong mới xin lại.
 *
 * Phần lớn thời gian chỉ đo tiếng to nhỏ. Có tiếng nói bật lên mới giải khúc đầu câu ra chữ, không phải tên thì quên ngay:
 * không gửi đi đâu, không lưu, không ghi vào nhật ký.
 */
abstract class Wake {
    private static final String TAG = "AutoKey";
    /** Chủ xe chưa đặt tên, hay đặt tên mà bộ nghe tiếng Việt không nghe ra, thì gọi tên này. */
    static final String DEFAULT = "Bống";
    /** Đang nghe thì chừng này hỏi lại một lần: có điện thoại không, có ai cần micro không, màn hình còn sáng không. */
    private static final long LOOK_MS = 500;
    /** Chỗ khác vừa dùng micro xong thì chờ chừng này mới mở lại. */
    private static final long SETTLE_MS = 1_500;
    /** Mất micro mà không biết ai lấy: lần đầu chờ chừng này, mỗi lần sau gấp đôi. Nghe yên được một lúc thì tính lại từ đầu. */
    private static final long RETRY_MS = 2_000, MOST_RETRY_MS = 60_000, CALM_MS = 60_000;
    /** Giải xong một khúc thì nghỉ gấp mấy lần lúc giải: có ồn cỡ nào cũng không ăn quá một phần năm của một nhân. */
    private static final int REST_TIMES = 4, MOST_REST_MS = 2_000;
    /** Gọi rồi thì chừng này phần nghe lệnh phải mở lên, không thì chờ gọi tiếp. */
    private static final long HANDED_MS = 2_000;

    private final Context c;
    private final ContentObserver watch;
    private volatile boolean on = true;

    Wake(Context c) {
        this.c = c;
        watch = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override public void onChange(boolean self) {
                if (Config.wakes(Wake.this.c)) return;
                Log.i(TAG, "chờ gọi tên: tắt");
                stop();
                off();
            }
        };
        c.getContentResolver().registerContentObserver(Config.wakesUri(), false, watch);
        new Thread("goi-ten") {
            @Override public void run() { Wake.this.run(); }
        }.start();
    }

    /** Phần giọng nói đang bận nghe, đang đọc, hay đang trò chuyện. Hỏi luôn luôn nên phải trả lời liền. */
    abstract boolean busy();

    abstract Sound microphone();

    abstract String decode(float[] samples) throws IOException;

    /** Có người gọi. @param rest nói luôn cả lệnh thì đây là micro đang mở, kèm khúc đã nghe. Null là chỉ gọi tên */
    abstract void called(Sound rest);

    /** Vừa bị tắt trong Cài đặt. */
    abstract void off();

    void stop() {
        on = false;
        c.getContentResolver().unregisterContentObserver(watch);
    }

    // ---------------- giữ micro ----------------

    private void run() {
        long retry = RETRY_MS;
        boolean waited = false;
        while (on) {
            long begun = SystemClock.elapsedRealtime();
            try {
                String why = busy() ? "phần giọng nói đang dùng" : blocked(0);
                if (why != null) {
                    if (!waited) Log.i(TAG, "chờ gọi tên: nhường micro, " + why);
                    waited = true;
                    SystemClock.sleep(LOOK_MS);
                } else if (waited) {
                    waited = false;
                    SystemClock.sleep(SETTLE_MS); // rồi xem lại lần nữa cho chắc
                } else {
                    listen();
                    retry = RETRY_MS;
                }
            } catch (Throwable t) {
                if (!on) break;
                if (SystemClock.elapsedRealtime() - begun > CALM_MS) retry = RETRY_MS;
                Log.i(TAG, "chờ gọi tên: mất micro (" + Plain.why(t) + "), " + retry / 1000 + " giây nữa xin lại");
                for (long until = SystemClock.elapsedRealtime() + retry; on && SystemClock.elapsedRealtime() < until; ) SystemClock.sleep(LOOK_MS);
                retry = Math.min(MOST_RETRY_MS, retry * 2);
            }
        }
    }

    /** Ai đang cần micro hơn mình, null là không ai. @param mine phiên thu của mình */
    private String blocked(int mine) {
        if (!c.getSystemService(PowerManager.class).isInteractive()) return "màn hình tắt"; // thu tiếng là máy không ngủ được, hao bình
        AudioManager audio = c.getSystemService(AudioManager.class);
        if (audio.getMode() != AudioManager.MODE_NORMAL || KeyHook.inCall(c)) return "có điện thoại";
        for (AudioRecordingConfiguration one : audio.getActiveRecordingConfigurations()) if (one.getClientAudioSessionId() != mine) return "app khác đang thu tiếng";
        return null;
    }

    /** Nghe tới khi có người gọi, hay có ai cần micro. Mất micro thì ném lỗi. */
    private void listen() throws IOException {
        Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT + 4); // nhường bản đồ, nhưng đừng xuống hẳn hàng chạy nền kẻo gọi mà chậm thưa
        String name = name(c);
        Sound mic = microphone().hotword();
        boolean lent = false;
        try {
            mic.open();
            Log.i(TAG, "chờ gọi tên: đang nghe");
            Gate gate = new Gate();
            short[] buffer = new short[Gate.STEP];
            long look = SystemClock.elapsedRealtime() + LOOK_MS;
            while (on && !busy()) {
                int n = mic.read(buffer);
                if (n <= 0) throw new Plain.Told("micro báo lỗi " + n);
                long now = SystemClock.elapsedRealtime();
                if (now >= look) {
                    look = now + LOOK_MS;
                    if (blocked(mic.session()) != null) return;
                    name = name(c);
                }
                if (!gate.take(buffer, n)) continue;
                String rest = rest(decode(gate.heard()), name);
                gate.rest((int) Math.min(MOST_REST_MS, REST_TIMES * (SystemClock.elapsedRealtime() - now)));
                if (rest == null || busy() || !on) continue;
                Log.i(TAG, "có người gọi tên" + (rest.isEmpty() ? "" : ", nói luôn lệnh"));
                lent = !rest.isEmpty();
                if (lent) mic.ahead(gate.all());
                else mic.close(); // trả micro trước đã, phần nghe lệnh mở lại theo kiểu của nó
                called(lent ? mic : null);
                for (long until = SystemClock.elapsedRealtime() + HANDED_MS; on && !busy() && SystemClock.elapsedRealtime() < until; ) SystemClock.sleep(50);
                return;
            }
        } finally {
            if (!lent) mic.close();
        }
    }

    // ---------------- lọc tiếng ----------------

    /** Chỉ lấy khúc đầu của mỗi lần có tiếng bật lên khỏi nền. Nhạc hay nói chuyện kéo dài thì chỉ tốn một lần giải. */
    static final class Gate {
        static final int STEP = Sound.RATE / 20; // 50 ms
        /** Giữ lại chừng này trước lúc bật lên, kẻo cụt phụ âm đầu. Một tiếng gọi lâu nhất chừng này. Im chừng này là nói xong. */
        private static final int BEFORE = 7, MOST = 32, QUIET = 6;
        /** Ngắn hơn chừng này thì là tiếng gõ, tiếng còi, khỏi giải. */
        private static final int LEAST = 5;
        /** Nền là chỗ êm nhất trong chừng này nhịp vừa qua. */
        private static final int FLOOR = 40;
        private static final double LOUDER = 1.6, LEAST_LEVEL = 0.0015;

        private final short[] kept = new short[(BEFORE + MOST + 1) * STEP];
        private int length;
        private final double[] levels = new double[FLOOR];
        private int step, loud, quiet, resting;
        private double last, lastHigh;
        /** Từ lúc bật lên tới giờ mấy nhịp, và trong đó mấy nhịp có tiếng. 0 là đang êm. */
        private int since, voiced;
        /** Khúc này giải rồi, chờ êm lại đã. */
        private boolean done;

        Gate() {
            Arrays.fill(levels, 1);
        }

        /** @return đủ một khúc đáng giải rồi, lấy ở {@link #heard} */
        boolean take(short[] b, int n) {
            if (length + n > kept.length) length = 0;
            System.arraycopy(b, 0, kept, length, n);
            length += n;
            double power = 0;
            for (int i = 0; i < n; i++) { // trừ hai lần tiếng ù của máy xe và gió, toàn tiếng trầm: trừ một lần thì gió giật cũng tưởng là nói
                double v = b[i] / 32768d, high = v - 0.95 * last, higher = high - 0.95 * lastHigh;
                last = v;
                lastHigh = high;
                power += higher * higher;
            }
            double level = Math.sqrt(power / n), floor = 1;
            for (double one : levels) floor = Math.min(floor, one);
            levels[step++ % FLOOR] = level;
            boolean speaking = step > BEFORE && level > Math.max(LEAST_LEVEL, floor * LOUDER);
            if (resting > 0) resting--;
            if (since == 0) {
                loud = speaking ? loud + 1 : 0;
                if (loud >= 2 && resting == 0) {
                    since = voiced = loud;
                    quiet = 0;
                    done = false;
                } else keep((BEFORE + loud) * STEP);
                return false;
            }
            since++;
            if (speaking) {
                voiced++;
                quiet = 0;
            } else quiet++;
            if (quiet >= QUIET) { // hết một khúc
                boolean worth = !done && voiced >= LEAST;
                since = loud = 0;
                return worth;
            }
            if (done) keep(BEFORE * STEP);
            else if (since >= MOST) return done = true;
            return false;
        }

        private void keep(int most) {
            if (length <= most) return;
            System.arraycopy(kept, length - most, kept, 0, most);
            length = most;
        }

        short[] all() {
            return Arrays.copyOf(kept, length);
        }

        float[] heard() {
            float[] out = new float[length];
            for (int i = 0; i < length; i++) out[i] = kept[i] / 32768f;
            return out;
        }

        void rest(int ms) {
            resting = ms / 50;
        }
    }

    // ---------------- có đúng là gọi tên không ----------------

    /** Chữ ai cũng gọi nhau suốt ngày: lấy làm tên thì máy thưa hoài. */
    private static final Set<String> COMMON = new HashSet<>(Arrays.asList("em", "anh", "chị", "bạn", "con", "cháu", "cô", "chú", "bác", "ông", "bà", "ba", "bố", "má", "mẹ", "trời",
            "giời", "cậu", "mày", "bé", "cưng", "thầy", "ai", "em yêu", "anh yêu", "ba má", "trời đất"));
    /** "Bống" hay bị nghe ra mấy chữ này. Chỉ tính khi cả câu có đúng hai tiếng "... ơi": chẳng ai gọi nhau như vậy. Không có "đồng", "bố": "Đông ơi", "bố ơi" là gọi người khác. */
    private static final Set<String> SLURRED = new HashSet<>(Arrays.asList("tống", "đống", "đúng", "bấm", "bấu"));
    private static final int MOST_WORDS = 3;
    private static final Pattern SYLLABLE = Pattern.compile("(ngh|ng|nh|gh|gi|kh|ph|th|tr|ch|qu|[bcdghklmnpqrstvx])?([aeiouy]{1,3})(ch|ng|nh|[cmnpt])?"),
            TONES = Pattern.compile("[\u0300\u0301\u0303\u0309\u0323]"), BEFORE_NAME = Pattern.compile("à|ê|ơ|ờ|ừ|này|nè|hey|hê");

    /** Tên để gọi: tên chủ xe đặt cho Gemini, nếu bộ nghe tiếng Việt nghe ra được. */
    static String name(Context c) {
        String name = Config.geminiName(c);
        return callable(name) ? name : DEFAULT;
    }

    /** Câu phải nói, để ghi lên màn hình. */
    static String phrase(Context c) {
        return name(c) + " ơi";
    }

    /** Bộ nghe chỉ biết tiếng Việt: "Jarvis" thì mỗi lần nghe ra một kiểu. */
    static boolean callable(String name) {
        String[] words = clean(name).split(" ");
        if (words.length > MOST_WORDS || COMMON.contains(clean(name))) return false;
        for (String one : words) if (!SYLLABLE.matcher(Phrases.bare(one)).matches()) return false;
        return true;
    }

    /** Câu này có mở đầu bằng tiếng gọi không. Thà sót còn hơn nhầm. @return phần nói thêm phía sau, rỗng là chỉ gọi tên, null là không gọi */
    static String rest(String heard, String name) {
        String[] said = clean(heard).split(" "), called = clean(name).split(" ");
        int at = said.length > 1 && BEFORE_NAME.matcher(said[0]).matches() && !alike(said[0], called[0]) ? 1 : 0;
        if (said.length <= at + called.length) return null;
        String first = said[at];
        boolean slurred = said.length == at + 2 && called.length == 1 && called[0].equals(clean(DEFAULT)) && SLURRED.contains(first);
        for (String one : called) if (!alike(said[at++], one) && !slurred) return null;
        String call = TONES.matcher(Normalizer.normalize(said[at++], Normalizer.Form.NFD)).replaceAll("");
        boolean only = at == said.length;
        // "Ơi" hay bị nghe thành "ờ", "ở". Khi đó chữ đầu của tên phải đúng hẳn, nói thêm phía sau thì càng phải chắc: "vốn ở đây" không phải là gọi Bống.
        if (!Phrases.bare(call).equals("oi") && !(call.equals("o\u031b") && !slurred && (only || first.charAt(0) == called[0].charAt(0)))) return null;
        return String.join(" ", Arrays.asList(said).subList(at, said.length));
    }

    private static String clean(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]+", " ").trim();
    }

    /** Hai tiếng nghe như nhau: khỏi xét dấu, và mấy âm bộ nghe hay lẫn. "Bống" nó hay nghe ra "bốn", "vống". */
    private static boolean alike(String said, String wanted) {
        return said.equals(wanted) || sound(said).equals(sound(wanted));
    }

    private static String sound(String word) {
        String bare = Phrases.bare(word);
        Matcher m = SYLLABLE.matcher(bare);
        if (!m.matches()) return bare;
        String first = m.group(1) == null ? "" : m.group(1), last = m.group(3) == null ? "" : m.group(3);
        switch (first) {
            case "v": first = "b"; break;
            case "s": first = "x"; break;
            case "tr": first = "ch"; break;
            case "gi": case "r": first = "d"; break;
            case "k": case "q": first = "c"; break;
            case "ngh": first = "ng"; break;
            case "gh": first = "g"; break;
            default:
        }
        return first + m.group(2).replace('y', 'i') + (last.startsWith("n") ? "n" : last.equals("ch") ? "c" : last);
    }
}
