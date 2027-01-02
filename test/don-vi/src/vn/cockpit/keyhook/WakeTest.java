package vn.cockpit.keyhook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Random;

/** Gọi tên là nghe: lúc nào thì giải thử, và câu nào thì đúng là gọi tên. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class WakeTest {
    private static void calls(String name, String rest, String... heard) {
        for (String one : heard) assertEquals(one, rest, Wake.rest(one, name));
    }

    @Test public void goiDungTen() {
        calls("Bống", "", "bống ơi", "bốn ơi", "vống ơi", "bông ơi", "bống ờ", "à bống ơi", "Bống ơi.", "bóng ới", "tống ơi", "đống ơi", "đúng ơi", "bấm ơi", "bấu ơi");
        calls("Bống", "bật điều hòa", "bống ơi bật điều hòa", "bốn ơi bật điều hòa", "bống ở bật điều hòa", "ê bống ơi bật điều hòa");
        calls("Trợ Lý", "", "trợ lý ơi", "chớ lý ơi", "trợ lý ờ");
        calls("Hà My", "mở camera", "hà mỹ ơi mở camera");
    }

    @Test public void khongPhaiGoi() {
        for (String one : new String[]{"", "bống", "ơi", "em ơi", "mẹ ơi", "trời ơi", "con bống ơi", "cái bống là cái bống bang", "bốn giờ rồi",
                "vốn ở đây lâu rồi", "bốn người ở nhà", "đồng ơi", "đông ơi", "đúng rồi", "đúng ờ", "đúng ơi là đúng", "tống tiền", "bấm đi", "bún ơi", "bố ơi", "bảo ơi", "anh bống ơi", "nói với bống ơi"}) assertNull(one, Wake.rest(one, "Bống"));
        assertNull(Wake.rest("lý ơi", "Trợ Lý"));
        assertNull(Wake.rest("trợ lý giám đốc", "Trợ Lý"));
    }

    @Test public void tenNaoGoiDuoc() {
        for (String one : new String[]{"Bống", "Trợ Lý", "Hà My", "Ki Ki", "Mây", "Sóc Nâu", "Ngọc Ánh", "Đốm"}) assertTrue(one, Wake.callable(one));
        for (String one : new String[]{"", "Jarvis", "Kiki", "Alexa", "Em", "Anh", "Bạn", "Cô Bé Quàng Khăn Đỏ", "R2D2"}) assertFalse(one, Wake.callable(one));
        Context app = RuntimeEnvironment.getApplication();
        assertEquals("Bống ơi", Wake.phrase(app));
        vn.cockpit.keyhook.Config.setGeminiRole(app, "Mây", "", "");
        assertEquals("Mây ơi", Wake.phrase(app));
        vn.cockpit.keyhook.Config.setGeminiRole(app, "Jarvis", "", "");
        assertEquals("Tên tiếng Anh thì gọi tên có sẵn", "Bống ơi", Wake.phrase(app));
    }

    @Test public void macDinhTat() {
        Context app = RuntimeEnvironment.getApplication();
        assertFalse(vn.cockpit.keyhook.Config.wakes(app));
        vn.cockpit.keyhook.Config.setWakes(app, true);
        assertTrue(vn.cockpit.keyhook.Config.wakes(app));
        assertFalse("chưa tải bộ nghe thì chưa chờ gọi được", Voice.canWake(app));
    }

    /** @param talks các đoạn có tiếng, tính bằng ms: từ, tới... @return những lúc đem đi giải, ms */
    private static String opened(int all, double noise, int rest, int... talks) {
        Wake.Gate gate = new Wake.Gate();
        Random random = new Random(1);
        StringBuilder out = new StringBuilder();
        short[] b = new short[Wake.Gate.STEP];
        for (int ms = 0; ms < all; ms += 50) {
            boolean talk = false;
            for (int t = 0; t < talks.length; t += 2) talk |= ms >= talks[t] && ms < talks[t + 1];
            for (int i = 0; i < b.length; i++) b[i] = (short) (32767 * (noise * random.nextGaussian() + (talk ? 0.1 * Math.sin((ms * 16 + i) * 0.4) : 0)));
            if (!gate.take(b, b.length)) continue;
            out.append(ms + 50).append(':').append(gate.heard().length / 16).append(' ');
            gate.rest(rest);
        }
        return out.toString().trim();
    }

    @Test public void chiGiaiLucCoTiengBatLen() {
        assertEquals("im thì không giải gì", "", opened(20_000, 0.0005, 0));
        assertEquals("ồn đều đều cũng không", "", opened(20_000, 0.03, 0));
        assertEquals("gọi một tiếng: giải một lần, có cả chút trước đó", "3050:1400", opened(6_000, 0.001, 0, 2_000, 2_700));
        assertEquals("gõ một cái thì bỏ qua", "", opened(6_000, 0.001, 0, 2_000, 2_150));
        assertEquals("nói dài: chỉ giải khúc đầu, rồi chờ êm lại", "3600:1950 11600:1950", opened(16_000, 0.001, 0, 2_000, 9_000, 10_000, 14_000));
        assertEquals("vừa giải xong thì nghỉ một chút", 2, opened(9_000, 0.001, 2_000, 2_000, 2_700, 4_000, 4_700, 6_000, 6_700).split(" ").length);
        assertEquals("nhạc dứt thì gọi vẫn nghe", 2, opened(20_000, 0.001, 0, 1_000, 9_000, 12_000, 12_700).split(" ").length);
    }
}
