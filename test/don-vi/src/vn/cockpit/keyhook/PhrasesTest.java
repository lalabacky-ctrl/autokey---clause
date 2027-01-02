package vn.cockpit.keyhook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Đoán lệnh từ câu nghe được. Các câu chệch âm ở đây là bộ nhận giọng nghe ra thật từ giọng đọc máy. */
public class PhrasesTest {
    private static final List<Phrases.Command> ALL = commands();

    static List<Phrases.Command> commands() {
        List<Phrases.Command> all = Phrases.builtIn();
        app(all, "com.google.android.youtube", "YouTube");
        app(all, "com.google.android.apps.maps", "Maps");
        app(all, "com.zing.zalo", "Zalo");
        app(all, "com.vietmap.s1", "VietMap Live");
        app(all, "com.spotify.music", "Spotify");
        app(all, "com.ss.android.ugc.trill", "TikTok");
        app(all, "com.android.settings", "Cài đặt");
        app(all, "ecarx.music", "Âm nhạc");
        return all;
    }

    private static void app(List<Phrases.Command> all, String name, String label) {
        all.add(Phrases.openApp("app:" + name, label, Phrases.names(name, label)));
    }

    private static void means(String action, String... heard) {
        for (String s : heard) {
            Phrases.Command c = Phrases.match(s, ALL);
            assertEquals(s, action, c == null ? null : c.action);
        }
    }

    @Test public void moApp() {
        means("app:com.google.android.youtube", "mở youtube", "mở du túc", "vào youtube", "youtube");
        means("app:com.google.android.apps.maps", "mở bản đồ", "mờ bản đồ của", "mở google map", "mở khu của mac");
        means("app:com.zing.zalo", "mở zalo", "mở ra lô cốt", "mở zalo kia");
        means("app:com.vietmap.s1", "mở việt mát", "mở việt nam", "bờ việt mát");
        means("app:com.spotify.music", "mở so tifi", "mở so ti tay");
        means("app:com.android.settings", "bờ cài đặt tên", "mở cài đặt");
        means("app:ecarx.music", "mờ âm nhạc");
    }

    @Test public void moBaiHat() {
        song("lạc trôi", "mở bài lạc trôi", "bật bài hát lạc trôi đi", "mở cho tao bài lạc trôi", "mở bài lạc trôi trên youtube", "mở youtube bài lạc trôi", "phát lạc trôi trên youtube nha");
        song("sơn tùng", "mở youtube tìm sơn tùng", "tìm sơn tùng trên youtube", "mở youtube lên nghe sơn tùng đi");
        song("nhạc bolero", "mở nhạc bolero", "tao muốn nghe nhạc bolero", "bật nhạc bolero lên");
        song("nhạc trịnh công sơn", "mở nhạc trịnh công sơn cho vui");
        means(Config.SAY_PLAY, "mở nhạc", "mở nhạc đi", "bật nhạc lên", "phát nhạc", "mở nhạc lên đi");
        means(Config.SAY_NEXT, "mở bài kế", "mở bài tiếp theo", "chuyển bài");
        means("app:com.google.android.youtube", "mở youtube", "mở youtube lên", "mở youtube đi", "vào youtube cho tao");
        for (String s : new String[]{"đừng mở bài lạc trôi", "mở nhạc gì", "mở cửa sổ trời", "bật điều hòa", "mở camera", "hôm qua nghe bài lạc trôi hay quá", "mở zalo", "mở nhạc zing", "mở nhạc nhỏ thôi", "bật nhạc lớn lên"})
            assertNull(s, Phrases.song(s));
    }

    private static void song(String name, String... heard) {
        for (String s : heard) means(Config.SONG + name, s);
    }

    @Test public void geminiChonBaiHat() {
        for (List<String> said : java.util.Arrays.asList(java.util.Arrays.asList("Phát Shape of You trên YouTube"), java.util.Arrays.asList("Mở app YouTube", "Phát Shape of You trên YouTube")))
            assertEquals(Config.SONG + "Shape of You", Phrases.chosen("mở bài sếp ốp du", said, ALL).action);
        assertNull(Phrases.chosen("gì đó", java.util.Arrays.asList("Phát Lạc Trôi trên YouTube", "Bật điều hòa"), ALL));
    }

