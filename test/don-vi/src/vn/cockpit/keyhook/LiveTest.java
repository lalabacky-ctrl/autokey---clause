package vn.cockpit.keyhook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowSystemClock;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executor;

/** Chữ hiện dần theo lời nói. Giải giả: mỗi nửa giây ra thêm một tiếng, mỗi lần giải tốn costMs. */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(manifest = org.robolectric.annotation.Config.NONE, sdk = 28)
public class LiveTest {
    private static final int STEP = 50, PER_MS = Sound.RATE / 1000;
    private String[] said = {"mở", "cửa", "sổ", "trời"};
    private int costMs = 20, pause;
    private boolean broken;
    private final List<String> shown = new ArrayList<>();
    private final List<Integer> tries = new ArrayList<>();
    private final ArrayDeque<Runnable> waiting = new ArrayDeque<>();
    private Executor work = new Executor() {
        @Override public void execute(Runnable r) { r.run(); }
    };

    /** @return nghe tới lúc nào (ms) thì đủ, theo {@link Live}; 0 là không ngắt sớm */
    private int listen(int ms) throws Exception {
        Live live = new Live(work) {
            @Override String decode(float[] samples) throws java.io.IOException {
                tries.add(samples.length / PER_MS);
                ShadowSystemClock.advanceBy(Duration.ofMillis(costMs));
                if (broken) throw new java.io.IOException("hỏng");
                return String.join(" ", Arrays.copyOf(said, Math.min(said.length, samples.length / PER_MS / 500)));
            }

            @Override int heard(String text) {
                shown.add(text);
                return text.equals("mở cửa sổ trời") ? pause : 0;
            }
        };
        float[] all = new float[ms * PER_MS];
        for (int at = STEP; at <= ms; at += STEP) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(STEP));
            if (live.soFar(all, at * PER_MS) < 0) { live.end(); return at; }
        }
        assertEquals(shown.isEmpty() ? "" : shown.get(shown.size() - 1), live.end());
        return 0;
    }

    @Test public void chuHienTungTieng() throws Exception {
        listen(2_300);
        assertEquals(Arrays.asList("mở", "mở cửa", "mở cửa sổ", "mở cửa sổ trời"), shown);
    }

    /** Xe chạy ồn nên không bao giờ im hẳn: không thêm chữ nào nữa thì thôi nghe. */
    @Test public void onQuaVanBietLaHetCau() throws Exception {
        pause = 800;
        int end = listen(9_000);
        assertTrue("đủ ý từ 2 giây, ngắt lúc " + end, end >= 3_100 && end <= 3_700);
    }

    @Test public void chuaRaLenhThiChoLauHon() throws Exception {
        int end = listen(9_000);
        assertTrue("ngắt lúc " + end, end >= 4_400 && end <= 5_000);
    }

    /** Chip của xe chậm: giải lâu thì giải thưa ra, đừng giành hết máy với bản đồ. */
    @Test public void giaiChamThiGiaiThua() throws Exception {
        said = new String[]{"a", "b", "c", "d", "e", "f", "g", "h", "i", "k"};
        costMs = 20;
        listen(3_000);
        int fast = tries.size();
        tries.clear();
        costMs = 400;
        listen(3_000);
        assertTrue(fast + " lần, " + tries.size() + " lần", fast >= 9 && tries.size() <= 6);
    }

    @Test public void khongXepHangNhieuLanGiai() throws Exception {
        work = new Executor() {
            @Override public void execute(Runnable r) { waiting.add(r); }
        };
        listen(3_000);
        assertEquals("lần trước chưa xong thì khỏi giao thêm", 1, waiting.size());
        waiting.poll().run();
        assertTrue("thu xong rồi thì lần giải còn xếp hàng phải bỏ", tries.isEmpty() && shown.isEmpty());
    }

    /** Đã nghe quá tiếng cuối cùng một khúc thì khỏi giải lại cả câu; còn sát quá thì có khi cụt chữ. */
    @Test public void ngheTronCauRoiThiKhoiGiaiLai() {
        Live live = new Live(work) {
            @Override String decode(float[] samples) { return "mở cửa"; }
            @Override int heard(String text) { return 0; }
        };
        assertEquals(null, live.whole(0));
        ShadowSystemClock.advanceBy(Duration.ofMillis(1_000));
        live.soFar(new float[2_000 * PER_MS], 1_200 * PER_MS);
        assertEquals(null, live.whole(1_000));
        assertEquals("mở cửa", live.whole(900));
        ShadowSystemClock.advanceBy(Duration.ofMillis(1_000));
        live.soFar(new float[2_000 * PER_MS], 1_400 * PER_MS);
        assertEquals("mở cửa", live.whole(1_000));
    }

    @Test public void giaiHongThiVanNghe() throws Exception {
        broken = true;
        assertEquals(0, listen(3_000));
        assertTrue(shown.isEmpty() && tries.size() > 1);
    }
}
