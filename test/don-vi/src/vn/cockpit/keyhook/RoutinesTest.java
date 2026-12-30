package vn.cockpit.keyhook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.provider.Settings;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Câu tự đặt: dạy bằng miệng, cất đi, đổi tên, xóa. Các câu chệch chữ ở đây là bộ nhận giọng nghe ra thật từ giọng đọc máy. */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(manifest = org.robolectric.annotation.Config.NONE, sdk = 28)
public class RoutinesTest {
    private final Application app = RuntimeEnvironment.getApplication();
    private final List<Phrases.Command> known = PhrasesTest.commands();

    @Before public void setUp() {
        org.robolectric.Shadows.shadowOf(app).grantPermissions("android.permission.WRITE_SECURE_SETTINGS");
        Settings.Global.putString(app.getContentResolver(), "autokey_cau", null);
    }

    private void teaches(String name, String told, String... heard) {
        for (String s : heard) {
            Routines.Lesson lesson = Routines.learn(s, known);
            assertNotNull(s, lesson);
            assertNotNull(s + ": " + lesson.problem, lesson.routine);
            assertEquals(s, name + ": " + told, lesson.routine.name + ": " + lesson.routine.told());
            assertTrue("chưa thấy là đang dạy thì ngắt lời giữa chừng: " + s, Routines.teaching(s));
        }
    }

    @Test public void motCauLamNhieuViec() {
        teaches("Đi làm", "Mở Maps, bật điều hòa, phát nhạc", "từ giờ tao nói đi làm thì mở bản đồ bật điều hòa rồi phát nhạc",
                "từ giờ tôi nói đi làm là mở bản đồ bật điều hòa phát nhạc");
        teaches("Trời mưa", "Đóng hết kính, đóng cửa sổ trời", "khi tao nói trời mưa thì đóng hết kính và đóng cửa sổ trời",
                "khi tao nói trời mưa thì đóng hết tính và đóng cửa sổ trời");
        teaches("Hút thuốc", "Mở kính lái 50%, tăng gió", "từ giờ em nói hút thuốc thì mở kính lái một nửa và tăng gió");
        teaches("Hút thuốc", "Mở kính lái 15%, lấy gió ngoài", "từ giờ tao nói hút thuốc thì mở hé kính lái với lấy gió ngoài");
        teaches("Nghỉ trưa", "Dừng nhạc, nhiệt độ 26°, đóng rèm che nắng", "mỗi khi tôi nói nghỉ trưa thì tắt nhạc hai mươi sáu độ đóng rèm");
        teaches("Đi chơi", "Mở YouTube, bật điều hòa", "nhớ giúp tôi khi tôi nói đi chơi thì mở ioutube e bật máy lạnh");
        teaches("Về quê", "Mở Maps, phát nhạc, tăng âm lượng", "từ giờ nói về quê thì mở bản đồ phát nhạc tăng âm lượng");
        teaches("Nóng quá", "Mở hết kính", "từ giờ tao nói nóng quá thì hạ hết kính");
        teaches("Nắng", "Hé cửa sổ trời, lấy gió ngoài", "từ giờ tao nói nắng thì hé cửa sổ trời lấy gió ngoài");
        teaches("Đi ngủ", "Gió mức 3, đóng rèm che nắng", "từ giờ tao nói đi ngủ thì gió mức ba đóng rèm");
        teaches("Về nhà", "Mở Maps, phát nhạc", "từ giờ khi tao nói về nhà thì mày mở bản đồ lên rồi bật nhạc lên nha");
    }

    @Test public void khongNgheRaChuThi() {
        teaches("Đi làm", "Mở Maps, bật điều hòa", "từ giờ tao nói đi làm mở bản đồ bật điều hòa");
    }

    @Test public void tenCauGiuNguyenKieuNoi() {
        teaches("Đi làm thôi", "Mở Maps", "từ giờ tao nói đi làm thôi thì mở bản đồ");
        teaches("Hết xăng rồi", "Mở Maps", "từ giờ tao nói hết xăng rồi thì mở bản đồ");
        teaches("Không mưa nữa", "Mở cửa sổ trời", "khi tao nói không mưa nữa thì mở cửa sổ trời");
    }

    /** Nghe chưa hết ý thì phải nói, đừng nhớ nửa vời: việc nó bỏ quên có khi là đóng kính. */
    @Test public void chuaHieuThiNoi() {
        Routines.Lesson lesson = Routines.learn("từ nay anh nói về nhà thì mở với itm hai mươi bốn độ", known);
        assertNull(lesson.routine);
        assertEquals("về nhà", lesson.name);
        assertEquals("mở với itm hai mươi bốn độ", lesson.list);
        assertEquals("Chưa hiểu “mở với itm”", lesson.problem);
        // Gemini đoán ra thì nhớ.
        Routines.Lesson guessed = lesson.with(Phrases.taught(Arrays.asList("Mở app VietMap Live", "Nhiệt độ 24°"), known));
        assertEquals("Về nhà: Mở VietMap Live, nhiệt độ 24°", guessed.routine.name + ": " + guessed.routine.told());
        assertNull("Gemini bịa ra một việc thì coi như chưa hiểu", lesson.with(Phrases.taught(Arrays.asList("Mở app VietMap Live", "Gọi vợ"), known)));
        assertNull(lesson.with(Phrases.taught(new ArrayList<String>(), known)));
        Routines.Lesson partly = Routines.learn("từ giờ tao nói đi làm thì mở zalo rồi kêu vợ dậy", known);
        assertNull(partly.routine);
        assertEquals("Chưa hiểu “kêu vợ dậy”", partly.problem);
    }