    @Test public void noiRoToiKinh() {
        for (String s : new String[]{"mở cửa sổ trời", "hạ kính bên phụ", "đóng hết kính"}) org.junit.Assert.assertTrue(s, Phrases.namesGlass(s));
        for (String s : new String[]{"ngộp quá", "mở cửa đi", "trời mưa rồi"}) org.junit.Assert.assertFalse(s, Phrases.namesGlass(s));
    }

    @Test public void camera() {
        means(Config.SAY_CAMERA_ON, "mở camera", "bật camera kéo dài", "mở camera ba trăm sáu mươi", "camera");
        means(Config.SAY_CAMERA_OFF, "tắt camera", "các camera", "cát camera");
    }

    /** Có tên lệnh ở trong mà là cấm, kể chuyện, hay hỏi: không được làm. Chữ "đừng" không đứng đầu câu thì trước đây lọt hết. */
    @Test public void camThiKhongLam() {
        for (String s : new String[]{"mày đừng bật điều hòa", "em đừng mở cửa sổ trời", "thôi đừng hạ kính", "thôi khỏi bật máy lạnh", "bống đừng bật điều hòa", "bống ơi đừng mở cửa sổ trời",
                "nóng quá nhưng đừng bật điều hòa", "lạnh quá đừng bật điều hòa nữa", "tao nói là đừng mở kính", "bảo nó đừng mở cửa sổ", "đừng có mà hạ kính xuống", "mày đúng mở cửa sổ trời",
                "mày được mở cửa sổ trời", "nhà tao mới mở điều hòa", "mày vừa bật điều hòa hả", "lỡ tay mở cửa sổ rồi", "mày đừng tắt nhạc", "đừng mở youtube", "tăng gió làm gì", "mở camera chưa"}) {
            assertNull(s, Phrases.match(s, commands()));
            assertNull(s, Phrases.match(Phrases.uncalled(s, "Bống"), commands()));
        }
        means(Config.SAY_PAUSE, "đừng mở nhạc nữa", "mày đừng phát nhạc", "dừng nhạc");
        means(Config.SAY_LOUDER, "ok mở nhạc to lên luôn đi");
        means(Vehicle.power(false), "thôi tắt điều hòa đi");
        means(Vehicle.glass(Vehicle.ROOF, 100), "thôi mở cửa sổ trời đi");
        means(Config.SONG + "lạc trôi", "em ơi mở bài lạc trôi", "bống ơi mở bài lạc trôi");
    }

    @Test public void nhac() {
        means(Config.SAY_NEXT, "bài tiếp theo của", "chuyển bài cho", "bài kế");
        means(Config.SAY_PREVIOUS, "bài trước");
        means(Config.SAY_PAUSE, "dừng nhạc", "rừng nhạc", "từng nhặt", "tạm dừng thu");
        means(Config.SAY_PLAY, "phát nhạc", "mở nhạc", "mờ nhạt");
        means(Config.SAY_LOUDER, "tăng âm lượng", "làm ơn tăng âm lượng");
        means(Config.SAY_VOICE_UP, "giọng mày nhỏ quá", "sao giọng mày nhỏ quá", "mày nói nhỏ quá", "sao mày nói nhỏ vậy", "nói to lên", "nói lớn lên", "nói to hơn chút", "sao tiếng ai nhỏ quá", "giọng nói nhỏ quá", "em nói lớn hơn đi", "tăng giọng máy lên", "đọc to lên");
        means(Config.SAY_VOICE_DOWN, "giọng to quá", "mày nói to quá", "nói nhỏ lại", "nói nhỏ thôi", "nói nhỏ nhỏ lại", "giọng máy lớn quá", "giảm giọng nói xuống");
        means(Vehicle.stronger(1), "gió nhỏ quá", "quạt nhỏ quá", "quạt yếu quá", "sao gió nhẹ vậy", "gió ít quá", "gió máy lạnh yếu quá", "quạt gió nhỏ quá đi");
        means(Vehicle.stronger(-1), "gió nhiều quá", "quạt mạnh quá", "gió to quá", "quạt ồn quá", "gió máy lạnh mạnh quá");
        means(Config.SAY_LOUDER, "loa nhỏ quá", "nhạc nhỏ quá", "tiếng nhỏ quá");
        means(Config.SAY_QUIETER, "nhạc to quá", "nhạc ồn quá", "loa lớn quá");
        means(Config.SAY_PLAY, "mở nhạc lên", "mở nhạc đi");
        means(Config.SAY_QUIETER, "mở nhạc nhỏ lại");
        means(null, "tiếng ồn quá", "ghế nhỏ quá", "rèm to quá", "gió mạnh rồi", "gió yếu rồi");
        means(Config.SAY_LOUDER, "to lên", "mở nhạc to lên");
        means(Config.SAY_QUIETER, "giảm âm lượng của");
    }

