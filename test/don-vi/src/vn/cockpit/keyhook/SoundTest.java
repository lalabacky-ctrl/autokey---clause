package vn.cockpit.keyhook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Lúc nào thì coi là nói xong. Tiếng giả: đoạn nói là tiếng u to, còn lại là tiếng ồn nền. */
@RunWith(RobolectricTestRunner.class)
@Config(manifest = Config.NONE, sdk = 28)
public class SoundTest {
    /** App khác nói chen vào từ lúc nào tới lúc nào, ms. */
    private final int[] cutIn = {0, 0};

    /** Phần giải thử bảo im bao lâu là đủ, từ lúc nào, ms. */
    private int enough, enoughFrom;
    /** 0 là ra lệnh, 1 là trò chuyện, số lớn là chờ trả lời chừng đó ms. */
    private long kind;

    private Sound kindOf(Sound s) {
        return kind == 0 ? s : kind == 1 ? s.chat() : s.answer(kind);
    }

    /** @param talks các đoạn nói, tính bằng ms: từ, tới, từ, tới... @return nghe bao lâu thì thôi, ms */
    private int heard(final double noise, final int... talks) throws Exception {
        return kindOf(new Sound() {
            private int at;

            @Override int read(short[] buffer) {
                for (int i = 0; i < buffer.length; i++, at++) {
                    double v = noise * Math.sin(at * 0.7);
                    for (int t = 0; t < talks.length; t += 2) if (at / 16 >= talks[t] && at / 16 < talks[t + 1]) v += 0.1 * Math.sin(at * 0.1);
                    buffer[i] = (short) (v * 32767);
                }
                return buffer.length;
            }
        }).listen(new Sound.Level() {
            private int step;

            @Override public void at(float level) { }

            @Override public boolean cutIn() {
                int ms = step++ * 50;
                return ms >= cutIn[0] && ms < cutIn[1];
            }

            @Override public int soFar(float[] all, int length) {
                return length / 16 >= enoughFrom ? enough : 0;
            }
        }).length / 16;
    }

    private static void around(int wanted, int got) {
        assertTrue("muốn chừng " + wanted + ", được " + got, Math.abs(wanted - got) <= 150);
    }

    @Test public void noiLienMotMach() throws Exception {
        around(1500 + 1100, heard(0.002, 500, 1500)); // câu ngắn
        around(2500 + 800, heard(0.002, 500, 2500)); // câu dài thì thôi chờ sớm hơn
    }

    @Test public void ngapNgungGiuaCau() throws Exception {
        around(2500 + 800, heard(0.002, 500, 800, 1700, 2500)); // "mở... cửa sổ trời"
        around(2500 + 800, heard(0.03, 500, 800, 1700, 2500)); // xe chạy ồn
    }

    @Test public void bamRoiMoiNghiCau() throws Exception {
        around(4500 + 1100, heard(0.002, 3500, 4500));
        around(4500, heard(0.002));
    }

    @Test public void appChiDuongNoiChenVao() throws Exception {
        cutIn[0] = 400;
        cutIn[1] = 2_600;
        around(4_500, heard(0.002, 500, 2500)); // chỉ có app chỉ đường nói: coi như chưa ai nói gì
        around(4_100 - 2_200 + 1_100, heard(0.002, 500, 2500, 3200, 4100)); // rồi người lái mới nói: không lẫn lời app kia
    }

    @Test public void khongNgheMai() throws Exception {
        assertEquals(8000, heard(0.002, 500, 60_000), 60);
    }

    /** Nghe đủ một lệnh rồi thì khỏi chờ cho đủ 1,1 giây im. */
    @Test public void ngheDuLenhLaThoi() throws Exception {
        enough = 450;
        enoughFrom = 1_400;
        around(1500 + 450, heard(0.002, 500, 1500));
        around(3000 + 450, heard(0.002, 500, 1500, 1800, 3000)); // ngắt hơi giữa câu thì chưa phải là hết
        enough = -1; // ồn quá, không im hẳn được
        enoughFrom = 2_700;
        around(2_700, heard(0.002, 500, 8000));
    }

    @Test public void troChuyenThiChoLauHon() throws Exception {
        kind = 1;
        around(3000 + 1300, heard(0.002, 500, 3000));
        around(5000 + 1300, heard(0.002, 500, 3000, 4000, 5000)); // ngừng một giây để nghĩ
        around(7000, heard(0.002));
        around(12_000 + 1300, heard(0.002, 500, 12_000));
    }

    @Test public void choTraLoi() throws Exception {
        kind = 3_000;
        around(3_000, heard(0.002));
        around(1_200 + 1_100, heard(0.002, 700, 1_200)); // "đồng ý"
        around(5_500, heard(0.002, 500, 9_000)); // hỏi có một câu mà ai đó cứ nói hoài
    }

    /** Đang nghe mà biết là dạy câu mới thì nới ra liền. */
    @Test public void dangNgheMaNoiRa() throws Exception {
        final Sound[] it = new Sound[1];
        it[0] = new Sound() {
            private int at;

            @Override int read(short[] buffer) {
                for (int i = 0; i < buffer.length; i++, at++) {
                    int ms = at / 16;
                    buffer[i] = (short) (32767 * (0.002 * Math.sin(at * 0.7) + (ms >= 500 && ms < 4_000 || ms >= 5_000 && ms < 11_000 ? 0.1 * Math.sin(at * 0.1) : 0)));
                    if (ms == 2_000) it[0].chat();
                }
                return buffer.length;
            }
        };
        int ms = it[0].listen(new Sound.Level() {
            @Override public void at(float level) { }

            @Override public boolean cutIn() { return false; }
        }).length / 16;
        around(11_000 + 1_300, ms);
    }
}
