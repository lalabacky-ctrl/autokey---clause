package vn.cockpit.keyhook;

import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.Executor;

/**
 * Giải thử trong lúc còn đang thu: chữ hiện dần theo lời nói, và nghe đủ ý là thôi, khỏi chờ im thật lâu.
 * Kết quả ở đây chỉ để xem và để liệu lúc ngừng. Nghe xong vẫn giải lại trọn câu rồi mới làm.
 */
abstract class Live {
    /** Hai lần giải cách nhau ít nhất chừng này, và ít nhất gấp đôi lần giải vừa rồi: chip còn phải lo bản đồ. */
    private static final int GAP_MS = 250, TIMES = 2;
    /** Xe chạy ồn thì không bao giờ im hẳn: chừng này mà không nghe thêm chữ nào thì coi là nói xong. Câu chưa ra lệnh gì thì chờ lâu hơn. */
    private static final int SAME_MS = 1_000, SAME_UNSURE_MS = 2_000;

    /** Phải nghe thêm chừng này sau tiếng cuối mới chắc là không cụt chữ. */
    private static final int TAIL_MS = 300;

    private final Executor work;
    private volatile boolean busy, over;
    private volatile long next;
    private volatile String text = "";
    /** Nghe ra câu này từ khúc nào, tới khúc nào vẫn y vậy, tính bằng mẫu. */
    private volatile int since, upTo;
    private volatile int pause;

    /** @param work luồng để giải, khác luồng thu tiếng */
    Live(Executor work) {
        this.work = work;
    }

    /** Giải một khúc tiếng ra chữ. Chạy ở luồng work. */
    abstract String decode(float[] samples) throws IOException;

    /** Nghe ra thêm chữ. Chạy ở luồng work. @return nói tới đây mà im bao lâu (ms) thì coi là xong, 0 là chưa biết */
    abstract int heard(String text);

    /** Xem {@link Sound.Level#soFar}. */
    int soFar(float[] all, final int length) {
        if (!busy && SystemClock.elapsedRealtime() >= next) {
            busy = true;
            final float[] some = Arrays.copyOf(all, length);
            work.execute(new Runnable() {
                @Override public void run() {
                    try {
                        if (!over) decode(some, length);
                    } catch (Throwable t) {
                        Log.w("AutoKey", "không giải thử được", t); // nghe xong giải lại, báo lỗi ở đó
                    } finally {
                        busy = false;
                    }
                }
            });
        }
        if (text.isEmpty()) return 0;
        return (upTo - since) / (Sound.RATE / 1000) >= (pause > 0 && pause < SAME_MS ? SAME_MS : SAME_UNSURE_MS) ? -1 : pause;
    }

    private void decode(float[] some, int length) throws IOException {
        long begun = SystemClock.elapsedRealtime();
        String now = decode(some);
        long end = SystemClock.elapsedRealtime();
        next = end + Math.max(GAP_MS - (end - begun), TIMES * (end - begun));
        if (!now.isEmpty() && !now.equals(text) && !over) {
            since = length;
            upTo = length;
            pause = heard(now);
            text = now;
        } else if (now.equals(text)) upTo = length;
    }

    /** Câu nghe được tới lúc này, nếu lần giải gần nhất đã qua khỏi tiếng nói cuối cùng. @return null là chưa chắc đủ câu */
    String whole(int lastVoiceMs) {
        String now = text;
        return !now.isEmpty() && upTo / (Sound.RATE / 1000) >= lastVoiceMs + TAIL_MS ? now : null;
    }

    /** Thu xong rồi: lần giải nào còn xếp hàng thì bỏ. @return câu nghe được tới lúc đó */
    String end() {
        over = true;
        return text;
    }
}