    @Test public void manHinh() {
        means(Config.GO_HOME, "về màn hình chính", "tề trang chủ");
        means(Config.LAST_APP, "quay lại áp trước", "về ứng dụng trước công việc", "quay lại áp chức");
        means(Config.NONE, "thôi", "hủy");
    }

    /** Nói chuyện trong xe mà lỡ bấm nút thì không được làm bậy. */
    @Test public void khongPhaiLenh() {
        means(null, "hôm nay trời đẹp quá", "chiều nay ăn cơm ở đâu", "con đang học bài ở nhà thế", "anh gọi cho mẹ chưa",
                "đường này kẹt xe quá", "còn ba độ nữa", "ba giờ rồi", "hai mươi bốn người", "mấy độ rồi", "nhạc này hay quá", "bài này khó quá",
                "trước mặt có camera phạt nguội", "anh ơi dừng xe", "tắt đi", "mở", "");
    }

    @Test public void dieuHoa() {
        means(Vehicle.power(true), "bật điều hòa", "mở máy lạnh");
        means(Vehicle.power(false), "tắt điều hòa", "tắt máy lạnh", "các điều hòa");
        means(Vehicle.temperature(24), "hai mươi bốn độ", "hai mươi tư độ", "24 độ", "nhiệt độ hai mươi bốn", "để hai bốn độ", "điều hòa hai mươi bốn độ");
        means(Vehicle.temperature(25), "hai mươi lăm độ", "hai mươi nhăm độ");
        means(Vehicle.temperature(20), "hai mươi độ");
        means(Vehicle.temperature(22), "chỉnh điều hòa hai mươi hai độ", "chỉ điều hòa hai mươi hai độ", "thỉnh nhiệt độ hai mươi hai");
        means(Vehicle.temperature(18), "giảm xuống mười tám độ");
        means(Vehicle.temperature(30), "ba mươi độ");
        means(null, "bốn mươi độ", "35 độ", "hai độ");
        means(Vehicle.warmer(1), "tăng nhiệt độ", "lạnh quá");
        means(Vehicle.warmer(-1), "giảm nhiệt độ", "nóng quá");
        means(Vehicle.stronger(1), "tăng gió");
        means(Vehicle.stronger(-1), "giảm gió", "giảm so");
        means(Vehicle.fan(3), "gió mức ba", "gió mứt ba", "quạt số 3", "tăng gió lên mức ba", "chỉnh gió bước ba", "chỉnh quạt múp ba");
        means(Vehicle.fan(9), "tăng gió lên mức chín", "thỉnh gió mức chín", "thỉnh gió nước chín", "để gió mốc chín");
        means(Vehicle.insideAir(true), "lấy gió trong");
        means(Vehicle.insideAir(false), "lấy gió ngoài");
    }

