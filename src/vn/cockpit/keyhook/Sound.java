package vn.cockpit.keyhook;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.SystemClock;

import java.io.Closeable;
import java.io.IOException;

/** Thu tiếng từ micro của xe cho tới khi người nói xong. */
class Sound implements Closeable {
    static final int RATE = 16_000;
    private static final int STEP = RATE / 20; // 50 ms
    /** Mới nghe vài tiếng thì chờ lâu hơn: người ta hay ngập ngừng, "mở... cửa sổ trời". */
    private static final int QUIET_EARLY_MS = 1_100, EARLY_MS = 1_200;
    /** Mấy nhịp đầu còn dính tiếng bíp. */
    private static final int SKIP_MS = 200;
    /** Đang nói thì ngừng lấy hơi cũng không quá chừng này. */
    private static final int BREATH_MS = 600;
    /** To gấp mấy lần tiếng ồn nền thì coi là đang nói, và ít nhất phải to chừng này. */
    private static final double LOUDER = 2.2;
    private static final double MIN_LEVEL = 0.006;

    interface Level {
        /** @param level từ 0 tới 1, để vẽ */
        void at(float level);

        /** App khác đang nói chen vào, như chỉ đường. */
        boolean cutIn();

        /**
         * Có người đang nói, thu được tới đây rồi. Gọi mỗi nhịp, phải trở về liền.
         *
         * @return im bao lâu nữa thì coi là nói xong (ms), 0 là cứ như thường, dưới 0 là đủ rồi, khỏi nghe nữa
         */
        default int soFar(float[] all, int length) {
            return 0;
        }
    }

    /** Nghe lâu nhất chừng này, chờ người ta mở miệng chừng này, và im chừng này là nói xong (ms). */
    private int most = 8_000, wait = 4_500, quiet = 800;

    private AudioRecord record;
    private int source = MediaRecorder.AudioSource.VOICE_RECOGNITION;
    /** Khúc đã nghe từ trước, xem {@link #ahead}. */
    private short[] before;
    private int used;
    volatile boolean stopped;
    /** Micro có đưa tiếng gì về không. Toàn số 0 là app khác đang giữ micro. */
    boolean silent = true;
    /** Có nghe thấy ai nói không. */
    volatile boolean spoke;
    /** Nghe thêm sau một lệnh: không ai nói gì thì im lặng mà thôi. */
    boolean follow;
    private volatile long lastVoiceAt;
    /** Tiếng nói cuối cùng nằm ở đâu trong câu (ms). */
    volatile int lastVoiceMs;

    /** Trò chuyện thì nói dài hơn ra lệnh, và hay ngừng lại nghĩ. */
    Sound chat() {
        most = 20_000;
        wait = 7_000;
        quiet = 1_100;
        return this;
    }

    /** Chờ câu trả lời, lâu nhất chừng này. */
    Sound answer(long ms) {
        wait = (int) ms;
        most = wait + 2_500;
        return this;
    }

    /** MediaRecorder.AudioSource.HOTWORD, hàm ẩn: ai mở micro cũng lấy lại được, xem {@link Wake}. */
    private static final int HOTWORD = 1999;

    /** Chỉ chờ gọi tên. */
    Sound hotword() {
        source = HOTWORD;
        return this;
    }

    boolean waitsForName() {
        return source == HOTWORD;
    }

    /** Micro đang mở sẵn và đã nghe được khúc này rồi: lát nữa nghe tiếp thì tính luôn nó. */
    void ahead(short[] heard) {
        before = heard;
    }

    /** Nói luôn lệnh theo tiếng gọi, micro mở sẵn rồi. */
    boolean begun() {
        return before != null;
    }

    /** Số phiên thu, 0 là chưa mở. */
    int session() {
        return record == null ? 0 : record.getAudioSessionId();
    }

    /** Vừa làm xong một lệnh, nghe thêm một chút xem có nói tiếp không. */
    Sound follow() {
        follow = true;
        wait = 3_500;
        most = 7_000;
        return this;
    }

    /** Nghe suốt lúc máy đang đọc, chờ người ta bảo thôi. */
    Sound whole() {
        most = wait = 60_000;
        return this;
    }

    /** Đang có người nói dở. */
    boolean talking() {
        return spoke && SystemClock.elapsedRealtime() - lastVoiceAt < BREATH_MS;
    }

    void open() throws IOException {
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        record = new AudioRecord(source, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, Math.max(min, RATE * (waitsForName() ? 4 : 2))); // chờ gọi tên thì vừa nghe vừa giải, phải chứa được lâu hơn
        if (record.getState() != AudioRecord.STATE_INITIALIZED) throw new Plain.Told("không mở được micro");
        record.startRecording();
        if (record.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new Plain.Told("app khác đang giữ micro");
    }

    /** @return số mẫu đã đọc, 0 trở xuống là micro hỏng */
    int read(short[] buffer) {
        return record.read(buffer, 0, buffer.length);
    }

    private int next(short[] buffer) {
        if (before == null || used >= before.length) return read(buffer);
        int n = Math.min(buffer.length, before.length - used);
        System.arraycopy(before, used, buffer, 0, n);
        used += n;
        return n;
    }

    /** @return cả câu, mỗi mẫu từ -1 tới 1 */
    float[] listen(Level level) throws IOException {
        float[] all = new float[RATE / 1000 * most + STEP];
        short[] buffer = new short[STEP];
        int length = 0;
        double floor = 1;
        long begun = SystemClock.elapsedRealtime(), firstVoice = 0, lastVoice = 0;
        int loud = 0;
        while (!stopped) {
            int n = next(buffer);
            if (n <= 0) throw new Plain.Told("micro báo lỗi " + n);
            if (level.cutIn()) { // đừng lấy lời của app chỉ đường làm lời người lái: bỏ khúc này, chờ nó nói xong
                begun += n * 1000L / RATE;
                silent = false;
                continue;
            }
            if (length + n > all.length) break;
            double power = 0;
            for (int i = 0; i < n; i++) {
                if (buffer[i] != 0) silent = false;
                float v = buffer[i] / 32768f;
                all[length + i] = v;
                power += v * v;
            }
            length += n;
            int ms = length / (RATE / 1000);
            // Micro không đưa gì về mà cũng không báo lỗi: đừng chờ mãi.
            if (SystemClock.elapsedRealtime() - begun > most + 2_000) break;
            if (ms <= SKIP_MS) continue;
            double now = Math.sqrt(power / n);
            // Nền tụt xuống thì theo ngay, dâng lên thì theo từ từ, kẻo lấy tiếng nói làm nền.
            floor = now < floor ? now : floor * 1.01;
            level.at((float) Math.min(1, now * 5));
            if (now > Math.max(MIN_LEVEL, floor * LOUDER)) {
                if (++loud >= 2) {
                    lastVoice = ms;
                    if (firstVoice == 0) firstVoice = ms;
                    spoke = true;
                    lastVoiceAt = SystemClock.elapsedRealtime();
                    lastVoiceMs = ms;
                }
            } else {
                loud = 0;
            }
            int enough = spoke ? level.soFar(all, length) : 0;
            if (enough == 0) enough = lastVoice - firstVoice < EARLY_MS ? Math.max(quiet, QUIET_EARLY_MS) : quiet;
            if (lastVoice == 0 ? ms >= wait : ms - lastVoice >= enough || ms >= most) break;
        }
        float[] said = new float[length];
        System.arraycopy(all, 0, said, 0, length);
        return said;
    }

    @Override public void close() {
        if (record != null) record.release();
    }
}
