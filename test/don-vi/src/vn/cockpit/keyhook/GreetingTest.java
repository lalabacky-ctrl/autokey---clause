package vn.cockpit.keyhook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Lời chào lúc lên xe, và chọn ra app hay dùng. */
public class GreetingTest {
    private static Date at(int year, int hour) {
        return new GregorianCalendar(year, 5, 10, hour, 30).getTime();
    }

    @Test public void buoiNao() {
        String[] parts = new String[24];
        for (int h = 0; h < 24; h++) parts[h] = Greeting.partOfDay(at(2026, h));
        assertEquals("tối tối tối tối sáng sáng sáng sáng sáng sáng sáng trưa trưa trưa chiều chiều chiều chiều tối tối tối tối tối tối", String.join(" ", parts));
        assertEquals("máy vừa lên, đồng hồ còn năm 1970", "", Greeting.partOfDay(new Date(0)));
        assertEquals("", Greeting.partOfDay(at(2009, 8)));
    }

    @Test public void cauCoSan() {
        assertEquals("Chào buổi sáng, ngoài trời 31 độ, chúc đi đường bình an.", Greeting.plain("sáng", "31"));
        assertEquals("Chào buổi tối, chúc đi đường bình an.", Greeting.plain("tối", null));
        assertEquals("Chào bạn, ngoài trời 31 độ, chúc đi đường bình an.", Greeting.plain("", "31"));
        assertEquals("Chúc đi đường bình an.", Greeting.plain("", null));
    }

    @Test public void nhoGeminiChao() {
        assertTrue(Greeting.wanted("sáng", "31").contains("đang là buổi sáng, ngoài trời 31 độ"));
        String bare = Greeting.wanted("", null);
        assertTrue(bare, !bare.contains("buổi") && !bare.contains("ngoài trời"));
        assertEquals(2, Greeting.trimmed("Chào anh Hai! Ngoài trời 31 độ. Nóng dữ. Nhớ uống nước nha.").size());
        assertEquals(1, Greeting.trimmed("Chào anh Hai nha.").size());
    }

    @Test public void appHayDung() {
        List<String> installed = Arrays.asList("com.android.settings", "com.zing.zalo", "com.google.android.youtube", "vn.radio", "com.vietmap.s1", "com.spotify.music", "com.waze", "com.google.android.apps.maps");
        Map<String, Long> used = new HashMap<>();
        assertEquals("máy không cho biết thì lấy app người ta hay gán", Arrays.asList("com.google.android.youtube", "com.vietmap.s1", "com.google.android.apps.maps", "com.spotify.music", "com.waze"), Usual.pick(installed, used));
        used.put("vn.radio", 9 * 3_600_000L);
        used.put("com.zing.zalo", 600_000L);
        used.put("com.android.settings", 30_000L); // ghé qua chút thôi
        used.put("vn.da.go", 99 * 3_600_000L); // gỡ rồi
        assertEquals("app chủ xe hay mở đứng trước", Arrays.asList("vn.radio", "com.zing.zalo", "com.google.android.youtube", "com.vietmap.s1", "com.google.android.apps.maps"), Usual.pick(installed, used));
        assertEquals(Collections.emptyList(), Usual.pick(Arrays.asList("vn.gi.do"), new HashMap<String, Long>()));
    }
}