    @Test public void kinh() {
        means(Vehicle.glass(Vehicle.ROOF, 100), "mở cửa sổ trời");
        means(Vehicle.glass(Vehicle.ROOF, 0), "đóng cửa sổ trời");
        means(Vehicle.tilt(), "hé cửa sổ trời");
        means(Vehicle.glass(Vehicle.DRIVER, 100), "mở kính", "hạ kính", "mở cửa kính", "mở cửa sổ", "hạ kính bên lái");
        means(Vehicle.glass(Vehicle.DRIVER, 0), "đóng kính", "kéo kính lên");
        means(Vehicle.glass(Vehicle.PASSENGER, 100), "hạ kính bên phụ");
        means(Vehicle.glass(Vehicle.REAR_LEFT, 100), "mở kính sau bên trái");
        means(Vehicle.glass(Vehicle.REAR_RIGHT, 0), "đóng kính sau bên phải");
        means(Vehicle.glass(Vehicle.WINDOWS, 0), "đóng hết kính", "đóng tất cả kính");
        means(Vehicle.glass(Vehicle.SHADE, 100), "mở rèm");
        for (Phrases.Command c : ALL) assertEquals(c.title, c.title.contains("kính") || c.title.contains("cửa sổ trời"), Vehicle.needsConfirm(c.action));
    }

    /** Ghép mọi động từ với mọi thứ trong xe: hiểu hay không thì tùy, nhưng không bao giờ được làm ngược ý. "Đóng máy lạnh" từng ra bật. */
    @Test public void khongBaoGioLamNguoc() {
        String[][] verbs = {{"mở", "bật", "hé", "tăng"}, {"đóng", "tắt", "giảm"}};
        String[] things = {"cửa sổ trời", "cửa nóc", "rèm", "kính", "cửa kính", "cửa sổ", "kính lái", "kính bên phụ", "kính sau trái", "hết kính", "điều hòa", "máy lạnh", "cái máy lạnh", "ghế mát", "sưởi ghế",
                "ghế sưởi", "làm mát ghế", "ghế mát bên phụ", "quạt", "gió", "quạt gió", "nhiệt độ", "âm lượng", "âm thanh", "tiếng", "camera", "ca mê ra", "cam mơ ra", "nhạc", "điều hòa tự động", "gió trong",
                "gió ngoài", "YouTube", "Zalo", "bản đồ", "cửa", "đèn", "màn hình"};
        String[] tails = {"", " đi", " lại", " lên", " xuống", " giùm cái", " một chút", " một nửa", " ba mươi phần trăm", " bên phụ", " ba sáu mươi", " đi nóng quá"};
        List<String> wrong = new ArrayList<>();
        for (int shut = 0; shut < 2; shut++) for (String verb : verbs[shut]) for (String thing : things) for (int i = 0; i < tails.length + 5; i++) {
            String said = i < tails.length ? verb + " " + thing + tails[i] : "mày " + verb + " " + thing + tails[i - tails.length];
            Phrases.Command c = Phrases.match(said, ALL);
            if (c != null && c.title.matches(shut == 0 ? "(?:Đóng|Tắt|Giảm|Dừng) .*" : "(?:Mở|Bật|Hé|Tăng|Phát|Lấy) .*")) wrong.add(said + " -> " + c.title);
        }
        assertEquals("", String.join("\n", wrong));
    }

