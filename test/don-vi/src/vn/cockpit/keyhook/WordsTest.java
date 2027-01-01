package vn.cockpit.keyhook;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** Gemini nói tới đâu đọc tới đó. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class WordsTest {
    private static final String TALK = "{\"y\": \"hỏi đường\", \"lenh\": [ ], \"ten\": \"\", \"vai\": \"\", \"giong\": \"\", \"noi\": \"Đi Đà Lạt chừng 6,5 tiếng. Nhớ nghỉ \\\"giữa đường\\\" nha! Chúc vui v\\u1ebb.\"}";
    private final List<String> said = new ArrayList<>();
    private final Gemini.Hearer hearer = new Gemini.Hearer() {
        @Override public void said(String sentence) { said.add(sentence); }
    };

    /** Chẻ vụn ra từng mấy chữ như Gemini gửi. */
    private static InputStream sent(String json, int size) throws Exception {
        StringBuilder all = new StringBuilder(": chào\n\n");
        for (int i = 0; i < json.length(); i += size) {
            all.append("data: ").append(new JSONObject().put("choices", new JSONArray().put(new JSONObject().put("delta",
                    new JSONObject().put("content", json.substring(i, Math.min(json.length(), i + size))))))).append("\n\n");
        }
        return new ByteArrayInputStream(all.append("data: [DONE]\n\n").toString().getBytes(StandardCharsets.UTF_8));
    }

    @Test public void cheKieuNaoCungDuCau() throws Exception {
        for (int size = 1; size < 40; size++) {
            said.clear();
            Gemini.Answer a = Gemini.stream(sent(TALK, size), hearer);
            assertEquals("Đi Đà Lạt chừng 6,5 tiếng. Nhớ nghỉ \"giữa đường\" nha! Chúc vui vẻ.", String.join(" ", said));
            assertTrue(a.titles.isEmpty());
        }
    }

    @Test public void cauDauRaTruocKhiHet() {
        Words w = new Words();
        int at = TALK.indexOf("Nhớ");
        assertEquals(Arrays.asList("Đi Đà Lạt chừng 6,5 tiếng."), w.more(TALK.substring(0, at)));
        assertEquals("đưa rồi thì thôi", Collections.<String>emptyList(), w.more(TALK.substring(0, at + 4)));
    }

    @Test public void coLenhThiKhongDocGi() throws Exception {
        Gemini.Answer a = Gemini.stream(sent(TALK.replace("[ ]", "[\"Bật điều hòa\"]"), 7), hearer);
        assertEquals(Collections.<String>emptyList(), said);
        assertEquals(Arrays.asList("Bật điều hòa"), a.titles);
    }

    @Test public void dangDanTenThiChoDu() throws Exception {
        Gemini.Answer a = Gemini.stream(sent(TALK.replace("\"ten\": \"\"", "\"ten\": \"Bống\""), 5), hearer);
        assertEquals(Collections.<String>emptyList(), said);
        assertEquals("Bống", a.name);
    }

    @Test public void dutGiuaChung() throws Exception {
        final InputStream some = sent(TALK.substring(0, TALK.indexOf("Chúc")), 9);
        Gemini.Answer a = Gemini.stream(some, hearer); // cụt, không đóng ngoặc
        assertEquals("Đi Đà Lạt chừng 6,5 tiếng. Nhớ nghỉ \"giữa đường\" nha!", String.join(" ", said));
        assertEquals("nhớ đúng phần đã đọc", String.join(" ", said), a.words);
        said.clear();
        try {
            Gemini.stream(sent(TALK.substring(0, 30), 9), hearer);
            fail("chưa đọc gì mà đứt thì phải báo, để hỏi lại");
        } catch (org.json.JSONException | IOException e) {
            assertTrue(said.isEmpty());
        }
    }
}
