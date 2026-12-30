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

    /** @param talks các đoạn nói, tính bằng ms: từ, tới, từ, tới... @return nghe bao lâu thì thôi, ms */
    private int heard(final double noise, final int... talks) throws Exception {
        return new Sound() {
            private int at;

            @Override int read(short[] buffer) {
                for (int i = 0; i < buffer.length; i++, at++) {
                    double v = noise * Math.sin(at * 0.7);
                    for (int t = 0; t < talks.length; t += 2) if (at / 16 >= talks[t] && at / 16 < talks[t + 1]) v += 0.1 * Math.sin(at * 0.1);
                    buffer[i] = (short) (v * 32767);
                }
                return buffer.length;
            }
        }.listen(new Sound.Level() {
            private int step;

            @Override public void at(float level) { }

            @Override public boolean cutIn() {
                int ms = step++ * 50;
                return ms >= cutIn[0] && ms < cutIn[1];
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
}