    /** "Bống ơi, bật điều hòa đi Bống": gọi tên thì bỏ tên ra mà hiểu. */
    @Test public void goiTen() {
        String[][] all = {{"bống ơi bật điều hòa", "bật điều hòa"}, {"Bống ơi, nóng quá", "nóng quá"}, {"bóng ơi mở youtube đi", "mở youtube đi"}, {"ê bống ơi bài kế", "bài kế"},
                {"bống bật nhạc lên", "bật nhạc lên"}, {"bống à hai mươi bốn độ", "hai mươi bốn độ"}, {"mở nhạc đi bống ơi", "mở nhạc đi"}, {"mở nhạc đi bống", "mở nhạc đi"}, {"tắt điều hòa nha bống nha", "tắt điều hòa nha"},
                {"trời ơi nóng quá", "nóng quá"}, {"mở nhạc đi bốn ơi", "mở nhạc đi"}, {"bật điều hòa đi em ơi", "bật điều hòa đi"}, {"cúng ơi nóng quá", "nóng quá"},
                {"mở cửa sổ trời ơi", "mở cửa sổ trời ơi"}, {"mở cửa sổ trời em ơi", "mở cửa sổ trời"}, {"mở nhạc đừng ơi", "mở nhạc đừng ơi"}, {"bống chuyển bài khác", "chuyển bài khác"}, {"bống ơi đừng mở cửa sổ trời", "đừng mở cửa sổ trời"}, {"đừng bống ơi mở cửa sổ trời", "đừng bống ơi mở cửa sổ trời"},
                {"bống ơi", "bống ơi"}, {"bống", "bống"}, {"", ""}, {"hai mươi bốn độ", "hai mươi bốn độ"}};
        for (String[] one : all) assertEquals(one[0], one[1], Phrases.uncalled(one[0], "Bống"));
        assertEquals("tên hai tiếng", "mở camera", Phrases.uncalled("cu tèo mở camera cu tèo", "Cu Tèo"));
        assertEquals("chưa đặt tên thì chỉ bỏ chữ trước ơi", "bật điều hòa đi bống", Phrases.uncalled("bống ơi bật điều hòa đi bống", ""));
        assertEquals(Config.SAY_NEXT, Phrases.match(Phrases.uncalled("bống ơi bài kế", "Bống"), commands()).action);
        assertEquals(Vehicle.warmer(-1), Phrases.match(Phrases.uncalled("bóng ơi nóng quá đi", "Bống"), commands()).action);
        assertNull("câu cấm vẫn là cấm", Phrases.match(Phrases.uncalled("bống ơi đừng mở cửa sổ trời", "Bống"), commands()));
    }

    /** Rủ trò chuyện không phải là lệnh: để Gemini trả lời, máy không có Gemini thì báo không rõ. */
    @Test public void ruTroChuyenKhongPhaiLenh() {
        means(null, "tâm sự", "nói chuyện", "trò chuyện", "nói chuyện với nhau", "tâm sự với tao đi", "kể chuyện vui đi", "buồn quá nói chuyện đi");
    }

    /** Mấy câu này nghe chệch riết một kiểu: "im đi" ra "tiêm đi", "thôi khỏi" ra "phơi khỏi". */
    @Test public void thoiKhongNoiNua() {
        means(Config.NONE, "thôi", "thôi khỏi", "phơi khỏi", "im đi", "tiêm đi", "tiên đi nha", "thôi im đi", "tạm biệt", "tạm biệt nha",
                "thôi được rồi", "thôi được rồi nha", "thôi đủ rồi", "đủ rồi", "nói đủ rồi nha",
                "để tao yên", "để tao yên một chút", "cho anh yên đi");
        for (String s : new String[]{"tiêm vắc xin đi", "để anh yên tâm lái xe", "tiên đi chợ chưa về", "thôi được rồi kể tiếp đi", "thôi chết quên mang bóp rồi", "thôi kể chuyện khác đi", "ăn đủ no rồi"}) assertNull(s, Phrases.match(s, commands()));
    }

    /** Máy có sẵn app tên Camera, Nhạc: nói "mở camera" vẫn là camera 360. */
    @Test public void lenhCoSanDuocUuTien() {
        List<Phrases.Command> more = commands();
        app(more, "com.android.camera2", "Camera");
        app(more, "x", "Nhạc");
        assertEquals(Config.SAY_CAMERA_ON, Phrases.match("mở camera", more).action);
        assertEquals(Config.SAY_PLAY, Phrases.match("mở nhạc", more).action);
        assertEquals("app:ecarx.music", Phrases.match("mở âm nhạc", more).action);
    }

    @Test public void haiLenhNgangNhauThiThoi() {
        List<Phrases.Command> two = commands();
        app(two, "a", "Chợ Vàng");
        app(two, "b", "Chợ Vàng");
        assertNull(Phrases.match("mở chợ vàng", two));
    }

