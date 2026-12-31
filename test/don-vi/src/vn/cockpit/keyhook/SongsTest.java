package vn.cockpit.keyhook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.content.Intent;

import com.sun.net.httpserver.HttpServer;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.net.InetSocketAddress;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;

/** Tìm bài trên YouTube, với trang kết quả giả. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class SongsTest {
    private static String find(final int code, final String page) throws Exception {
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        final String[] asked = {""};
        server.createContext("/", x -> {
            asked[0] = x.getRequestURI().getRawQuery();
            byte[] all = page.getBytes("UTF-8");
            x.sendResponseHeaders(code, all.length);
            try { x.getResponseBody().write(all); } catch (java.io.IOException cut) { } // thấy bài là app cắt ngang
            x.close();
        });
        server.start();
        String before = Songs.where;
        Songs.where = "http://127.0.0.1:" + server.getAddress().getPort() + "/results?q=";
        try {
            String id = Songs.find("lạc trôi");
            assertEquals("q=l%E1%BA%A1c+tr%C3%B4i", asked[0]);
            return id;
        } finally {
            Songs.where = before;
            server.stop(0);
        }
    }

    @Test public void layVideoDauTien() throws Exception {
        String far = String.join("", Collections.nCopies(32 * 1024 - 20, "x")); // tên bài nằm vắt qua hai lần đọc
        assertEquals("FN7ALfpGxiI", find(200, "{\"adSlotRenderer\":{\"videoId\":\"quangcao000\"}}" + far + "{\"videoRenderer\":{\"videoId\":\"FN7ALfpGxiI\",\"a\":1}},{\"videoRenderer\":{\"videoId\":\"5X14O5l16L8\"}}" + far));
        assertNull(find(200, "<html>không có gì</html>"));
        assertNull(find(503, "bận"));
    }

    private static Set<String> has(String... names) { return new LinkedHashSet<>(Arrays.asList(names)); }

    @Test public void chonAppYouTube() {
        Map<String, Long> none = new HashMap<>(), used = Collections.singletonMap("app.revanced.android.youtube", 9L);
        assertNull(Songs.player(has("com.zing.zalo", "com.google.android.apps.youtube.kids"), none));
        assertEquals("com.google.android.youtube", Songs.player(has("com.google.android.apps.youtube.music", "com.google.android.youtube", "app.revanced.android.youtube"), none));
        assertEquals("app.revanced.android.youtube", Songs.player(has("com.google.android.youtube", "app.revanced.android.youtube"), used));
        assertEquals("com.google.android.apps.youtube.music", Songs.player(has("com.google.android.apps.youtube.music"), none));
    }

    @Test public void cachMo() {
        Intent[] all = Songs.ways("app.revanced.android.youtube", "FN7ALfpGxiI", "lạc trôi");
        assertEquals("vnd.youtube:FN7ALfpGxiI", all[0].getDataString());
        assertEquals("https://www.youtube.com/watch?v=FN7ALfpGxiI", all[1].getDataString());
        assertEquals("lạc trôi", all[2].getStringExtra("query"));
        assertEquals("https://music.youtube.com/watch?v=FN7ALfpGxiI", Songs.ways("com.google.android.apps.youtube.music", "FN7ALfpGxiI", "lạc trôi")[0].getDataString());
        assertEquals(Intent.ACTION_SEARCH, Songs.ways("com.google.android.youtube", null, "lạc trôi")[0].getAction());
    }
}