    /** Kể năm việc mà chỉ một việc không hiểu thì chê đúng việc đó, chê cả câu thì không ai biết sai chỗ nào. */
    @Test public void cheDungKhucKhongHieu() {
        for (String list : new String[]{"mở cái tủ lạnh bật điều hòa đóng rèm rồi phát nhạc", "mở cái tủ lạnh rồi phát nhạc", "bật điều hòa mở cái tủ lạnh phát nhạc",
                "bật điều hòa rồi mở cái tủ lạnh", "mở cái tủ lạnh", "phát nhạc mở cái tủ lạnh hai mươi bốn độ rồi mở cái máy giặt"}) {
            Routines.Lesson lesson = Routines.learn("từ giờ tao nói về nhà thì " + list, known);
            assertNull(list, lesson.routine);
            assertEquals(list, "Chưa hiểu “mở cái tủ lạnh”", lesson.problem);
            assertEquals("nhờ Gemini thì vẫn đưa cả câu", list, lesson.list);
        }
    }

    @Test public void khongPhaiDay() {
        for (String s : new String[]{"từ giờ nói chuyện thì xưng em gọi anh", "từ giờ em tên là bống nha", "khi nào nói xong thì mở nhạc lên", "tao nói mày thì mày làm",
                "từ giờ tao nói gì thì mày cũng phải dạ", "mở bản đồ", "bật điều hòa đi", "đi làm thôi", "nếu trời mưa thì sao", "từ giờ nói nhỏ thôi", "vợ tao nói là mở cửa sổ trời dễ bệnh"}) {
            Routines.Lesson lesson = Routines.learn(s, known);
            assertNull(s + " → " + (lesson == null ? "" : lesson.name + " / " + lesson.list), lesson);
        }
    }

    /** "Thôi", "đồng ý" là để trả lời máy, đem đặt cho việc khác thì lúc nó hỏi biết hiểu sao. */
    @Test public void chuDangDungDeTraLoi() {
        for (String s : new String[]{"Thôi", "Không", "Đồng ý", "OK", "Hủy", "Không cần", "Thôi khỏi", "Mở đi", "Hủy đi"}) assertNotNull(s, Routines.taken(s));
        for (String s : new String[]{"Đi làm", "Đi làm thôi", "Đi thôi", "Về nhà", "Trời mưa", "Không mưa nữa", "Một", "Nóng quá", "Ngủ đi"}) assertNull(s, Routines.taken(s));
        Routines.Lesson lesson = Routines.learn("từ giờ tao nói thôi thì tắt nhạc", known);
        assertNull(lesson.routine);
        assertEquals("“Thôi” thì máy đang dùng rồi", lesson.problem);
        assertTrue("đừng nhờ Gemini, nó đoán ra cũng không đặt được", lesson.list.isEmpty());
    }

    @Test public void baoQuen() {
        assertEquals("đi làm", Routines.forgets("quên câu đi làm đi"));
        assertEquals("trời mưa", Routines.forgets("xóa câu trời mưa"));
        assertEquals("hút thuốc", Routines.forgets("bỏ câu hút thuốc"));
        assertEquals("đi chơi", Routines.forgets("mày quên giùm cái câu đi chơi giúp tao nha"));
        for (String s : new String[]{"đừng quên câu đi làm", "tao quên cái ví rồi", "quên đi", "bỏ qua đi", "đi làm"}) assertNull(s, Routines.forgets(s));
    }

    private static Routines.Routine routine(String name, String... jobs) {
        List<Phrases.Command> all = new ArrayList<>();
        for (int i = 0; i < jobs.length; i += 2) all.add(new Phrases.Command(jobs[i], jobs[i + 1]));
        return new Routines.Routine(name, all);
    }

    private String saved() {
        StringBuilder all = new StringBuilder();
        for (Routines.Routine r : Routines.all(app)) all.append(r.name).append(": ").append(r.told()).append('\n');
        return all.toString();
    }

    @Test public void catDiRoiLayRa() {
        assertTrue(Routines.all(app).isEmpty());
        assertTrue(Routines.save(app, null, routine("Đi làm", "app:a/b", "Mở Maps", Vehicle.power(true), "Bật điều hòa")));
        assertTrue(Routines.save(app, null, routine("Về nhà", Config.SAY_PLAY, "Phát nhạc")));
        assertEquals("Đi làm: Mở Maps, bật điều hòa\nVề nhà: Phát nhạc\n", saved());
        assertEquals(Arrays.asList("app:a/b", Vehicle.power(true)), Routines.find(app, "cau:Đi làm").actions());
        assertTrue(Routines.save(app, null, routine("đi lam", Config.SAY_NEXT, "Bài kế"))); // dạy lại câu cũ, bộ nghe rớt dấu
        assertEquals("dạy lại thì thay chỗ cũ, không thành hai câu", "đi lam: Bài kế\nVề nhà: Phát nhạc\n", saved());
        Routines.delete(app, Routines.find(app, "cau:đi lam"));
        assertEquals("Về nhà: Phát nhạc\n", saved());
        assertNull(Routines.find(app, "cau:Đi làm"));
    }

