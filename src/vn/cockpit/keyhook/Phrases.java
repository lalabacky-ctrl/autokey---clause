package vn.cockpit.keyhook;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Đoán câu vừa nghe là lệnh nào.
 *
 * Bộ nhận giọng hay nghe chệch một hai âm ("mờ nhạc", "rừng nhạc", "các camera"), nên không so nguyên câu mà chấm điểm
 * giống nhau theo từng tiếng. Không đủ giống lệnh nào, hoặc giống hai lệnh ngang nhau, thì coi như không hiểu.
 */
final class Phrases {
    /** Giống từ chừng này trở lên mới nhận. */
    private static final double ENOUGH = 0.74;
    /** Lệnh đứng nhì mà sát hơn chừng này thì không chắc, thôi. */
    private static final double CLEAR = 0.04;
    /** Người nói xong, bộ nhận giọng hay thêm một hai tiếng thừa ở cuối. Mỗi tiếng thừa trừ chừng này. */
    private static final double EXTRA = 0.08;
    private static final int MAX_EXTRA = 2;

    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern NOT_WORDS = Pattern.compile("[^a-z0-9]+");
    private static final Pattern NUMBER_360 = Pattern.compile("\\b(ba tram sau muoi|ba sau khong|360 do)\\b");
    /** Tiếng đệm người ta hay nói trước lệnh. */
    private static final Pattern POLITE = Pattern.compile("^((hay|giup|giup toi|cho toi|cho minh|cho tao|lam on|nho|oi|em oi|xe oi) )+");

    /** Một lệnh: làm gì, và các cách nói. */
    static final class Command {
        final String action, title;
        final List<String[]> says = new ArrayList<>();

        Command(String action, String title, String... says) {
            this.action = action;
            this.title = title;
            for (String s : says) say(s);
        }

        Command say(String s) {
            String[] words = words(s);
            if (words.length > 0) says.add(words);
            return this;
        }
    }

    private Phrases() {
    }

    /** Các lệnh lúc nào cũng có. Lệnh mở app thì xem openApp. */
    static List<Command> builtIn() {
        List<Command> all = new ArrayList<>();
        all.add(new Command(Config.SAY_CAMERA_ON, "Mở camera 360", "mở camera", "bật camera", "xem camera", "mở camera 360",
                "bật camera 360", "camera 360", "camera"));
        all.add(new Command(Config.SAY_CAMERA_OFF, "Tắt camera 360", "tắt camera", "đóng camera", "tắt camera 360",
                "các camera", "cắt camera", "các camera 360"));
        all.add(new Command(Config.GO_HOME, "Về màn hình chính", "về màn hình chính", "màn hình chính", "về trang chủ", "trang chủ",
                "mở màn hình chính", "ra màn hình chính"));
        all.add(new Command(Config.LAST_APP, "Về app trước", "về app trước", "quay lại app trước", "về áp trước", "quay lại áp trước", "về ứng dụng trước",
                "quay lại ứng dụng trước", "app trước", "ứng dụng trước", "quay lại"));
        all.add(new Command(Config.SAY_NEXT, "Bài kế", "bài kế", "bài kế tiếp", "bài tiếp theo", "bài tiếp", "chuyển bài",
                "qua bài", "qua bài khác", "bài khác", "đổi bài"));
        all.add(new Command(Config.SAY_PREVIOUS, "Bài trước", "bài trước", "bài hát trước", "lùi bài", "quay lại bài trước"));
        all.add(new Command(Config.SAY_PAUSE, "Dừng nhạc", "dừng nhạc", "tạm dừng", "tắt nhạc", "ngừng nhạc", "dừng phát",
                "tạm dừng nhạc", "im lặng", "kim lặng"));
        all.add(new Command(Config.SAY_PLAY, "Phát nhạc", "phát nhạc", "mở nhạc", "bật nhạc", "nghe nhạc", "phát tiếp",
                "tiếp tục phát"));
        all.add(new Command(Config.SAY_LOUDER, "Tăng âm lượng", "tăng âm lượng", "tăng âm thanh", "mở lớn lên", "mở to lên",
                "to lên", "lớn lên", "cho to lên"));
        all.add(new Command(Config.SAY_QUIETER, "Giảm âm lượng", "giảm âm lượng", "giảm âm thanh", "vặn nhỏ lại", "nhỏ lại",
                "cho nhỏ lại", "mở nhỏ lại"));
        all.add(new Command(Config.NONE, "Thôi", "thôi", "hủy", "bỏ qua", "không có gì"));
        return all;
    }

