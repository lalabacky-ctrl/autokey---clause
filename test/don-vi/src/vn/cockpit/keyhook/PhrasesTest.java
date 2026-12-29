package vn.cockpit.keyhook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.List;

/** Đoán lệnh từ câu nghe được. Các câu chệch âm ở đây là bộ nhận giọng nghe ra thật từ giọng đọc máy. */
public class PhrasesTest {
    private static final List<Phrases.Command> ALL = commands();

    private static List<Phrases.Command> commands() {
        List<Phrases.Command> all = Phrases.builtIn();
        app(all, "com.google.android.youtube", "YouTube");
        app(all, "com.google.android.apps.maps", "Maps");
        app(all, "com.zing.zalo", "Zalo");
        app(all, "com.vietmap.s1", "VietMap Live");
        app(all, "com.spotify.music", "Spotify");
        app(all, "com.ss.android.ugc.trill", "TikTok");
        app(all, "com.android.settings", "Cài đặt");
        app(all, "com.anthropic.claude", "Claude");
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
                "đường này kẹt xe quá", "mở cửa sổ", "tắt máy lạnh", "nhạc này hay quá", "bài này khó quá",
                "trước mặt có camera phạt nguội", "anh ơi dừng xe", "tắt đi", "mở", "");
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
        app(two, "a", "Nhạc Vàng");
        app(two, "b", "Nhạc Vàng");
        assertNull(Phrases.match("mở nhạc vàng", two));
    }
}
