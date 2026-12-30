package vn.cockpit.keyhook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/** Gemini trả về gì thì trả, chỉ lệnh có trong danh sách mới được làm. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class GeminiTest {
    private static final List<Phrases.Command> ALL = commands();

    private static List<Phrases.Command> commands() {
        List<Phrases.Command> all = Phrases.builtIn();
        all.add(Phrases.openApp("app:youtube", "YouTube", Phrases.names("com.google.android.youtube", "YouTube")));
        all.add(Phrases.openApp("app:zalo", "Zalo", Phrases.names("com.zing.zalo", "Zalo")));
        return all;
    }

    private static String chosen(String heard, String... titles) {
        Phrases.Command c = Phrases.chosen(heard, Arrays.asList(titles), ALL);
        return c == null ? null : c.action;
    }

    @Test public void moiTenTrongDanhSachDeuLamDuoc() {
        int n = 0;
        for (Phrases.Command c : Phrases.builtIn()) {
            if (vn.cockpit.keyhook.Config.NONE.equals(c.action)) continue;
            assertTrue(c.title, Phrases.titles().contains(c.title + "\n"));
            assertEquals(c.title, c.action, chosen("gì đó", c.title));
            n++;
        }
        assertTrue(n > 30);
    }

    @Test public void soVaPhanTram() {
        assertEquals(Vehicle.temperature(24), chosen("x", "Nhiệt độ 24°"));
        assertNull(chosen("x", "Nhiệt độ 50°"));
        assertNull(chosen("x", "Nhiệt độ 5°"));
        assertEquals(Vehicle.fan(3), chosen("x", "Gió mức 3"));
        assertNull(chosen("x", "Gió mức 0"));
        assertNull(chosen("x", "Gió mức 99"));
        assertEquals(Vehicle.glass(Vehicle.DRIVER, 30), chosen("x", "Mở kính lái 30%"));
        assertEquals(Vehicle.glass(Vehicle.ROOF, 50), chosen("x", "Mở cửa sổ trời 50%"));
        assertNull(chosen("x", "Bật điều hòa 50%"));
        assertNull(chosen("x", "Mở kính lái 0%"));
    }

    @Test public void lenhLaThiBo() {
        assertNull(chosen("x", "Mở cốp"));
        assertNull(chosen("x", "Mở cửa xe"));
        assertNull(chosen("x", "Thôi"));
        assertNull(chosen("x", ""));
        assertNull("một cái lạ là bỏ hết", chosen("x", "Bật điều hòa", "Bật đèn"));
        assertNull(chosen("x"));
        assertNull("nhiều quá", chosen("x", "Bật điều hòa", "Tăng gió", "Mở rèm che nắng", "Tăng 1 độ"));
    }

    @Test public void nhieuViec() {
        assertEquals(Vehicle.together(Arrays.asList(Vehicle.power(true), Vehicle.temperature(22))), chosen("x", "Bật điều hòa", "Nhiệt độ 22°"));
        assertEquals("trùng thì làm một lần", Vehicle.power(true), chosen("x", "Bật điều hòa", "Bật điều hòa"));
        assertEquals("rèm làm sau cùng", Vehicle.together(Arrays.asList(Vehicle.glass(Vehicle.ROOF, 0), Vehicle.glass(Vehicle.SHADE, 0))),
                chosen("x", "Đóng rèm che nắng", "Đóng cửa sổ trời"));
        assertNull("xe với app thì không gộp được", chosen("x", "Bật điều hòa", "Mở app YouTube"));
    }

    @Test public void app() {
        assertEquals("app:youtube", chosen("x", "Mở app YouTube"));
        assertEquals("app:zalo", chosen("x", "Mở app Zalo"));
        assertNull("máy không có", chosen("x", "Mở app Shopee"));
        assertNull(chosen("x", "Mở app cửa sổ trời"));
    }

    @Test public void cauCamThiKhongDongToiKinh() {
        assertNull(chosen("đừng có mở cửa sổ trời ra", "Mở cửa sổ trời"));
        assertNull(chosen("khoan hạ kính", "Mở kính lái"));
        assertEquals(Vehicle.power(false), chosen("không cần lạnh nữa", "Tắt điều hòa"));
        Phrases.Command c = Phrases.chosen("ngộp quá", Collections.singletonList("Mở kính lái"), ALL);
        assertNotNull(c);
        assertTrue("kính vẫn phải hỏi lại", Vehicle.needsConfirm(c.action));
    }

    @Test public void tangGiamMayDo() {
        assertEquals(Vehicle.warmer(-2), chosen("giảm thêm hai độ nữa đi", "Giảm 2 độ"));
        assertEquals(Vehicle.warmer(3), chosen("tăng ba độ", "Tăng 3 độ"));
        assertNull(chosen("giảm hai chục độ", "Giảm 20 độ"));
    }

    @Test public void cauHoiGuiDi() throws Exception {
        JSONObject o = new JSONObject(Gemini.question("nực \"quá\" trời", null, new Date(0)));
        assertEquals("nực \"quá\" trời", input(o));
        assertTrue(o.getJSONArray("messages").getJSONObject(0).getString("content").contains("Mở cửa sổ trời"));
        StringBuilder far = new StringBuilder();
        for (int i = 0; i < 200; i++) far.append("a ");
        assertEquals("câu dài thì cắt", 40, input(new JSONObject(Gemini.question(far.toString(), null, new Date(0)))).split(" ").length);
    }

    private static String says(String text) throws Exception {
        return new JSONObject().put("choices", new org.json.JSONArray().put(new JSONObject().put("message", new JSONObject().put("content", text)))).toString();
    }

    private static String input(JSONObject question) throws Exception {
        return question.getJSONArray("messages").getJSONObject(1).getString("content");
    }

    /** Lâu lâu Gemini viết tên lệnh không dấu, hay viết chữ "độ" bằng tiếng khác. */
    @Test public void tenLenhVietLa() {
        for (Phrases.Command c : Phrases.builtIn()) {
            if (vn.cockpit.keyhook.Config.NONE.equals(c.action)) continue;
            assertEquals(c.title, c.action, chosen("gì đó", String.join(" ", Phrases.words(c.title))));
        }
        assertEquals("Tắt điều hòa", Phrases.chosen("x", Collections.singletonList("Tat dieu hoa"), ALL).title);
        for (String s : new String[]{"Giảm 2 độ", "Giảm 2度", "Giảm 2 度", "Giam 2 do", "Giảm 2°", "Giảm 2 degrees"}) {
            assertEquals(s, Vehicle.warmer(-2), chosen("x", s));
            assertEquals(s, "Giảm 2 độ", Phrases.chosen("x", Collections.singletonList(s), ALL).title);
        }
        for (String s : new String[]{"Tăng độ", "Tăng nhiệt độ", "tang do"}) assertEquals(s, "Tăng 1 độ", Phrases.chosen("x", Collections.singletonList(s), ALL).title);
        for (String s : new String[]{"Giảm âm", "Tăng ga", "Tăng tốc độ", "Tăng 10 độ", "Tăng 10°", "Tăng 1.5°", "Tăng 0 độ", "Tăng 2", "Tăng 2 độ nữa"}) assertNull(s, chosen("x", s));
        for (String s : new String[]{"Nhiệt độ 24", "Nhiệt độ 24 độ", "Nhiet do 24°"}) assertEquals(s, "Nhiệt độ 24°", Phrases.chosen("x", Collections.singletonList(s), ALL).title);
        assertEquals("Mở kính lái 30%", Phrases.chosen("x", Collections.singletonList("Mo kinh lai 30%"), ALL).title);
        assertEquals("app:youtube", chosen("x", "Mo app YouTube"));
        assertTrue(Gemini.unmarked("Minh khong dieu khien duoc den xe nha ban."));
        for (String s : new String[]{"", "OK", "Hello bro", "Dạ, mình chịu.", "Chào anh nha"}) assertFalse(s, Gemini.unmarked(s));
    }

    @Test public void cauTraLoi() throws Exception {
        assertEquals(Collections.singletonList("Giảm 1 độ"), Gemini.answer(says("{\"lenh\":[\"Giảm 1 độ\"]}")).titles);
        assertEquals(Collections.singletonList("Tăng gió"), Gemini.answer(says("{\"lenh\":[\" Tăng  gió. \"]}")).titles);
        assertEquals(Collections.<String>emptyList(), Gemini.answer(says("```json\n{\"lenh\":[]}\n```")).titles);
        for (String bad : new String[]{"", "[]", "{}", "{\"choices\":[]}", says("dạ có ngay"), says("{\"lenh\":\"Bật điều hòa\"}")}) {
            try {
                Gemini.answer(bad);
                throw new AssertionError(bad);
            } catch (org.json.JSONException e) {
                // phải báo lỗi, không đoán
            }
        }
    }

    @Test public void maKhoa() {
        assertEquals("AIzaSyA-1234567890_abcdefg", Gemini.clean("  AIzaSyA-1234567890\n_abcdefg "));
        for (String bad : new String[]{null, "", "ngắn", "có dấu tiếng việt trong mã khóa này", "abc\"; rm -rf / aaaaaaaaaaaaaaaaaaa"}) assertNull(bad, Gemini.clean(bad));
    }

    @Test public void loiMayChu() {
        assertTrue(Gemini.refusal(400, "API key not valid. Please pass a valid API key.").badKey);
        assertTrue(Gemini.refusal(403, "").badKey);
        assertFalse(Gemini.refusal(429, "").badKey);
        assertFalse(Gemini.refusal(503, "").badKey);
        assertTrue(Gemini.refusal(503, "").busy);
        assertFalse(Gemini.refusal(429, "").busy);
        assertFalse(Gemini.refusal(400, "User location is not supported").badKey);
        assertEquals("Gemini hết lượt miễn phí, chờ chút", Gemini.refusal(429, "").getMessage());
    }

    @Test public void cauGuiLucTroChuyen() throws Exception {
        List<Gemini.Turn> before = Arrays.asList(new Gemini.Turn("chào", new Gemini.Answer("chào", Collections.<String>emptyList(), "Chào bạn")),
                new Gemini.Turn("nóng", new Gemini.Answer("muốn mát", Collections.singletonList("Giảm 1 độ"), "")));
        JSONObject o = new JSONObject(Gemini.question("kể chuyện đi", before, new Date(0)));
        org.json.JSONArray all = o.getJSONArray("messages");
        assertEquals("luật, hai lượt cũ, câu mới", 6, all.length());
        assertEquals("Chào bạn", new JSONObject(all.getJSONObject(2).getString("content")).getString("noi"));
        assertEquals("Giảm 1 độ", new JSONObject(all.getJSONObject(4).getString("content")).getJSONArray("lenh").getString(0));
        assertEquals("kể chuyện đi", all.getJSONObject(5).getString("content"));
        assertTrue(all.getJSONObject(0).getString("content").contains("ngày"));
        assertTrue(o.toString().contains("\"noi\""));
        assertFalse("không trò chuyện thì không hỏi lời", Gemini.question("kể chuyện đi", null, new Date(0)).contains("noi\\\""));
        Gemini.Answer a = Gemini.answer(says("{\"lenh\":[],\"noi\":\" Có ngay! \"}"));
        assertEquals("Có ngay!", a.words);
        assertTrue(a.titles.isEmpty());
    }

    @Test public void catCauDeDoc() {
        assertEquals(Arrays.asList("Chào bạn nha! Hôm nay đi đâu vậy?", "Lái xe cẩn thận nhé."), Speaker.sentences("Chào bạn nha! Hôm nay đi đâu vậy? 😀 **Lái xe** cẩn thận nhé."));
        assertEquals(Collections.<String>emptyList(), Speaker.sentences(" 😀 ... "));
        assertEquals(Arrays.asList("Xem ở đây nha."), Speaker.sentences("Xem ở đây https://a.b/c?d=1 nha."));
        StringBuilder far = new StringBuilder();
        for (int i = 0; i < 400; i++) far.append("đi hoài, ");
        int length = 0;
        for (String one : Speaker.sentences(far.toString())) {
            assertTrue(one, one.length() <= 120);
            length += one.length();
        }
        assertTrue("dài quá thì thôi đọc", length <= 1_250);
    }
}