    /**
     * Lệnh mở một app.
     *
     * @param names các tên gọi của app
     */
    static Command openApp(String action, String label, Collection<String> names) {
        Command c = new Command(action, "Mở " + label);
        for (String name : names) for (String verb : new String[]{"mở ", "bật ", "vào ", ""}) c.say(verb + name);
        return c;
    }

    /** Cách người ta đọc tên các app hay dùng: bộ nhận giọng ghi ra tiếng Việt chứ không ghi đúng tên. */
    static List<String> names(String packageName, String label) {
        List<String> names = new ArrayList<>();
        names.add(label);
        String p = packageName.toLowerCase(Locale.ROOT), l = String.join(" ", words(label));
        if (p.contains("youtube.music")) add(names, "youtube music", "youtube nhạc");
        else if (p.contains("youtube")) add(names, "youtube", "du túp", "diu túp");
        if (p.equals("com.google.android.apps.maps")) add(names, "google map", "google maps", "gu gồ máp", "khu của mát", "khu cù mát", "bản đồ", "bản đồ google");
        if (p.contains("vietmap") || l.contains("vietmap")) add(names, "việt map", "việt máp", "việt mát", "vietmap", "bản đồ việt map");
        if (p.contains("waze")) add(names, "waze", "quây", "uây");
        if (p.contains("spotify")) add(names, "spotify", "so ti phai", "spo ti phai", "so ti fi", "so tifi");
        if (p.contains("zalo")) add(names, "zalo", "da lô", "gia lô");
        if (p.contains("tiktok") || p.contains("musically") || p.contains("trill")) add(names, "tiktok", "tích tóc", "tóp tóp");
        if (p.contains("zing")) add(names, "zing", "zing mp3", "dinh", "zing nhạc");
        if (p.contains("chrome")) add(names, "chrome", "cờ rôm", "trình duyệt");
        if (p.contains("facebook.katana")) add(names, "facebook", "phây búc", "phây");
        if (p.contains("netflix")) add(names, "netflix", "nét phờ lích", "nét phích");
        if (p.contains("carplay") || l.contains("carplay")) add(names, "carplay", "ca lây", "car play");
        if (p.contains("anthropic.claude")) add(names, "claude", "cloud", "cờ lốt", "clốt", "cờ lau");
        if (p.contains("settings") && l.contains("cai dat")) add(names, "cài đặt");
        return names;
    }

    private static void add(List<String> names, String... more) {
        for (String s : more) names.add(s);
    }

    /**
     * App trùng tên với lệnh có sẵn (máy có app tên "Camera", "Âm nhạc") thì lệnh có sẵn được ưu tiên.
     *
     * @return lệnh giống nhất, null nếu không chắc
     */
    static Command match(String heard, List<Command> commands) {
        String[] said = words(heard);
        if (said.length == 0) return null;
        double[] scores = new double[commands.size()];
        int best = -1;
        for (int i = 0; i < scores.length; i++) {
            for (String[] phrase : commands.get(i).says) scores[i] = Math.max(scores[i], score(said, phrase));
            if (best < 0 || scores[i] > scores[best] + (opensApp(commands.get(i)) && !opensApp(commands.get(best)) ? CLEAR : 0)) best = i;
        }
        if (best < 0 || scores[best] < ENOUGH) return null;
        Command chosen = commands.get(best);
        for (int i = 0; i < scores.length; i++) {
            Command other = commands.get(i);
            if (other.action.equals(chosen.action) || opensApp(other) && !opensApp(chosen)) continue;
            if (scores[best] - scores[i] < CLEAR) return null;
        }
        return chosen;
    }

