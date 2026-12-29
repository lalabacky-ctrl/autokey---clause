package vn.cockpit.keyhook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.List;

/** Đoán lệnh từ câu nghe được. Các câu chệch âm ở đây là bộ nhận giọng nghe ra thật từ giọng đọc máy. */
public class PhrasesTest {
    private static final List<Phrases.Command> ALL = commands(true);

    private static List<Phrases.Command> commands(boolean chat) {
        List<Phrases.Command> all = Phrases.builtIn();
        app(all, "com.google.android.youtube", "YouTube");
        app(all, "com.google.android.apps.maps", "Maps");
        app(all, "com.zing.zalo", "Zalo");
        app(all, "com.vietmap.s1", "VietMap Live");
        app(all, "com.spotify.music", "Spotify");
        app(all, "com.ss.android.ugc.trill", "TikTok");
        app(all, "com.android.settings", "Cài đặt");
        List<String> claude = Phrases.names("com.anthropic.claude", "Claude");
        if (chat) claude.addAll(Phrases.chat());
        all.add(Phrases.openApp("app:com.anthropic.claude", "Claude", claude));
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

    @Test public void camera() {
        means(Config.SAY_CAMERA_ON, "mở camera", "bật camera kéo dài", "mở camera ba trăm sáu mươi", "camera");
        means(Config.SAY_CAMERA_OFF, "tắt camera", "các camera", "cát camera");
    }

    @Test public void nhac() {
        means(Config.SAY_NEXT, "bài tiếp theo của", "chuyển bài cho", "bài kế");
        means(Config.SAY_PREVIOUS, "bài trước");
        means(Config.SAY_PAUSE, "dừng nhạc", "rừng nhạc", "từng nhặt", "tạm dừng thu");
        means(Config.SAY_PLAY, "phát nhạc", "mở nhạc", "mờ nhạt");
        means(Config.SAY_LOUDER, "tăng âm lượng", "làm ơn tăng âm lượng");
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
        means(Vehicle.temperature(18), "giảm xuống mười tám độ");
        means(Vehicle.temperature(30), "ba mươi độ");
        means(null, "bốn mươi độ", "35 độ", "hai độ");
        means(Vehicle.warmer(1), "tăng nhiệt độ", "lạnh quá");
        means(Vehicle.warmer(-1), "giảm nhiệt độ", "nóng quá");
        means(Vehicle.stronger(1), "tăng gió");
        means(Vehicle.stronger(-1), "giảm gió", "giảm so");
        means(Vehicle.fan(3), "gió mức ba", "gió mứt ba", "quạt số 3", "tăng gió lên mức ba");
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

    @Test public void khongTamSuThiVanRaLenhDuoc() {
        List<Phrases.Command> plain = commands(false);
        for (String s : new String[]{"tâm sự", "nói chuyện", "trò chuyện", "nói chuyện với nhau"}) assertNull(s, Phrases.match(s, plain));
        assertEquals("app:com.anthropic.claude", Phrases.match("mở claude", plain).action);
        assertEquals(Vehicle.power(true), Phrases.match("bật điều hòa", plain).action);
    }

    @Test public void noiChuyenVoiClaude() {
        means("app:com.anthropic.claude", "nói chuyện với claude", "nói chuyện với cờ lốt", "nói chuyện", "tâm sự", "trò chuyện",
                "tâm sự với cờ lốt", "mở claude", "nói chuyện với", "nói chuyện với nhau", "nói chuyện với clot", "theo truyện",
                "tâm sự với cờ lốt cuộc");
    }

    /** Máy có sẵn app tên Camera, Nhạc: nói "mở camera" vẫn là camera 360. */
    @Test public void lenhCoSanDuocUuTien() {
        List<Phrases.Command> more = commands(true);
        app(more, "com.android.camera2", "Camera");
        app(more, "x", "Nhạc");
        assertEquals(Config.SAY_CAMERA_ON, Phrases.match("mở camera", more).action);
        assertEquals(Config.SAY_PLAY, Phrases.match("mở nhạc", more).action);
        assertEquals("app:ecarx.music", Phrases.match("mở âm nhạc", more).action);
    }

    @Test public void haiLenhNgangNhauThiThoi() {
        List<Phrases.Command> two = commands(true);
        app(two, "a", "Nhạc Vàng");
        app(two, "b", "Nhạc Vàng");
        assertNull(Phrases.match("mở nhạc vàng", two));
    }
}
