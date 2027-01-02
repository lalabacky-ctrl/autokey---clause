package vn.cockpit.keyhook;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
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
    /** Tên app thì đủ thứ, dễ trùng với chuyện đang nói, nên đòi giống hơn. */
    private static final double ENOUGH_APP = 0.745;
    /** Lệnh đứng nhì mà sát hơn chừng này thì không chắc, thôi. */
    private static final double CLEAR = 0.04;
    /** Người nói xong, bộ nhận giọng hay thêm một hai tiếng thừa ở cuối. Mỗi tiếng thừa trừ chừng này. */
    private static final double EXTRA = 0.08;
    private static final int MAX_EXTRA = 2;
    /** Bỏ tiếng đệm mới giống thì thua câu giống nguyên văn: "kéo rèm ra" khác "kéo rèm". */
    private static final double TRIMMED = 0.05;

    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern NOT_WORDS = Pattern.compile("[^a-z0-9]+");
    private static final Pattern NUMBER_360 = Pattern.compile("\\b(ba tram sau muoi|ba sau khong|360 do)\\b");
    /** Người mình đọc "ca mê ra", "cam mơ ra", bộ nghe viết ra đủ kiểu: "cam mưa ra", "ca mer ra"... */
    private static final Pattern CAMERA = Pattern.compile("\\b(?:ca (?:me|mo|mer|mua|be|m)|cam(?:er|era)?(?: (?:me|mo|mer|mua|be|m))?|cang) (?:ra|gia|da)\\b"),
            CAMERA_360 = Pattern.compile("\\bcam(?:era)? (?:ba sau muoi|360)(?: do)?\\b");
    /** Tiếng gọi, tiếng đệm trước động từ: "mày đóng cửa sổ đi". */
    private static final String LEAD = "(?:(?:cho|may(?! lanh)|e|nay|ne|ok|xe oi|trong xe|toi|tuoi|tao|minh|em|anh) )*";
    /** Tiếng đệm người ta hay nói trước lệnh. */
    private static final Pattern POLITE = Pattern.compile("^((hay|giup|giup toi|cho toi|cho minh|cho tao|lam on|nho|oi|em oi|xe oi) )+");

    /**
     * Mỗi động từ một phe: mở, đóng, tăng, giảm. Câu nói phe này thì không bao giờ được ra lệnh phe kia:
     * nghe thì "đóng" gần "mở" hơn "tắt", "tắt gió" gần "tăng gió", lấy câu gần nhất là làm ngược ý.
     * Trừ khi có câu mẫu nói đúng như vậy: "mở nhỏ lại" là giảm.
     */
    private static int side(String verb) {
        return "|mo|bat|he|".contains("|" + verb + "|") ? 1 : "|dong|tat|".contains("|" + verb + "|") ? 2 : verb.equals("tang") ? 3 : verb.equals("giam") ? 4 : 0;
    }

    /** Một lệnh: làm gì, và các cách nói. */
    static final class Command {
        final String action, title;
        final List<String[]> says = new ArrayList<>();
        private int side;

        Command(String action, String title, String... says) {
            this.action = action;
            this.title = title;
            String verb = bare(title).split(" ")[0];
            side = verb.equals("phat") || verb.equals("lay") ? side("mo") : verb.equals("dung") ? side("tat") : side(verb);
            for (String s : says) say(s);
        }

        Command say(String s) {
            String[] words = words(s);
            if (words.length == 0) return this;
            says.add(words);
            if (side == 0) side = side(words[0]); // "Điều hòa tự động" thì phe nằm ở câu "bật điều hòa tự động"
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
        all.add(new Command(Config.SAY_CAMERA_OFF, "Tắt camera 360", "tắt camera", "đóng camera", "tắt camera 360", "đóng camera 360",
                "các camera", "cắt camera", "phát camera", "các camera 360"));
        all.add(new Command(Config.GO_HOME, "Về màn hình chính", "về màn hình chính", "màn hình chính", "về trang chủ", "trang chủ",
                "mở màn hình chính", "ra màn hình chính"));
        all.add(new Command(Config.LAST_APP, "Về app trước", "về app trước", "quay lại app trước", "quay lại app hồi nãy", "về app hồi nãy", "về áp trước", "quay lại áp trước", "về ứng dụng trước",
                "quay lại ứng dụng trước", "app trước", "ứng dụng trước", "quay lại"));
        all.add(new Command(Config.SAY_NEXT, "Bài kế", "bài kế", "mở bài kế", "mở bài tiếp theo", "mở bài khác", "bài kế tiếp", "bài tiếp theo", "bài tiếp", "chuyển bài", "qua bài khác",
                "qua bài", "qua bài khác", "bài khác", "đổi bài"));
        all.add(new Command(Config.SAY_PREVIOUS, "Bài trước", "bài trước", "bài hát trước", "lùi bài", "quay lại bài trước", "về bài trước"));
        all.add(new Command(Config.SAY_PAUSE, "Dừng nhạc", "dừng nhạc", "tạm dừng", "tắt nhạc", "ngừng nhạc", "dừng phát",
                "tạm dừng nhạc", "dừng bài hát", "ngưng nhạc", "im lặng", "kim lặng"));
        all.add(new Command(Config.SAY_PLAY, "Phát nhạc", "phát nhạc", "mở nhạc", "bật nhạc", "nghe nhạc", "phát tiếp",
                "tiếp tục phát"));
        all.add(new Command(Config.SAY_LOUDER, "Tăng âm lượng", "tăng âm lượng", "tăng âm thanh", "mở lớn lên", "mở to lên",
                "to lên", "lớn lên", "cho to lên", "vặn to lên", "vặn lớn lên", "to tiếng lên", "to nữa lên", "nhạc to lên", "nhạc lớn lên", "mở nhạc to lên", "mở nhạc lớn lên", "vặn nhạc to lên"));
        all.add(new Command(Config.SAY_QUIETER, "Giảm âm lượng", "giảm âm lượng", "giảm âm thanh", "vặn nhỏ lại", "nhỏ lại", "nhỏ xuống", "bớt tiếng lại",
                "cho nhỏ lại", "mở nhỏ lại", "nhỏ tiếng lại", "nhạc nhỏ lại", "mở nhạc nhỏ lại", "vặn nhạc nhỏ lại"));
        all.add(new Command(Config.SAY_VOICE_UP, VOICE_UP, "giọng máy to hơn"));
        all.add(new Command(Config.SAY_VOICE_DOWN, VOICE_DOWN, "giọng máy nhỏ hơn"));
        addVehicle(all);
        all.add(new Command(Config.NONE, "Thôi", "thôi", "hủy", "bỏ qua", "không có gì", "tạm biệt", "thôi không nói nữa", "không nói chuyện nữa", "nghỉ nói chuyện"));
        return all;
    }

    private static void addVehicle(List<Command> all) {
        glass(all, "cửa sổ trời", Vehicle.ROOF, "cửa sổ trời", "cửa trời", "cửa nóc", "nóc", "trần xe");
        all.add(new Command(Vehicle.tilt(), "Hé cửa sổ trời", "hé cửa sổ trời", "mở hé cửa sổ trời", "nghiêng cửa sổ trời"));
        glass(all, "rèm che nắng", Vehicle.SHADE, "rèm", "rèm che nắng", "màn che nắng", "rèm cửa sổ trời");
        glass(all, "kính lái", Vehicle.DRIVER, "kính", "cửa kính", "cửa sổ", "kính lái", "kính bên lái", "cửa kính bên lái", "kính tài");
        glass(all, "kính phụ", Vehicle.PASSENGER, "kính phụ", "kính bên phụ", "cửa kính bên phụ", "cửa sổ bên phụ", "kính ghế phụ", "kính kế phụ", "cửa kính ghế phụ", "cửa sổ ghế phụ");
        glass(all, "kính sau trái", Vehicle.REAR_LEFT, "kính sau trái", "kính sau bên trái", "kính trái phía sau", "cửa sổ sau bên trái", "cửa sổ sau trái");
        glass(all, "kính sau phải", Vehicle.REAR_RIGHT, "kính sau phải", "kính sau bên phải", "kính phải phía sau", "cửa sổ sau bên phải", "cửa sổ sau phải");
        glass(all, "hết kính", Vehicle.WINDOWS, "hết kính", "tất cả kính", "tất cả cửa kính", "hết cửa kính", "bốn kính", "cả bốn kính", "cả bốn cửa kính", "hết cửa sổ", "hết bốn cửa sổ", "bốn cửa sổ", "toàn bộ kính", "toàn bộ cửa kính", "toàn bộ cửa sổ");
        all.add(new Command(Vehicle.power(true), "Bật điều hòa", "bật điều hòa", "mở điều hòa", "bật máy lạnh", "mở máy lạnh",
                "cho máy lạnh chạy", "cái máy lạnh chạy"));
        all.add(new Command(Vehicle.power(false), "Tắt điều hòa", "tắt điều hòa", "các điều hòa", "cắt điều hòa", "tắt máy lạnh",
                "các máy lạnh", "cắt máy lạnh", "tắt quạt", "phát điều hòa", "phát máy lạnh", "xét điều hòa", "sách điều hòa"));
        all.add(new Command(Vehicle.warmer(1), "Tăng 1 độ", "tăng nhiệt độ", "tăng một độ", "tăng lên một độ", "nóng lên", "ấm lên", "lạnh quá", "lạnh", "lạnh rồi", "ấm thêm", "ấm thêm chút", "ấm hơn", "bớt lạnh", "đỡ lạnh"));
        all.add(new Command(Vehicle.warmer(-1), "Giảm 1 độ", "giảm nhiệt độ", "hạ nhiệt độ", "giảm một độ", "hạ xuống một độ", "hạ một độ", "nóng rồi", "lạnh hơn", "mát hơn", "mát thêm", "mát thêm chút nữa", "nóng quá", "nóng nực", "nóng nực quá", "nóng", "nực", "nực quá", "bớt nóng", "đỡ nóng", "tôi nắng quá"));
        all.add(new Command(Vehicle.stronger(1), "Tăng gió", "tăng gió", "gió yếu quá", "gió nhỏ quá", "tăng quạt", "gió mạnh lên", "gió to lên", "quạt mạnh lên", "bật quạt mạnh lên", "gió mạnh hơn", "quạt mạnh hơn", "bật gió mạnh lên", "mở gió lớn lên", "mở quạt lớn lên", "tăng mức gió", "tăng quạt gió", "gió lên", "tăng vọt"));
        all.add(new Command(Vehicle.stronger(-1), "Giảm gió", "giảm gió", "gió mạnh quá", "gió to quá", "giảm quạt", "gió nhỏ lại", "quạt nhỏ lại", "gió yếu lại", "quạt yếu lại", "gió nhẹ lại", "mở gió nhỏ lại", "bật quạt nhỏ lại", "giảm mức gió", "giảm quạt gió", "bớt gió", "gió xuống", "giảm so"));
        all.add(new Command(Vehicle.insideAir(true), "Lấy gió trong", "lấy gió trong", "gió trong", "bật lấy gió trong", "bật gió trong", "mở gió trong", "chuyển sang gió trong"));
        all.add(new Command(Vehicle.insideAir(false), "Lấy gió ngoài", "lấy gió ngoài", "gió ngoài", "bật gió ngoài", "mở gió ngoài", "chuyển sang gió ngoài"));
        seat(all, true, "ghế mát", "ghế mát", "phía mát", "làm mát ghế", "quạt ghế", "thổi ghế");
        seat(all, false, "sưởi ghế", "sưởi ghế", "ghế sưởi", "sưởi ấm ghế");
        all.add(new Command(Vehicle.auto(), "Điều hòa tự động", "điều hòa tự động", "bật điều hòa tự động", "để điều hòa tự động"));
    }

    private static void seat(List<Command> all, boolean cool, String title, String... names) {
        for (int area : new int[]{Vehicle.DRIVER_SEAT, Vehicle.PASSENGER_SEAT}) {
            String side = area == Vehicle.DRIVER_SEAT ? "" : " bên phụ", same = side.isEmpty() ? "" : " ghế phụ";
            Command on = new Command(Vehicle.seat(cool, area, true), "Bật " + title + side);
            Command off = new Command(Vehicle.seat(cool, area, false), "Tắt " + title + side);
            for (String name : names) {
                for (String verb : new String[]{"bật ", "mở "}) on.say(verb + name + side).say(verb + name + same).say(verb + name + (side.isEmpty() ? "" : " phụ"));
                on.say(name + side + " lên");
                off.say("tắt " + name + side).say("tắt " + name + same);
            }
            all.add(on);
            all.add(off);
        }
    }

    /** Hai lệnh mở và đóng của một tấm kính, với các tên gọi của nó. */
    private static void glass(List<Command> all, String title, int area, String... names) {
        Command open = new Command(Vehicle.glass(area, 100), "Mở " + title), close = new Command(Vehicle.glass(area, 0), "Đóng " + title);
        for (String name : names) {
            for (String verb : new String[]{"mở ", "hạ "}) open.say(verb + name);
            for (String verb : new String[]{"đóng ", "kéo "}) close.say(verb + name);
            close.say("kéo " + name + " lên").say("quay " + name + " lên");
            open.say("quay " + name + " xuống").say("kéo " + name + " xuống").say("kéo " + name + " ra");
        }
        all.add(open);
        all.add(close);
    }

    private static final Pattern DEGREES, FAN;

    static {
        String[] ones = {"", "mot", "hai", "ba", "(?:bon|tu)", "(?:lam|nham|nam)", "sau", "bay", "tam", "chin"};
        StringBuilder teens = new StringBuilder("(?<so>[123]\\d");
        for (int n = Vehicle.COOLEST; n <= Vehicle.WARMEST; n++) {
            String ten = n < 20 ? "muoi" : n < 30 ? "hai(?: muoi)?" : "ba (?:muoi|chuc)", one = ones[n % 10];
            teens.append("|(?<n").append(n).append('>').append(n == 20 ? "hai (?:muoi|chuc)" : one.isEmpty() ? ten : ten + " " + one).append(')');
        }
        // Bộ nghe hay ghi "chỉnh" thành "chỉ", "thỉnh", "trình", và "mức" sau chữ "gió" thành "mốc", "nước", "bước", "mướp".
        String set = "chinh|chi|thinh|trinh", level = "(?:m[uo][tcp]|muop|[nb]uoc)";
        String before = "(?:(?:de|dat|" + set + "|bat|mo|tang|giam|nang|cho|ha|dieu hoa|may lanh|nhiet do|len|xuong|ve|la|o|muc) )*";
        DEGREES = Pattern.compile("^" + before + teens + ") do(?: \\w+){0,2}$|^" + before + "nhiet do (?:(?:len|xuong|ve|la) )?"
                + teens.toString().replace("<so>", "<so2>").replace("<n", "<m") + ")$");
        StringBuilder levels = new StringBuilder("(?<so>[1-9]");
        for (int n = 1; n <= Vehicle.MAX_FAN; n++) levels.append("|(?<n").append(n).append('>').append(ones[n]).append(')');
        FAN = Pattern.compile("^(?!(?:tang|giam) .* mot \\w+$)(?:(?:de|dat|" + set + "|bat|mo|tang|giam|cho|len|xuong|ve|la) )*(?:muc gio|\\w+ muc|gio " + level + "|gio so|quat " + level + "|quat so|muc quat|gio|quat) "
                + "(?:(?:len|xuong|ve|la|muc|so) )*" + levels + ")(?: (?!nac|chut|ti|xiu)\\w+)?$");
    }

    /** "Tăng lên hai độ nữa", "hạ xuống ba độ". */
    private static final Pattern STEPS = Pattern.compile("^(?:(tang)|giam|ha) (?:nhiet do )?(?:(?:them|len) |(?<!^tang )(?:xuong|bot) )*(?:(hai|2)|(ba|3)|(bon|4)|(nam|lam|5)) do(?: \\w+){0,2}$");

    /** "hai mươi bốn độ", "gió mức ba": con số phải nghe đúng từng chữ, không đoán gần giống. */
    private static Command numbered(String[] said) {
        String s = String.join(" ", said);
        Matcher m = DEGREES.matcher(s);
        if (m.matches()) {
            int n = number(m, "so", "n", Vehicle.COOLEST, Vehicle.WARMEST);
            if (n == 0) n = number(m, "so2", "m", Vehicle.COOLEST, Vehicle.WARMEST);
            if (n >= Vehicle.COOLEST && n <= Vehicle.WARMEST) return new Command(Vehicle.temperature(n), "Nhiệt độ " + n + "°");
        }
        m = STEPS.matcher(s);
        if (m.matches()) {
            int n = m.group(2) != null ? 2 : m.group(3) != null ? 3 : m.group(4) != null ? 4 : 5;
            boolean up = m.group(1) != null;
            return new Command(Vehicle.warmer(up ? n : -n), (up ? "Tăng " : "Giảm ") + n + " độ");
        }
        m = FAN.matcher(s);
        if (m.matches()) {
            int n = number(m, "so", "n", 1, Vehicle.MAX_FAN);
            return new Command(Vehicle.fan(n), "Gió mức " + n);
        }
        return null;
    }

    private static int number(Matcher m, String digits, String group, int from, int to) {
        if (m.group(digits) == null) return 0;
        for (int n = from; n <= to; n++) if (m.group(group + n) != null) return n;
        return Integer.parseInt(m.group(digits));
    }

    /**
     * Lệnh mở một app.
     *
     * @param names các tên gọi của app
     */
    static Command openApp(String action, String label, Collection<String> names) {
        Command c = new Command(action, "Mở " + label);
        for (String name : names) {
            for (String verb : new String[]{"mở ", "bật ", "vào "}) c.say(verb + name);
            // Tên chệch âm chỉ có một tiếng thì phải có chữ "mở", kẻo câu nào cũng dính.
            if (name.equals(label) || words(name).length > 1) c.say(name);
        }
        return c;
    }

    /** Cách người ta đọc tên các app hay dùng: bộ nhận giọng ghi ra tiếng Việt chứ không ghi đúng tên. */
    static List<String> names(String packageName, String label) {
        List<String> names = new ArrayList<>();
        names.add(label);
        String p = packageName.toLowerCase(Locale.ROOT), l = String.join(" ", words(label));
        if (p.contains("youtube.music")) add(names, "youtube music", "youtube nhạc");
        else if (p.contains("youtube")) add(names, "youtube", "du túp", "diu túp", "luồng", "luồn");
        if (p.equals("com.google.android.apps.maps")) add(names, "google map", "google maps", "gu gồ máp", "khu của mát", "khu cù mát", "bản đồ", "bản đồ google", "chỉ đường");
        if (p.contains("vietmap") || l.contains("vietmap")) add(names, "việt map", "việt máp", "việt mát", "việt nam", "vietmap", "bản đồ việt map");
        if (p.contains("waze")) add(names, "waze", "quây", "uây");
        if (p.contains("spotify")) add(names, "spotify", "so ti phai", "spo ti phai", "so ti fi", "so tifi");
        if (p.contains("zalo")) add(names, "zalo", "da lô", "gia lô");
        if (p.contains("tiktok") || p.contains("musically") || p.contains("trill")) add(names, "tiktok", "tích tóc", "tóp tóp");
        if (p.contains("zing") && !p.contains("zalo")) add(names, "zing", "zing mp3", "dinh", "zing nhạc");
        if (p.contains("chrome")) add(names, "chrome", "cờ rôm", "trình duyệt");
        if (p.contains("facebook.katana")) add(names, "facebook", "phây búc", "phây");
        if (p.contains("netflix")) add(names, "netflix", "nét phờ lích", "nét phích");
        if (p.contains("carplay") || l.contains("carplay")) add(names, "carplay", "ca lây", "car play");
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
        Command song = song(heard);
        if (song == null) return order(heard, commands);
        Command other = order(heard, commands); // có app tên "Nhạc Của Tui" thì "mở nhạc của tui" là mở app
        return other != null && says(other, variants(words(heard))) ? other : song;
    }

    /** Than gió, loa to nhỏ. Để dò câu gần giống thì "quạt nhỏ quá" ra "quạt nhỏ lại", làm ngược ý. Bộ nghe hay ghi "nhạc" thành "nhạt", "ngạt", "quạt" thành "hoạt", "quả", "nhỏ" thành "lỏ". */
    private static final Pattern GRUMBLE = Pattern.compile("^(?:(?:sao|ma|cai|u|oi|troi|a|ua|may oi|troi oi|xe oi) )*(?:(?<gio>(?:hoi )?gio|co(?= may lanh)|quat(?: gio)?|(?:kich )?hoat|(?:hieu )?qua(?= yeu))(?: (?:may lanh|dieu hoa|trong xe))?|(?<loa>loai?|nhac|nhat|ngat|nat|tieng(?: nhac)?|am thanh|am luong)|gat|ghe|rem|kinh|xe|man hinh|chu) "
            + "(?:(?:sao|gi|ma|cu|hoi|nghe|thoi) )*(?:(?<nho>nho|lo|no|yeu|it|nhe|be)|to|lon|manh|nhieu|on)(?: (?:xiu|nhu))?(?<than>(?: (?:qua|vay|the|ghe))+)?(?: (?:di|ha|a|roi|nha|troi))*$");

    private static Command grumble(Matcher m, List<Command> commands) {
        if (m.group("than") == null || m.group().contains("tieng on ")) return null; // "gió mạnh rồi": chê hay khen? "Tiếng ồn quá": tiếng gì? Không đoán
        boolean weak = m.group("nho") != null;
        String wanted = m.group("gio") != null ? Vehicle.stronger(weak ? 1 : -1) : m.group("loa") != null ? weak ? Config.SAY_LOUDER : Config.SAY_QUIETER : null;
        for (Command c : commands) if (c.action.equals(wanted)) return c;
        return null;
    }

    private static final String VOICE_UP = "Giọng máy to hơn", VOICE_DOWN = "Giọng máy nhỏ hơn";
    /** Chê giọng máy to nhỏ: "sao giọng mày nhỏ quá", "nói to lên". Không tách riêng thì "mày nói nhỏ quá" bị hiểu là gió nhỏ quá. */
    private static final String SELF = "(?:may|em|ban|no|ai|ay ai|gemini|tro ly)", VOICED = "^(?:(?:sao|ma|cai|u|oi|troi|a|ua) )*(?:(?:giong|xong|song|soc|trong)(?: (?:noi|doc))?(?: cua)?(?: " + SELF + ")?|tieng(?: cua)? " + SELF
            + "|(?:" + SELF + " )?(?:noi|doc|tra loi)(?: chuyen)?) (?:(?:sao|gi|ma|cu|hoi|nghe) )*", TAG = "(?: (?:qua|vay|the|di|nha|nhe|nua|chut|mot chut|xiu|mot xiu|ti|mot ti|duoc khong|ha|a|roi|coi|dum|giup))*$";
    private static final Pattern TOO_QUIET = Pattern.compile(VOICED + "(?:nho (?:qua|xiu|the|vay|ghe)|be qua|cho len|(?:to|lon)(?: tieng)? (?:len|hon|them))" + TAG + "|^tang(?: am luong)? giong(?: (?:noi|doc))?(?: cua)?(?: " + SELF + ")?(?: len)?" + TAG),
            TOO_LOUD = Pattern.compile("^(?:may|em|gemini) nho (?:tieng )?(?:lai|xuong)" + TAG + "|" + VOICED + "(?:(?:to|lon|tao)(?: tieng)? (?:qua|the|vay|ghe)|(?:nho )+(?:tieng )?(?:lai|thoi|xuong|hon|bot))" + TAG + "|^giam(?: am luong)? giong(?: (?:noi|doc))?(?: cua)?(?: " + SELF + ")?(?: (?:xuong|lai))?" + TAG);

    /**
     * "Mày đừng bật điều hòa", "nóng quá nhưng đừng hạ kính", "nhà tao mới mở điều hòa", "tắt nhạc chưa": có tên lệnh ở trong mà không phải là ra lệnh.
     * Chữ cấm đứng đâu trước động từ cũng tính. Xét theo dấu, kẻo lộn "đừng" với "dừng", "đúng".
     */
    private static final Pattern NOT_ASKED = Pattern.compile("(?:^| )(?:đừng|chớ|khoan|khỏi|cấm|không|vừa|mới|lỡ|lỡ tay|đã)(?: (?:có|mà|đã|nên|cần|phải|được|muốn|cho|là|thèm|tự|đừng))* "
            + "(?:mở|bật|đóng|tắt|hạ|kéo|hé|tăng|giảm|chỉnh|để|lấy|nghiêng|quay|khép|vào|xem|phát|nghe|dừng|ngừng|chuyển|vặn|qua|về)(?= |$)|(?: làm gì| làm chi| hồi nào| chưa| hả)(?: vậy| ta)?$"),
            NO_MUSIC = Pattern.compile("(?:^|.* )đừng (?:có )?(?:mở|bật|phát) (?:nhạc|bài)(?: nữa| đi| nha)*");

    private static Command order(String heard, List<Command> commands) {
        String[] said = words(heard);
        if (said.length == 0) return null;
        String all = String.join(" ", said);
        Matcher grumbles = GRUMBLE.matcher(all);
        if (grumbles.matches()) return grumble(grumbles, commands);
        if (TOO_QUIET.matcher(all).find()) return new Command(Config.SAY_VOICE_UP, VOICE_UP);
        if (TOO_LOUD.matcher(all).find()) return new Command(Config.SAY_VOICE_DOWN, VOICE_DOWN);
        String raw = heard.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        if (NO_MUSIC.matcher(raw).matches()) return new Command(Config.SAY_PAUSE, "Dừng nhạc");
        if (NOT_ASKED.matcher(raw).find()) return null;
        said = AFTER_VERB.matcher(String.join(" ", said)).replaceAll("$1 ").split(" "); // "mở cái cửa sổ trời ra"
        for (int i = 0; i < EXACT.length; i++) if (EXACT[i].matcher(String.join(" ", said)).matches()) said = words(MEANS[i][1]);
        Matcher cam = CAM.matcher(String.join(" ", said));
        if (cam.matches()) said = words(cam.group(1) + " camera");
        Matcher turned = TURNED.matcher(String.join(" ", said)); // "điều hòa tắt đi"
        if (turned.matches()) said = words((turned.group(1).equals("tat") ? "tắt" : "bật") + " điều hòa");
        String seat = seat(heard, String.join(" ", said));
        if (seat != null) said = words(seat);
        Command number = numbered(said);
        String plain = String.join(" ", said);
        // "Bật máy lạnh hai mươi bốn độ" là hai việc: chỉ để độ thì máy lạnh đang tắt vẫn tắt.
        if (number != null && !number.action.contains(Vehicle.fan(1).split("=")[0]) && AC_ON.matcher(plain).find())
            return new Command(Vehicle.together(Arrays.asList(Vehicle.power(true), number.action)), join(Arrays.asList("Bật điều hòa", number.title)));
        if (number != null) return number;
        if (BROKEN.matcher(plain).find()) return null;
        if (OTHER_PARTS.matcher(plain).find()) return null;
        Command several = several(THEN.split(plain), commands);
        if (several == null && (VERB.matcher(said[0]).matches() || plain.contains(" gio muc "))) several = several(NEXT_VERB.split(plain), commands);
        if (several != null) return several;
        String first = THEN.split(plain)[0];
        // Hai việc mà chỉ nghe ra một: thà hỏi lại còn hơn làm nửa vời. "Mưa rồi, đóng cửa sổ" thì chỉ có một việc.
        if (first.length() < plain.length() && first.split(" ").length > 2) return null;
        Command found = one(said, plain, commands);
        // "Tắt máy lạnh đi lạnh quá": lý do đứng sau.
        Matcher why = REASON_LAST.matcher(plain);
        if (why.matches()) {
            Command order = match(why.group(1), commands);
            if (order != null) return order;
        }
        // "Nóng quá, bật điều hòa đi": người ta hay nói lý do trước.
        // Chỉ một tiếng lạ đứng trước thì có thể là "đừng", "khoan" nghe chệch, không đoán.
        for (int i = said[0].equals("thoi") ? 1 : 2; found == null && i < said.length && i <= MOST_REASON; i++) {
            if (!VERB.matcher(said[i]).matches()) continue;
            String[] rest = Arrays.copyOfRange(said, i, said.length);
            Command order = numbered(rest);
            if (order == null) order = one(rest, String.join(" ", rest), commands);
            if (order != null && order.action.startsWith(Vehicle.PREFIX) && forVehicle(plain, order.action)) return order;
        }
        return found;
    }

    private static final Pattern CALL = Pattern.compile("^(?:\\S+ ){1,3}?ơi (?:à |này |nè )?(?=\\S)"), CALL_NOISE = Pattern.compile("ơi|à|nha|nhé|này|nè"),
            CALL_AFTER = Pattern.compile("(?<=\\S) (?!trời )\\S+ ơi$");

    /**
     * "Bống ơi bật điều hòa đi Bống" thành "bật điều hòa đi": bỏ tiếng gọi, còn lại để dò lệnh.
     * Tên hay bị nghe chệch, "Bống ơi" ra "bốn ơi", nên đứng trước chữ "ơi" là gì cũng bỏ, trừ khi có chữ cấm. Không có chữ "ơi" thì phải đúng tên, khỏi xét dấu.
     */
    static String uncalled(String heard, String name) {
        String s = heard.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}°%]+", " ").trim();
        Matcher call = CALL.matcher(s);
        if (call.find() && !FORBIDS.matcher(bare(call.group())).find()) s = s.substring(call.end());
        call = CALL_AFTER.matcher(s);
        if (call.find() && !FORBIDS.matcher(bare(call.group())).find()) s = s.substring(0, call.start());
        if (name.isEmpty()) return s;
        String[] called = bare(name).split(" ");
        List<String> said = Arrays.asList(s.split(" "));
        if (said.size() > called.length && named(said.subList(0, called.length), called)) said = said.subList(called.length, said.size());
        while (said.size() > 1 && CALL_NOISE.matcher(said.get(0)).matches()) said = said.subList(1, said.size());
        int end = said.size();
        while (end > 1 && CALL_NOISE.matcher(said.get(end - 1)).matches()) end--;
        if (end > called.length && named(said.subList(end - called.length, end), called)) said = said.subList(0, end - called.length);
        String left = String.join(" ", said);
        return CALL_NOISE.matcher(left).matches() ? s : left; // chỉ gọi tên thôi, không nói gì thêm
    }

    private static boolean named(List<String> said, String[] name) {
        for (int i = 0; i < name.length; i++) if (!bare(said.get(i)).equals(name[i])) return false;
        return true;
    }

    private static final Pattern AC_ON = Pattern.compile("^(?:\\w+ ){0,2}(?:bat|mo) (?:cai )?(?:dieu hoa|may lanh)\\b"),
            BROKEN = Pattern.compile("\\b(?:hu|hong|ket|rach) (?:roi|mat|qua)\\b|\\bkeu .*\\bkia$");
    /**
     * Câu ngắn mà sai một tiếng là ra chuyện khác ("tắt gió" với "tắt đi", "rét quá" với "mệt quá"), hoặc nghĩa ngược với câu mẫu gần nó nhất
     * ("lạnh thêm" với "lạnh quá"): phải đúng từng chữ mới nhận, không so gần giống.
     */
    private static final String[][] MEANS = {{"len (?:cua )?kinh", "đóng kính"}, {"ret(?: the| ghe)?", "lạnh quá"},
            {"tat (?:quat )?gio", "tắt điều hòa"}, {"(?:mo|bat) (?:quat gio|quat|gio)", "bật điều hòa"}, {"tat (?:tieng|loa|am luong|am thanh)", "tắt nhạc"},
            {"(?:lanh them|them lanh|tang (?:them |do |muc )?lanh)", "lạnh hơn"}, {"giam (?:bot |do |muc )?lanh", "bớt lạnh"},
            {"tang do", "tăng nhiệt độ"}, {"(?:giam|ha) do", "giảm nhiệt độ"},
            {"(?:thoi )?(?:im|tiem|tien) di|(?:thoi|phoi) khoi|thoi (?:duoc|du) roi|(?:noi )?du roi|(?:de|cho) (?:tao|toi|tui|minh|anh|chi|em) yen", "thôi"}}; // "im đi" nghe ra "tiêm đi", "thôi khỏi" nghe ra "phơi khỏi"
    private static final Pattern[] EXACT = new Pattern[MEANS.length];

    static {
        for (int i = 0; i < EXACT.length; i++)
            EXACT[i] = Pattern.compile(LEAD + "(?:" + MEANS[i][0] + ")(?: (?:di|lai|len|xuong|coi|nha|nhe|giup|gium|luon|lien|het|qua|roi|nhi|mot|chut|ti|xiu|nua))*");
    }

    private static final Pattern AFTER_VERB = Pattern.compile("\\b(mo|bat|xem|tat|dong|ha|keo|tang|giam) cai (?!dat\\b)(?=\\w)");
    private static final Pattern REASON_LAST = Pattern.compile("((?:bat|tat|mo|dong|ha|keo|giam|tang|lay) .*\\S)(?: di| nha| len| lai)? (?:nong|lanh|on|bui|nang|gio|mua|buon|chan|met) (?:qua|roi)(?: di)?");
    private static final Pattern CAM = Pattern.compile("(mo|bat|xem|tat|dong) cam(?: (?:di|len|lai|coi|nha|nhe))?");
    private static final Pattern TURNED = Pattern.compile("(?:cai )?(?:dieu hoa|may lanh) (bat|tat|mo)(?: (?:di|len|lai|coi|nha|nhe|giup|gium))*");
    private static final Pattern VERB = Pattern.compile("bat|tat|mo|dong|ha|keo|giam|tang|he|lay|de|chinh");
    private static final String SEAT = "(?:^| )(?:ghế(?: (?!mát)\\S+){0,2} X (?:quá|ghê|rồi|thế|dữ|teo|cóng|buốt|ngắt|tanh|ran|rát|hổi)|(?:mông|đít)(?: \\S+){0,2} X|X (?:cả |hết )?(?:mông|đít))(?: |$)";
    private static final Pattern SEAT_COLD = Pattern.compile(SEAT.replace("X", "lạnh")), SEAT_HOT = Pattern.compile(SEAT.replace("X", "nóng"));

    /** "Ghế lạnh quá", "nóng mông quá": than cái ghế chứ không phải than cả xe. Phải có dấu: "mong trời lạnh" là chuyện khác. */
    private static String seat(String heard, String plain) {
        if (NOT_ORDER.matcher(plain).find()) return null;
        for (String word : plain.split(" ")) if (VERB.matcher(word).matches()) return null; // nói rõ muốn gì rồi
        String s = heard.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        String order = SEAT_COLD.matcher(s).find() ? "bật sưởi ghế" : SEAT_HOT.matcher(s).find() ? "bật ghế mát" : null;
        return order == null ? null : order + (s.contains("phụ") ? " bên phụ" : "");
    }

    private static final int MOST_REASON = 4;

    /** Những thứ của xe mà app không điều khiển: nghe ra mấy chữ này thì đừng đoán sang việc khác. */
    private static final Pattern OTHER_PARTS = Pattern.compile("\\b(?:den|xi nhan|gat nuoc|gat mua|coi xe|cop|may xe|cua xe|cua sau|dong co|chuong|mo mat|giam can|giam sat|lam gi|tai sao|the nao)\\b");
    private static final Pattern THEN = Pattern.compile(" (?:roi|va|xong|sau do|dong thoi)(?: (?:roi|thi))? ");
    /** Nói liền một mạch: "đóng hết kính bật điều hòa rồi để hai mươi bốn độ". */
    private static final Pattern NEXT_VERB = Pattern.compile(" (?:(?:roi|va|xong) )?(?=(?:bat|tat|mo|dong|de|ha|gio muc|quat muc) )");
    private static final int MOST = 3;

    /** "Đóng cửa sổ rồi bật điều hòa". Chỉ cho việc của xe, và phải hiểu hết từng việc mới làm. */
    private static Command several(String[] parts, List<Command> commands) {
        if (parts.length < 2 || parts.length > MOST) return null;
        List<String> actions = new ArrayList<>(), titles = new ArrayList<>();
        for (String part : parts) {
            String[] said = part.trim().split(" ");
            Command c = numbered(said);
            if (c == null) c = one(said, part.trim(), commands);
            if (c == null || !c.action.startsWith(Vehicle.PREFIX)) return null;
            if (actions.contains(c.action)) continue; // "lạnh rồi, tăng một độ" là một việc
            actions.add(c.action);
            titles.add(c.title);
        }
        if (actions.size() == 1) return new Command(actions.get(0), titles.get(0));
        return new Command(Vehicle.together(actions), join(titles));
    }

    /** "Đóng hết kính, bật điều hòa": nhiều việc thì đọc như một câu. */
    private static String join(List<String> titles) {
        StringBuilder all = new StringBuilder(titles.get(0));
        for (String t : titles.subList(1, titles.size())) all.append(", ").append(t.substring(0, 1).toLowerCase(Locale.ROOT)).append(t.substring(1));
        return all.toString();
    }

    private static final Pattern UP = Pattern.compile("\\b(?:to|lon) (?:len|hon)\\b"), DOWN = Pattern.compile("\\bnho (?:lai|xuong|hon)\\b");
    private static final Pattern LOUD = Pattern.compile("\\b(?:lon len|to|am|tieng|nhac)\\b");

    /** "Đóng máy lạnh" là tắt, "tắt cửa sổ trời" là đóng. */
    private static final Pattern OTHER_VERB = Pattern.compile(LEAD + "(dong|tat|mo|bat)( (?:dieu hoa|may lanh|ghe|suoi|lam mat|camera|cua|kinh|rem|man che|noc|tran)\\b.*)");
    /** Đổi động từ rồi mới khớp thì phần còn lại phải gần như đúng y. */
    private static final double SURE = 0.9;

    private static Command one(String[] said, String plain, List<Command> commands) {
        Command found = one(said, plain, commands, 0);
        Matcher m = OTHER_VERB.matcher(plain);
        if (found != null || !m.matches()) return found;
        String verb = m.group(1), other = (verb.equals("dong") ? "tat" : verb.equals("tat") ? "dong" : verb.equals("mo") ? "bat" : "mo") + m.group(2);
        return one(other.split(" "), other, commands, SURE);
    }

    private static Command one(String[] said, String plain, List<Command> commands, double least) {
        Command found = partial(plain, commands, least);
        if (found == null) found = closest(said, commands, least);
        if (found != null && found.action.startsWith(Vehicle.PREFIX) && !forVehicle(plain, found.action)) return null;
        // "Tắt điện thoại đi" mà máy có app Điện thoại, "đóng camera gì đó": không phải là mở.
        if (found != null && (found.action.startsWith(Config.APP_PREFIX) || Config.SAY_CAMERA_ON.equals(found.action)) && NOT_OPEN.matcher(plain).find()) return null;
        // "Mở nhạc to lên luôn đi": nhiều tiếng đệm quá thì "mở nhạc" lại giống hơn.
        if (found != null && Config.SAY_PLAY.equals(found.action)) {
            String wanted = UP.matcher(plain).find() ? Config.SAY_LOUDER : DOWN.matcher(plain).find() ? Config.SAY_QUIETER : found.action;
            for (Command c : commands) if (c.action.equals(wanted)) found = c;
        }
        // "Mở lo lên" suýt giống "mở to lên".
        if (found != null && Config.SAY_LOUDER.equals(found.action) && !LOUD.matcher(plain).find()) return null;
        return found;
    }

    /** Câu cấm, câu hỏi, và những thứ của xe mà app không đụng tới. "Đừng mở" mà nghe thành "mở" thì nguy hiểm. */
    private static final Pattern NOT_OPEN = Pattern.compile("^(?:tat|dong|khong|dung|giam|tang|ha) |\\btat\\b");
    private static final Pattern NOT_ORDER = Pattern.compile("^(?:vua|vua moi|dung|khong|khoan|chua|ai|sao|dau|co nen|dang|ngoai troi|hom qua|hom kia|hoi nay|luc nay) "
            + "|\\b(?:dung|duoc)(?: co)? (?:mo|dong|bat|tat|ha|keo|he|tang|giam)\\b" // "đừng" hay bị nghe ra "đúng", "được"
            + "|\\b(?:toc do|tang toc|giam ga|dap ga|phanh|thang|cop|cua xe|cua nha|mat kinh|deo kinh|khong|chua|vay|troi sao|hu roi|hong roi)\\b");
    private static final Pattern GLASS_VERB = Pattern.compile("\\b(?:mo|dong|ha|he|keo|quay|len|xuong|nang|ngua|nghieng|cup|khep)\\b");
    private static final String[] GLASS_WORDS = {"kinh", "so", "noc", "tran", "rem", "xem", "man", "troi"};

    private static boolean forVehicle(String plain, String action) {
        if (NOT_ORDER.matcher(plain).find()) return false;
        // "Tăng ... xuống", "giảm ... lên" là nghe nhầm một đầu, không biết đầu nào.
        if (Vehicle.raises(action) && plain.contains(" xuong") || Vehicle.lowers(action) && plain.contains(" len")) return false;
        if (!Vehicle.movesGlass(action)) return true;
        if (!GLASS_VERB.matcher(plain).find() && !(action.equals(Vehicle.tilt()) && plain.matches("(?:het|the) .*"))) return false; // "nó kính bên phụ lại": đóng hay mở? Không đoán
        // "Mở cửa ra", "đóng cửa lại" là cửa nào cũng được: phải nghe ra kính, cửa sổ, nóc hay rèm.
        for (String word : plain.split(" ")) for (String glass : GLASS_WORDS) if (apart(word, glass) <= (glass.equals("noc") ? 0.1 : 0.42)) return true;
        return false;
    }

    private static final Pattern HALF = Pattern.compile("\\b(?:mot )?nua\\b"),
            BIT = Pattern.compile("\\b(?:mot |chut )?(?:chut|ti|xiu|it)(?: xiu| ti| thoi)?\\b"), AJAR = Pattern.compile("^(?:mo )?he\\b"),
            PERCENT = Pattern.compile("\\b(?:(\\d{1,3})|(?:(hai|ba|bon|nam|sau|bay|tam|chin) )?(?:muoi|chuc)) phan tram\\b");
    private static final int A_BIT = 15;

    /** Mở một nửa, mở hé, mở ba mươi phần trăm. @return null nếu câu không nói mở bao nhiêu */
    private static Command partial(String plain, List<Command> commands, double least) {
        int percent;
        String rest;
        Matcher m = PERCENT.matcher(plain);
        if (m.find()) {
            List<String> tens = Arrays.asList("muoi", "hai", "ba", "bon", "nam", "sau", "bay", "tam", "chin");
            percent = m.group(1) != null ? Integer.parseInt(m.group(1)) : m.group(2) == null ? 10 : 10 + 10 * tens.indexOf(m.group(2));
            rest = m.replaceFirst("");
        } else if ((m = HALF.matcher(plain)).find()) {
            percent = 50;
            rest = m.replaceFirst("");
        } else if ((m = AJAR.matcher(plain)).find()) {
            percent = A_BIT;
            rest = BIT.matcher(m.replaceFirst("mo")).replaceFirst("");
        } else if ((m = BIT.matcher(plain)).find()) {
            percent = A_BIT;
            rest = m.replaceFirst("");
        } else return null;
        rest = rest.replaceAll(" +", " ").trim();
        if (rest.isEmpty() || percent > 100) return null;
        Command whole = closest(rest.split(" "), commands, least);
        if (whole == null || !Vehicle.opensGlass(whole.action)) return null;
        if (AJAR.matcher(plain).find() && whole.action.equals(Vehicle.glass(Vehicle.ROOF, 100))) return new Command(Vehicle.tilt(), "Hé cửa sổ trời");
        return new Command(Vehicle.partly(whole.action, percent), whole.title + " " + percent + "%");
    }

    private static final Pattern FAVOUR = Pattern.compile(" (?:cho (?:toi|tao|minh|em|anh|chi)(?= cai)|(?:giup|gium|ho)(?: (?:toi|minh|tao|em|anh|chi))?|(?:dum|dung|tum) (?:toi|minh|tao|em))?(?: cai)?(?= |$)"),
            BEFORE = Pattern.compile("^" + LEAD),
            AFTER = Pattern.compile("(?: (?:di|em|nha|nhe|voi|len|xuong|lai|ra|vao|mot chut|mot ti|mot xiu|mot it|mot nac|mot muc|chut|chut nua|ti|ti nua|nua|them|thoi|coi|ghe|the|the nhi|nhi|cho thoang|cho mat|cho toi|cho minh|a|cai|luon|muon chet|teo|qua troi|on qua|nghe|cho do buon))+$");

    /** Câu nghe được, và câu đó bỏ dần tiếng đệm: "cho mát hơn một chút đi", "mát hơn một chút đi", "mát hơn". */
    private static List<String[]> variants(String[] said) {
        List<String[]> all = new ArrayList<>();
        all.add(said);
        String s = String.join(" ", said);
        for (Pattern p : new Pattern[]{FAVOUR, BEFORE, AFTER}) {
            String less = p.matcher(s).replaceAll("");
            if (less.isEmpty() || less.equals(s)) continue;
            all.add((s = less).split(" "));
        }
        return all;
    }

    private static Command closest(String[] said, List<Command> commands, double least) {
        List<String[]> variants = variants(said);
        String verb = BEFORE.matcher(String.join(" ", said)).replaceFirst("").split(" ")[0]; // "mày đóng máy lạnh đi" thì tiếng thứ hai mới là động từ
        int side = side(verb);
        double[] scores = new double[commands.size()], raw = new double[commands.size()];
        int best = -1;
        for (int i = 0; i < scores.length; i++) {
            boolean against = side != 0 && commands.get(i).side != 0 && side != commands.get(i).side;
            for (String[] phrase : commands.get(i).says) for (String[] v : variants) {
                if (against && !phrase[0].equals(verb)) continue;
                double like = score(v, phrase);
                raw[i] = Math.max(raw[i], like);
                scores[i] = Math.max(scores[i], like - (v == said ? 0 : TRIMMED));
            }
            if (best < 0 || scores[i] > scores[best] + (opensApp(commands.get(i)) && !opensApp(commands.get(best)) ? CLEAR : 0)) best = i;
        }
        if (best < 0 || raw[best] < Math.max(least, opensApp(commands.get(best)) ? ENOUGH_APP : ENOUGH)) return null;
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

    // ---------------- nghe tới đâu hiểu tới đó ----------------

    /** Câu đã trọn, không nối thêm được gì: im chừng này là làm. Trọn rồi mà còn nối được thì chờ thêm chút. */
    private static final int CLOSED_MS = 350, COMPLETE_MS = 650, HANGING_MS = 1_400;
    /** Việc của xe thì hay nói nối: "mở cửa sổ trời" rồi "một nửa", "bật điều hòa" rồi "hai mươi bốn độ". Có chữ "đi", "nha" ở cuối là hết câu. */
    private static final Pattern GOES_ON = Pattern.compile("^(?:mo|ha|he|bat|tang|giam|chinh|de|nong|lanh|keo|dong)\\b"), ENDS = Pattern.compile(" (?:di|nha|nhe|gium|giup|voi|cai|luon)$");

    private static final Pattern HANGS = Pattern.compile("(?:^| )(?:mở|bật|tắt|đóng|hạ|tăng|giảm|chỉnh|để|lấy|kéo|và|rồi|với|của|cho|là|thì|mà|nhưng|vì|nếu|tại|ở|từ|tới|đến|cái|bài|nghe bài|các|những|một|ờ|à thì|kiểu|như)$"),
            WHOLE = Pattern.compile("(?:^| )(?:thôi|xong|được|đủ|hết|nóng|lạnh|đúng|biết|hiểu|mưa|nắng|ngộp|ồn|trễ|tới|đến|ok|quá|lắm) rồi$|(?:^| )tắt$");

    /** Câu còn lửng, như "mở", "bật điều hòa rồi": người ta đang nghĩ, chờ thêm. */
    static boolean hangs(String heard) {
        String s = heard.toLowerCase(Locale.ROOT).trim();
        return HANGS.matcher(s).find() && !WHOLE.matcher(s).find();
    }

    /** "Khoan đã" hay bị nghe ra "khoan đặn". Lời bảo máy thôi đọc. Câu máy đang đọc có chữ đó thì là tiếng loa vọng lại, không tính. */
    private static final Pattern CUT = Pattern.compile("(?:^| )(thôi thôi|thôi đi|thôi được rồi|thôi khỏi|dừng lại|ngừng lại|khoan đ\\p{L}+|khoan khoan|im đi|đủ rồi|nghe nè|thôi|dừng|khoan)(?= |$)");

    /** @param reading mấy câu máy đang đọc @param name tên đã đặt cho Gemini @return lời bảo thôi, rỗng là không có */
    static String cuts(String heard, String reading, String name) {
        String s = heard.toLowerCase(Locale.ROOT), read = reading.toLowerCase(Locale.ROOT);
        for (Matcher m = CUT.matcher(s); m.find(); ) if (!read.contains(m.group(1).split(" ")[0])) return m.group(1);
        String call = name.toLowerCase(Locale.ROOT) + " ơi";
        return !name.isEmpty() && (" " + s + " ").contains(" " + call + " ") && !read.contains(call) ? call : "";
    }

    /** Đang nghe dở mà câu đã trọn một lệnh. @return im bao lâu (ms) thì coi là nói xong, 0 là chưa biết */
    static int pause(String heard, Command c, List<Command> commands) {
        String[] said = words(heard);
        if (said.length > 0 && hangs(heard)) return HANGING_MS;
        if (c == null || said.length == 0) return 0;
        List<String[]> ways = variants(said);
        String plain = String.join(" ", said), core = String.join(" ", ways.get(ways.size() - 1));
        boolean exact = numbered(said) != null || says(c, ways);
        String whole = unmeasured(plain);
        if (!exact && !whole.equals(plain) && Vehicle.movesGlass(c.action)) // "hạ kính một nửa": nói tới đó là hết ý
            for (Command other : commands) if (Vehicle.opensGlass(other.action) && says(other, variants(whole.split(" ")))) return CLOSED_MS;
        if (!exact) return 0;
        if (ENDS.matcher(plain).find()) return CLOSED_MS;
        if (c.action.startsWith(Vehicle.PREFIX) && GOES_ON.matcher(core).find()) return COMPLETE_MS;
        for (Command other : commands) {
            if (other.action.equals(c.action)) continue;
            for (String[] phrase : other.says) if (String.join(" ", phrase).startsWith(core + " ")) return COMPLETE_MS;
        }
        return CLOSED_MS;
    }

    private static boolean says(Command c, List<String[]> ways) {
        for (String[] phrase : c.says) for (String[] way : ways) if (Arrays.equals(way, phrase)) return true;
        return false;
    }

    /** "Mở kính lái một nửa" bỏ phần nói mở bao nhiêu, còn "mở kính lái". */
    private static String unmeasured(String plain) {
        for (Pattern p : new Pattern[]{PERCENT, HALF}) if (p.matcher(plain).find()) return p.matcher(plain).replaceFirst("").replaceAll(" +", " ").trim();
        String less = AJAR.matcher(plain).replaceFirst("mo");
        return BIT.matcher(less).replaceFirst("").replaceAll(" +", " ").trim();
    }

    // ---------------- trả lời câu máy hỏi ----------------

    static final int YES = 1, NO = -1, UNCLEAR = 0;
    /** Gật thì cả câu phải đúng kiểu này. "Ừ", "được" một mình thì không tính: tiếng ồn hay nghe ra "ừ", mà "đừng" lại hay nghe ra "được". */
    private static final String LEADS = "(?:(?:u|uh|um|o|a|da|vang|co|roi|duoc roi|ok|oke|okay|o ke|toi|tao|minh|anh|em|tu|xe oi|em oi) )*",
            NODS = LEADS + "(?:(?:dong y|ok|oke|okay|o ke)(?: (?:di|nha|nhe|luon|roi|do|a|em))*|(?:VERB)(?: \\S+){0,5}? (?:di|luon|dum|gium|giup)(?: (?:nha|nhe|em|cai|toi|tao))*)";
    /** Có dấu mới phân biệt được: "đúng" với "đừng". */
    private static final Pattern SHAKE = Pattern.compile("(?:^| )(?:không|đừng|dừng|khoan|chưa|cấm|khỏi|hủy|huỷ|huy|thôi|bỏ|để yên)(?: |$)"), RELUCTANT = Pattern.compile("^thoi ");

    /**
     * Người lái trả lời câu máy vừa hỏi. Nghe lại y câu hỏi thì chưa phải là gật: có khi là tiếng loa vọng vào micro.
     *
     * @param asked câu máy đọc to, như "Mở cửa sổ trời nha?"
     */
    static int reply(String heard, String asked) {
        String raw = heard.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim(), plain = bare(raw);
        String[] question = NOT_WORDS.matcher(bare(asked)).replaceAll(" ").trim().split(" ");
        for (int from = 0; from < question.length; from++) { // "trời nha đồng ý": khúc đầu là đuôi câu hỏi còn vang
            String tail = String.join(" ", Arrays.copyOfRange(question, from, question.length));
            if (!(plain + " ").startsWith(tail + " ")) continue;
            plain = plain.substring(tail.length()).trim();
            break;
        }
        boolean shuts = bare(asked).contains("dong ");
        String verbs = shuts ? "dong|khep|lam" : bare(asked).startsWith("he ") ? "he|mo|lam" : bare(asked).startsWith("mo ") ? "mo|ha|lam" : "lam";
        Pattern nods = Pattern.compile(NODS.replace("VERB", verbs) + (shuts ? "|" + LEADS + "dong ti" : "")); // "đóng đi" hay nghe ra "đóng ti"
        if (SHAKE.matcher(raw).find()) return RELUCTANT.matcher(plain).find() && nods.matcher(plain.substring(5)).matches() ? UNCLEAR : NO; // "thôi mở đi" là đừng mở hay cứ mở?
        if (nods.matcher(plain).matches()) return YES;
        return plain.matches(shuts ? "(?:de )?mo(?: (?:ra|di|san|luon|vay))*" : "dong(?: (?:lai|di|vao|luon))*") ? NO : UNCLEAR;
    }

    // ---------------- lệnh do Gemini chọn ----------------

    /** Soát trên tên đã bỏ dấu: lâu lâu Gemini viết "Tat dieu hoa", "Tăng 1 degree", "Tăng độ". */
    private static final Pattern TITLE_DEGREES = Pattern.compile("nhiet do (\\d{2})(?:°| do)?"), TITLE_FAN = Pattern.compile("gio muc (\\d{1,2})"),
            TITLE_BY = Pattern.compile("(tang|giam) (?:([1-9]) ?[^\\s\\d]{1,8}|(?:nhiet )?do)"),
            TITLE_PART = Pattern.compile("(mo .+) (\\d{1,2})%"), TITLE_APP = Pattern.compile("mo app (.+)");
    /** Câu có ý cấm: "đừng mở cửa sổ trời". Gemini có hiểu ngược thì cũng không được động tới kính. */
    private static final Pattern FORBIDS = Pattern.compile("\\b(?:dung|khong|khoan|chua|cam|thoi)\\b");

    /** Danh sách tên lệnh cho Gemini chọn, mỗi dòng một lệnh. */
    static String titles() {
        StringBuilder all = new StringBuilder();
        for (Command c : builtIn()) if (!Config.NONE.equals(c.action)) all.append(c.title).append('\n');
        return all + "Nhiệt độ N° (N từ " + Vehicle.COOLEST + " tới " + Vehicle.WARMEST + ", ví dụ: Nhiệt độ 24°)\n"
                + "Tăng N độ, Giảm N độ (N từ 1 tới 9, ví dụ: Giảm 2 độ)\n"
                + "Gió mức N (N từ 1 tới " + Vehicle.MAX_FAN + ", ví dụ: Gió mức 3)\n"
                + "Thêm N% sau lệnh mở kính, cửa sổ trời, rèm để chỉ mở một phần (ví dụ: Mở kính lái 50%)\n"
                + "Phát T trên YouTube (T là tên bài hát, ca sĩ, thể loại nhạc hay video muốn nghe, sửa lại cho đúng tên thật, ví dụ: Phát Lạc Trôi Sơn Tùng M-TP trên YouTube. Đòi mở bài gì, nhạc gì, nghe ai hát thì chỉ dùng một lệnh này. Đòi mở nhạc mà không nói nhạc gì thì dùng Phát nhạc)\n"
                + "Mở app T (T là tên app người nói nhắc tới, ví dụ: Mở app YouTube)\n";
    }

    /** Soát lại những gì Gemini chọn. @return null nếu có cái nào lạ: làm nửa vời thì thà không làm */
    static Command chosen(String heard, List<String> titles, List<Command> commands) {
        if (titles.isEmpty() || titles.size() > MOST) return null;
        List<Command> picked = new ArrayList<>();
        List<String> actions = new ArrayList<>(), names = new ArrayList<>();
        boolean forbids = FORBIDS.matcher(bare(heard)).find();
        for (String title : titles) {
            Command c = titled(title, commands);
            if (c != null && Config.NONE.equals(c.action) && titles.size() > 1) continue; // "thôi tắt nhạc đi": việc kia mới đáng kể
            if (c == null || forbids && c.action.startsWith(Vehicle.PREFIX) && Vehicle.needsConfirm(c.action)) return null;
            if (actions.contains(c.action)) continue;
            picked.add(c);
            actions.add(c.action);
            names.add(c.title);
        }
        if (picked.isEmpty()) return null;
        for (Command c : picked) { // "Mở app YouTube" rồi "Phát X trên YouTube" là một việc
            if (!c.action.startsWith(Config.SONG)) continue;
            for (Command other : picked) if (other != c && !opensApp(other) && !Config.SAY_PLAY.equals(other.action)) return null;
            return c;
        }
        if (picked.size() == 1) return picked.get(0);
        // Cửa sổ trời còn mở thì xe không cho đóng rèm, mà một việc hỏng là các việc sau bỏ hết: để rèm làm sau cùng.
        String shade = Vehicle.glass(Vehicle.SHADE, 0);
        int at = actions.indexOf(shade);
        if (at >= 0) {
            actions.add(actions.remove(at));
            names.add(names.remove(at));
        }
        for (Command c : picked) if (!c.action.startsWith(Vehicle.PREFIX)) return null; // làm chung một lượt thì chỉ có việc của xe
        return new Command(Vehicle.together(actions), join(names));
    }

    private static Command titled(String title, List<Command> commands) {
        String plain = bare(title);
        for (Command c : commands) if (bare(c.title).equals(plain)) return c;
        Matcher song = TITLE_SONG.matcher(title.trim());
        if (song.matches()) return play(song.group(1));
        Matcher m = TITLE_DEGREES.matcher(plain);
        if (m.matches()) {
            int n = Integer.parseInt(m.group(1));
            return n < Vehicle.COOLEST || n > Vehicle.WARMEST ? null : new Command(Vehicle.temperature(n), "Nhiệt độ " + n + "°");
        }
        m = TITLE_BY.matcher(plain);
        if (m.matches()) {
            int n = m.group(2) == null ? 1 : Integer.parseInt(m.group(2));
            boolean up = m.group(1).equals("tang");
            return new Command(Vehicle.warmer(up ? n : -n), (up ? "Tăng " : "Giảm ") + n + " độ");
        }
        m = TITLE_FAN.matcher(plain);
        if (m.matches()) {
            int n = Integer.parseInt(m.group(1));
            return n < 1 || n > Vehicle.MAX_FAN ? null : new Command(Vehicle.fan(n), "Gió mức " + n);
        }
        m = TITLE_PART.matcher(plain);
        if (m.matches()) {
            Command whole = titled(m.group(1), commands);
            int n = Integer.parseInt(m.group(2));
            return whole == null || !Vehicle.opensGlass(whole.action) || n == 0 ? null
                    : new Command(Vehicle.partly(whole.action, n), whole.title + " " + n + "%");
        }
        m = TITLE_APP.matcher(plain);
        if (!m.matches()) return null;
        Command app = closest(words("mo " + m.group(1)), commands, 0);
        return app != null && opensApp(app) ? app : null;
    }

    // ---------------- mở bài hát ----------------

    private static final Pattern TITLE_SONG = Pattern.compile("(?:phát|phat|mở) (.+?) (?:trên|tren) youtube", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final String TUBE = "(?:youtube|you tu\\S*|you (?:thuốc|túp|tóp|top|theo)|diu túp|du túp)", WHO = "(?:tao|tôi|tui|mình|em|anh|chị|con|bé|vợ|cả nhà)",
            DO = "(?:mở|bật|phát|nghe|tìm|kiếm|vào|chơi|chạy)";
    /** Tiếng đệm, YouTube, rồi "bài", "nhạc"..., rồi tới tên. */
    private static final Pattern SONG = Pattern.compile("^(?:\\S+ (?:\\S+ )?ơi )?(?:(?:ê|này|nè|ok|hãy|giúp|giùm|làm ơn|nhờ|cho|muốn|thích|mày|" + WHO + ") )*(?:" + DO + " )+(?:(?:cho|giùm|giúp|hộ|" + WHO + "|coi|xem|thử|lại|cái|một|vài|mấy|" + DO + ") )*"
            + "(?<tube>" + TUBE + "(?: |$))?(?:(?:lên|rồi|và|" + DO + "|cái|một|vài|mấy|cho|" + WHO + ") )*(?:(?<what>bài hát|bài nhạc|bài|ca khúc|nhạc|video|clip|liên khúc|karaoke|cải lương|podcast)(?: |$))?(?:của )?(?<name>.*)$"),
            ON_TUBE = Pattern.compile(" (?:trên|ở|bằng|trong|qua|vào) " + TUBE + "(?= |$)"),
            SONG_TAIL = Pattern.compile("(?:(?:^| )(?:đi|nha|nhé|nghe|giùm|giúp|với|coi|lên|luôn|cái|chơi|nào|cho đỡ buồn|cho vui|cho " + WHO + "|" + WHO + "))+$"),
            /** Chỉ còn mấy tiếng này thì không phải tên bài. */
            NO_NAME = Pattern.compile("(?:(?:^| )(?:kế|tiếp|theo|trước|sau|khác|này|đó|kia|nữa|lên|xuống|lại|to|lớn|nhỏ|hơn|chút|quá|thôi|đi|hay|hát|nhạc|music|premium|app|ứng|dụng|rồi|và|cho|cái|một|bài))*"),
            NOT_NAME = Pattern.compile("(?:^| )(?:gì|không|chưa|sao|thế nào)$|(?:^| )(?:spotify|zing|zinh)(?: |$)|^(?:chuông|điều hòa|máy lạnh|kính|cửa|rèm|ghế|camera|gió|bản đồ)(?: |$)");

    static Command play(String words) {
        return new Command(Config.SONG + words, "Phát " + words + " trên YouTube");
    }

    /**
     * "Mở bài lạc trôi", "nghe nhạc bolero", "mở YouTube tìm sơn tùng". Phải nghe ra chữ "bài", "nhạc"... hay "YouTube" thì mới chắc là đòi nghe.
     *
     * @return null là không đòi bài nào
     */
    static Command song(String heard) {
        String s = heard.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim(), off = ON_TUBE.matcher(s).replaceFirst("");
        Matcher m = SONG.matcher(off);
        if (!m.matches() || m.group("what") == null && m.group("tube") == null && off.equals(s)) return null;
        String name = SONG_TAIL.matcher(m.group("name")).replaceFirst("").trim(), what = m.group("what");
        if (NO_NAME.matcher(name).matches() || NOT_NAME.matcher(name).find()) return null;
        return play(what == null || what.startsWith("bài") || what.equals("ca khúc") || what.equals("video") || what.equals("clip") ? name : what + " " + name);
    }

    /** Nghe thêm sau một lệnh: nhạc với chuyện trong xe cũng lọt vào, nên phải đúng y một cách nói mới nhận. */
    static boolean exactly(String heard, Command c) {
        return numbered(words(heard)) != null || says(c, variants(words(heard)));
    }

    private static final Pattern NAMES_GLASS = Pattern.compile("\\b(?:kinh|cua so|cua troi|cua noc|noc|tran xe)\\b");

    /** Nghe rõ là nói tới kính hay cửa sổ trời. */
    static boolean namesGlass(String heard) {
        return NAMES_GLASS.matcher(bare(heard)).find();
    }

    /** Bỏ dấu, bỏ chữ hoa. */
    static String bare(String s) {
        return MARKS.matcher(Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)).replaceAll("").replace('đ', 'd');
    }

    /** Tách từng tiếng, bỏ dấu: dấu thanh là thứ bộ nhận giọng hay nghe lẫn nhất. */
    static String[] words(String s) {
        String plain = bare(s);
        plain = NOT_WORDS.matcher(plain).replaceAll(" ").trim();
        plain = NUMBER_360.matcher(plain).replaceAll("360");
        plain = CAMERA_360.matcher(CAMERA.matcher(plain).replaceAll("camera")).replaceAll("camera 360").replace("google maps", "google map").replaceAll("\\byou(?:t| (?:tube|thuoc|tup|tut|tuc|top|theo))?\\b", "youtube"); // "mở you thuốc" là YouTube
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

    /** Gộp các âm mà bộ nhận giọng hay lẫn: c/t/ch/p cuối tiếng, n/ng/nh cuối, d/gi/r, s/x, tr/ch. Áp dụng lần lượt. */
    private static final String[][] SOUNDS = {{"^(?:gi|d|r|gh|g)(?=[aeiouy])", "d"}, {"^(?:tr|ch)", "C"}, {"^x", "s"},
            {"^(?:qu|c|k|q)(?=[aeiouy])", "k"}, {"^ngh", "ng"}, {"^ph", "f"}, {"^nh", "N"}, {"^ng", "G"}, {"^(?:th|kh)", "T"},
            {"(?<=[aeiouy])(?:ch|c|t|p)$", "T"}, {"(?<=[aeiouy])(?:nh|ng|n)$", "N"}, {"y", "i"}};
    private static final Pattern[] FROM = new Pattern[SOUNDS.length];
    /** Mỗi câu nghe được phải so với vài trăm câu mẫu, tiếng nào tính rồi thì nhớ lại, kẻo xe chậm phải chờ. */
    private static final Map<String, String> KNOWN = new ConcurrentHashMap<>();

    static {
        for (int i = 0; i < FROM.length; i++) FROM[i] = Pattern.compile(SOUNDS[i][0]);
    }

    private static String sound(String word) {
        String known = KNOWN.get(word);
        if (known != null) return known;
        String s = word;
        for (int i = 0; i < FROM.length; i++) s = FROM[i].matcher(s).replaceAll(SOUNDS[i][1]);
        KNOWN.put(word, s);
        return s;
    }
}