    private static boolean opensApp(Command c) {
        return c.action.startsWith(Config.APP_PREFIX);
    }

    /** Bỏ dấu, bỏ chữ hoa, tách từng tiếng. Dấu thanh là thứ bộ nhận giọng hay nghe lẫn nhất. */
    static String[] words(String s) {
        String plain = MARKS.matcher(Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)).replaceAll("")
                .replace('đ', 'd');
        plain = NOT_WORDS.matcher(plain).replaceAll(" ").trim();
        plain = NUMBER_360.matcher(plain).replaceAll("360");
        plain = plain.replace("ca me ra", "camera").replace("google maps", "google map").replace("you tube", "youtube");
        plain = POLITE.matcher(plain).replaceFirst("");
        return plain.isEmpty() ? new String[0] : plain.split(" ");
    }

    /** Giống nhau bao nhiêu phần, 1 là y hệt. Tiếng dài nặng điểm hơn tiếng ngắn. */
    static double score(String[] said, String[] phrase) {
        int extra = said.length - phrase.length;
        double best = 0;
        // Câu một tiếng ("thôi", "camera") thì phải nói đúng một tiếng đó, kẻo câu nào có tiếng ấy cũng dính.
        int spare = phrase.length < 2 ? 0 : MAX_EXTRA;
        for (int n = Math.max(1, Math.min(said.length, phrase.length - 1)); n <= said.length; n++) {
            if (said.length - n > spare) continue;
            best = Math.max(best, align(said, n, phrase) - EXTRA * (said.length - n));
        }
        return extra < -1 ? 0 : best;
    }

    /** So n tiếng đầu với câu mẫu, cho phép thừa thiếu tiếng ở giữa. */
    private static double align(String[] said, int n, String[] phrase) {
        double[][] cost = new double[n + 1][phrase.length + 1];
        double total = 0;
        for (int j = 1; j <= phrase.length; j++) {
            total += weight(phrase[j - 1]);
            cost[0][j] = total;
        }
        for (int i = 1; i <= n; i++) {
            cost[i][0] = cost[i - 1][0] + weight(said[i - 1]);
            for (int j = 1; j <= phrase.length; j++) {
                double same = cost[i - 1][j - 1] + weight(phrase[j - 1]) * apart(said[i - 1], phrase[j - 1]);
                cost[i][j] = Math.min(same, Math.min(cost[i - 1][j] + weight(said[i - 1]),
                        cost[i][j - 1] + weight(phrase[j - 1])));
            }
        }
        return 1 - cost[n][phrase.length] / total;
    }

    private static double weight(String word) {
        return 1 + Math.min(word.length(), 7) * 0.25;
    }

    /** Hai tiếng khác nhau bao nhiêu phần, 0 là đọc như nhau. */
    static double apart(String a, String b) {
        if (a.equals(b)) return 0;
        a = sound(a);
        b = sound(b);
        if (a.equals(b)) return 0.08;
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int corner = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int next = Math.min(Math.min(row[j], row[j - 1]) + 1, corner + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                corner = row[j];
                row[j] = next;
            }
        }
        return Math.min(1, 0.08 + (double) row[b.length()] / Math.max(a.length(), b.length()));
    }

    /** Gộp các âm mà bộ nhận giọng hay lẫn: c/t/ch/p cuối tiếng, n/ng/nh cuối, d/gi/r, s/x, tr/ch. */
    private static String sound(String w) {
        w = w.replaceFirst("^(gi|d|r|gh|g)(?=[aeiouy])", "d").replaceFirst("^(tr|ch)", "C").replaceFirst("^x", "s")
                .replaceFirst("^(qu|c|k|q)(?=[aeiouy])", "k").replaceFirst("^ngh", "ng").replaceFirst("^ph", "f")
                .replaceFirst("^nh", "N").replaceFirst("^ng", "G").replaceFirst("^(th|kh)", "T");
        return w.replaceFirst("(?<=[aeiouy])(ch|c|t|p)$", "T").replaceFirst("(?<=[aeiouy])(nh|ng|n)$", "N").replace('y', 'i');
    }
}