    /** Hai trăm mấy chục câu người ta hay nói, kể cả câu cấm, câu hỏi và chuyện phiếm. */
    @Test public void cauNoiTuNhien() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (String line : Files.readAllLines(Paths.get("cau-noi.txt"))) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f = line.split("\\|");
            Phrases.Command got = Phrases.match(f[1], ALL);
            String wanted = wanted(f[0]), action = got == null || Config.NONE.equals(got.action) ? null : got.action;
            if (!Objects.equals(wanted, action)) wrong.add(line + " -> " + (got == null ? "không hiểu" : got.title));
        }
        assertEquals("", String.join("\n", wrong));
    }

    private static void answers(int wanted, String asked, String... heard) {
        for (String s : heard) assertEquals(asked + " " + s, wanted, Phrases.reply(s, asked));
    }

    /** Máy hỏi, người lái nói "đồng ý". Chữ chệch là bộ nhận giọng nghe ra thật. */
    @Test public void gatDau() {
        answers(Phrases.YES, "Mở cửa sổ trời nha?", "đồng ý", "đồng ý đi", "mở đi", "làm đi", "ok", "ok mở đi", "tôi đồng ý", "từ đồng ý", "ừ mở đi", "ok nha", "mở cửa sổ trời đi", "đồng ý luôn", "Đồng ý.");
        answers(Phrases.YES, "Đóng hết kính nha?", "đồng ý", "đóng đi", "đóng ti", "đóng luôn", "đóng lại đi", "ờ đóng đi", "ok");
        answers(Phrases.YES, "Hé cửa sổ trời nha?", "hé đi", "mở đi", "đồng ý");
        answers(Phrases.YES, "Làm hết mấy việc này nha?", "làm đi", "đồng ý", "làm hết đi");
    }

    @Test public void lacDau() {
        answers(Phrases.NO, "Mở cửa sổ trời nha?", "không", "thôi", "không cần", "thôi khỏi", "hủy", "huy", "đừng mở", "thôi đừng mở", "khoan", "không mở", "đừng", "đóng lại", "tối khỏi", "không đồng ý", "đừng có mở");
        answers(Phrases.NO, "Đóng hết kính nha?", "thôi", "đừng đóng", "mở đi", "để mở đi", "thôi đừng mở");
    }

    /** Không chắc là gật thì coi như chưa trả lời, máy chờ tiếp. "Đừng" một mình hay nghe ra "được", nên "được" không phải là gật. */
    @Test public void chuaRoGatHayLac() {
        answers(Phrases.UNCLEAR, "Mở cửa sổ trời nha?", "được", "ừ", "đây", "tôi", "ờ", "<", "", "được rồi", "con", "tao", "tươi", "bao cáo", "thôi mở đi", "hôm nay trời đẹp quá", "ngã ba phía trước rẽ phải");
        // Tiếng loa của chính câu hỏi vọng vào micro.
        answers(Phrases.UNCLEAR, "Mở cửa sổ trời nha?", "mở cửa sổ trời nha", "cửa sổ trời nha", "trời nha", "nha");
        answers(Phrases.UNCLEAR, "Làm hết mấy việc này nha?", "làm hết mấy việc này nha", "việc này nha");
        answers(Phrases.YES, "Mở cửa sổ trời nha?", "trời nha đồng ý", "nha ok mở đi");
        answers(Phrases.NO, "Mở cửa sổ trời nha?", "trời nha không", "nha thôi");
    }

    private static void quiet(int ms, String... heard) {
        for (String s : heard) assertEquals(s, ms, Phrases.pause(s, Phrases.match(s, ALL), ALL));
    }

    /** Câu trọn rồi thì im nửa giây là làm. Còn nối được thì chờ thêm, chưa trọn thì cứ nghe như thường. */
    @Test public void nghePhaiChoBaoLau() {
        quiet(350, "bật điều hòa đi", "bài kế", "tắt nhạc", "tăng âm lượng", "hai mươi bốn độ", "mở youtube", "hạ kính một nửa", "mở cửa sổ trời nha", "hé cửa sổ trời", "hạ kính hai mươi phần trăm", "gió mức ba");
        quiet(650, "bật điều hòa", "mở cửa sổ trời", "hạ kính", "mở kính bên phụ", "nóng quá");
        quiet(0, "mở cửa", "hai mươi", "hôm nay trời", "");
        quiet(1_400, "mở", "bật điều hòa rồi", "mở bài", "hôm nay tao đi với"); // còn lửng thì chờ thêm
    }

    @Test public void cauConLung() {
        for (String one : new String[]{"mở", "hạ kính và", "đi đà lạt thì"}) assertTrue(one, Phrases.hangs(one));
        for (String one : new String[]{"thôi được rồi", "nóng quá rồi", "biết rồi", "bật điều hòa", "tắt nhạc", "nóng rồi"}) assertFalse(one, Phrases.hangs(one));
    }

    @Test public void noiChenLucMayDoc() {
        assertEquals("khoan đã", Phrases.cuts("trời hôm nay khoan đã", "Trời hôm nay đẹp lắm.", ""));
        assertEquals("nghe lộn chút cũng hiểu", "khoan đặn", Phrases.cuts("khoan đặn", "Trời hôm nay đẹp lắm.", ""));
        assertEquals("thôi", Phrases.cuts("đẹp lắm thôi", "Trời hôm nay đẹp lắm.", ""));
        assertEquals("loa vọng lại thì không tính", "", Phrases.cuts("vậy thôi nha", "Chuyện chỉ có vậy thôi nha.", ""));
        assertEquals("bống ơi", Phrases.cuts("bống ơi", "Trời hôm nay đẹp.", "Bống"));
        assertEquals("", Phrases.cuts("bống ơi", "Có người gọi: Bống ơi!", "Bống"));
        assertEquals("", Phrases.cuts("trời hôm nay đẹp lắm", "Trời hôm nay đẹp lắm.", "Bống"));
    }

    private static String wanted(String code) {
        if (code.contains("+") && code.length() > 4) {
            List<String> all = new ArrayList<>();
            for (String one : code.split("\\+")) all.add(wanted(one));
            return Vehicle.together(all);
        }
        if (code.startsWith("ghe")) return Vehicle.seat(code.charAt(3) == 'm', code.contains("p") ? Vehicle.PASSENGER_SEAT : Vehicle.DRIVER_SEAT, code.endsWith("1"));
        switch (code) {
            case "khong": return null;
            case "bat": return Vehicle.power(true);
            case "tat": return Vehicle.power(false);
            case "t+": return Vehicle.warmer(1);
            case "t-": return Vehicle.warmer(-1);
            case "g+": return Vehicle.stronger(1);
            case "g-": return Vehicle.stronger(-1);
            case "trong": return Vehicle.insideAir(true);
            case "ngoai": return Vehicle.insideAir(false);
            case "he": return Vehicle.tilt();
            case "cam1": return Config.SAY_CAMERA_ON;
            case "cam0": return Config.SAY_CAMERA_OFF;
            case "bai+": return Config.SAY_NEXT;
            case "bai-": return Config.SAY_PREVIOUS;
            case "dung": return Config.SAY_PAUSE;
            case "phat": return Config.SAY_PLAY;
            case "to": return Config.SAY_LOUDER;
            case "nho": return Config.SAY_QUIETER;
            case "nha": return Config.GO_HOME;
            case "truoc": return Config.LAST_APP;
            case "yt": return "app:com.google.android.youtube";
            case "map": return "app:com.google.android.apps.maps";
            case "zalo": return "app:com.zing.zalo";
            default:
        }
        if (code.startsWith("t")) return Vehicle.temperature(Integer.parseInt(code.substring(1)));
        if (code.startsWith("g")) return Vehicle.fan(Integer.parseInt(code.substring(1)));
        String[] glass = code.substring(1).split(":");
        return Vehicle.glass(Integer.parseInt(glass[0]), Integer.parseInt(glass[1]));
    }
}
