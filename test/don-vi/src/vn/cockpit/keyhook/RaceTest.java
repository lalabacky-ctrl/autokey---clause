package vn.cockpit.keyhook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Hỏi hai mẫu Gemini cùng lúc: lấy cái trả lời trước, không lẫn lời hai bên. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class RaceTest {
    private final List<String> said = Collections.synchronizedList(new ArrayList<String>());
    private final Gemini.Hearer hearer = new Gemini.Hearer() {
        @Override public void said(String sentence) { said.add(sentence); }
    };

    private static Gemini.Answer words(String words) {
        return new Gemini.Answer("", Collections.<String>emptyList(), words);
    }

    @Test(timeout = 5_000) public void aiCoCauDauTruocThiNgheTronNguoiDo() throws Exception {
        final CountDownLatch first = new CountDownLatch(1), second = new CountDownLatch(1);
        Gemini.Answer got = Race.run(2, hearer, new Race.Lane() {
            @Override public Gemini.Answer ask(int lane, Gemini.Hearer mine) throws Exception {
                if (lane == 1) {
                    mine.said("Câu một của hai.");
                    first.countDown();
                    second.await();
                    mine.said("Câu hai của hai.");
                    return words("Câu một của hai. Câu hai của hai.");
                }
                first.await();
                mine.said("Câu của mẫu một."); // tới sau: bỏ, dù nó xong trước
                second.countDown();
                return words("Câu của mẫu một.");
            }
        });
        assertEquals(Arrays.asList("Câu một của hai.", "Câu hai của hai."), said);
        assertEquals("Câu một của hai. Câu hai của hai.", got.words);
    }

    @Test(timeout = 5_000) public void mauKiaImThiKhongCho() throws Exception {
        final CountDownLatch never = new CountDownLatch(1);
        Gemini.Answer got = Race.run(2, null, new Race.Lane() {
            @Override public Gemini.Answer ask(int lane, Gemini.Hearer mine) throws Exception {
                if (lane == 0) never.await();
                return new Gemini.Answer("", Collections.singletonList("Giảm 1 độ"), "");
            }
        });
        assertEquals(Collections.singletonList("Giảm 1 độ"), got.titles);
        never.countDown();
    }

    @Test(timeout = 5_000) public void motMauHongThiLayMauKia() throws Exception {
        Gemini.Answer got = Race.run(2, hearer, new Race.Lane() {
            @Override public Gemini.Answer ask(int lane, Gemini.Hearer mine) throws Exception {
                if (lane == 0) throw new IOException("đứt");
                TimeUnit.MILLISECONDS.sleep(50);
                mine.said("Chào mày nha.");
                return words("Chào mày nha.");
            }
        });
        assertEquals("Chào mày nha.", got.words);
        assertEquals(Collections.singletonList("Chào mày nha."), said);
    }

    @Test(timeout = 5_000) public void vietKhongDauThiNhuongMauKia() throws Exception {
        final CountDownLatch done = new CountDownLatch(1);
        Gemini.Answer got = Race.run(2, hearer, new Race.Lane() {
            @Override public Gemini.Answer ask(int lane, Gemini.Hearer mine) throws Exception {
                if (lane == 0) {
                    mine.said("Chao may nha khoe khong.");
                    mine.said("Hôm nay đi đâu vậy.");
                    done.countDown();
                    return words("Chao may nha khoe khong. Hôm nay đi đâu vậy.");
                }
                done.await();
                mine.said("Chào mày, khỏe không.");
                return words("Chào mày, khỏe không.");
            }
        });
        assertEquals(Collections.singletonList("Chào mày, khỏe không."), said);
        assertEquals("Chào mày, khỏe không.", got.words);
    }

    @Test(timeout = 5_000) public void caHaiHongThiBaoDuLyDo() throws Exception {
        try {
            Race.run(2, hearer, new Race.Lane() {
                @Override public Gemini.Answer ask(int lane, Gemini.Hearer mine) throws Exception {
                    throw new IOException("lý do " + lane);
                }
            });
            fail();
        } catch (Race.Lost e) {
            assertEquals("lý do 0", e.why.get(0).getMessage());
            assertEquals("lý do 1", e.why.get(1).getMessage());
        }
        assertTrue(said.isEmpty());
    }
}