    @Test public void doiTenThiNutTheoTenMoi() {
        Routines.save(app, null, routine("Đi làm", Config.SAY_NEXT, "Bài kế"));
        Config.set(app, Config.MODE, 2, "cau:Đi làm");
        Config.set(app, Config.HOME, 3, "cam360");
        assertTrue(Routines.save(app, "Đi làm", routine("Đi cày", Config.SAY_NEXT, "Bài kế")));
        assertEquals("Đi cày: Bài kế\n", saved());
        assertEquals("cau:Đi cày", Config.get(app, Config.MODE, 2));
        assertEquals("cam360", Config.get(app, Config.HOME, 3));
        assertEquals("“Đi cày”", Config.label(app, "cau:Đi cày"));
        assertEquals("Câu đã xóa (Đi làm)", Config.label(app, "cau:Đi làm"));
    }

    @Test public void nhieuNhatHaiMuoiCau() {
        for (int i = 0; i < Routines.MOST; i++) assertTrue(Routines.save(app, null, routine("Câu số " + (char) ('a' + i), Config.SAY_NEXT, "Bài kế")));
        assertFalse(Routines.save(app, null, routine("Thêm nữa", Config.SAY_NEXT, "Bài kế")));
        assertEquals(Routines.MOST, Routines.all(app).size());
        assertTrue("sửa câu đang có thì được", Routines.save(app, "Câu số b", routine("Câu mới", Config.SAY_PLAY, "Phát nhạc")));
        assertEquals("Câu mới", Routines.all(app).get(1).name);
    }

    @Test public void danhSachHongThiCoiNhuChuaCo() {
        for (String broken : new String[]{"", "x", "[{}]", "[{\"ten\":\"A\",\"viec\":[[]]}]", "{}"}) {
            Settings.Global.putString(app.getContentResolver(), "autokey_cau", broken);
            assertTrue(broken, Routines.all(app).isEmpty());
        }
        assertTrue(Routines.save(app, null, routine("Đi làm", Config.SAY_NEXT, "Bài kế")));
        assertEquals("Đi làm: Bài kế\n", saved());
    }

    /** Nói câu tự đặt: chệch chút vẫn ra, và được ưu tiên hơn lệnh có sẵn. */
    @Test public void noiCauTuDat() {
        List<Phrases.Command> all = new ArrayList<>();
        for (Routines.Routine r : Arrays.asList(routine("Đi làm"), routine("Trời mưa"), routine("Nóng quá"), routine("Hút thuốc"), routine("Nghỉ trưa"))) all.add(r.command());
        all.addAll(known);
        String[][] wanted = {{"đi làm", "cau:Đi làm"}, {"đi làm thôi", "cau:Đi làm"}, {"trời mưa rồi", "cau:Trời mưa"}, {"nóng quá", "cau:Nóng quá"}, {"hút thuốc", "cau:Hút thuốc"},
                {"nghỉ chưa", "cau:Nghỉ trưa"}, {"mở bản đồ", "app:com.google.android.apps.maps"}, {"lạnh quá", Vehicle.warmer(1)}};
        for (String[] one : wanted) {
            Phrases.Command c = Phrases.match(one[0], all);
            assertEquals(one[0], one[1], c == null ? null : c.action);
        }
        for (String s : new String[]{"hôm nay trời mưa to quá đi làm trễ rồi", "mày đi làm chưa", "không đi làm"}) {
            Phrases.Command c = Phrases.match(s, all);
            assertTrue(s + " → " + (c == null ? "" : c.action), c == null || !c.action.startsWith("cau:"));
        }
    }

    @Test public void viecCungLoaiThiThayNhau() {
        assertEquals(Routines.kind(Vehicle.temperature(24)), Routines.kind(Vehicle.temperature(26)));
        assertEquals(Routines.kind(Vehicle.temperature(24)), Routines.kind(Vehicle.warmer(1)));
        assertEquals(Routines.kind(Vehicle.power(true)), Routines.kind(Vehicle.power(false)));
        assertEquals(Routines.kind(Vehicle.glass(Vehicle.ROOF, 100)), Routines.kind(Vehicle.tilt()));
        assertEquals(Routines.kind(Config.SAY_PLAY), Routines.kind(Config.SAY_PAUSE));
        assertFalse(Routines.kind(Vehicle.glass(Vehicle.ROOF, 100)).equals(Routines.kind(Vehicle.glass(Vehicle.DRIVER, 100))));
        assertFalse(Routines.kind("app:a/b").equals(Routines.kind("app:c/d")));
        assertFalse(Routines.kind(Vehicle.temperature(24)).equals(Routines.kind(Vehicle.fan(4))));
    }
}
