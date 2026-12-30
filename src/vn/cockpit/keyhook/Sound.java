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
    /** Nghe lâu nhất chừng này, và chờ người ta mở miệng chừng này. */
    private static final int MAX_MS = 8_000, WAIT_MS = 4_500;
    /** Im chừng này là nói xong. Mới nghe vài tiếng thì chờ lâu hơn: người ta hay ngập ngừng, "mở... cửa sổ trời". */
    private static final int QUIET_MS = 800, QUIET_EARLY_MS = 1_100, EARLY_MS = 1_200;
    /** Mấy nhịp đầu còn dính tiếng bíp. */
    private static final int SKIP_MS = 200;
    /** Trò chuyện thì nói dài hơn ra lệnh, và hay ngừng lại nghĩ. */
    private static final int CHAT_MAX_MS = 20_000, CHAT_WAIT_MS = 7_000, CHAT_QUIET_MS = 1_300;
    /** To gấp mấy lần tiếng ồn nền thì coi là đang nói, và ít nhất phải to chừng này. */
    private static final double LOUDER = 2.2;
    private static final double MIN_LEVEL = 0.006;

    interface Level {
        /** @param level từ 0 tới 1, để vẽ */
        void at(float level);

        /** App khác đang nói chen vào, như chỉ đường. */
        boolean cutIn();
    }

    private AudioRecord record;
    volatile boolean stopped;
    /** Đang trò chuyện chứ không phải ra lệnh. */
    boolean chat;
    /** Micro có đưa tiếng gì về không. Toàn số 0 là app khác đang giữ micro. */
    boolean silent = true;
    /** Có nghe thấy ai nói không. */
    boolean spoke;

    void open() throws IOException {
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        record = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, Math.max(min, RATE * 2));
        if (record.getState() != AudioRecord.STATE_INITIALIZED) throw new IOException("không mở được micro");
        record.startRecording();
        if (record.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IOException("app khác đang giữ micro");
    }

    /** @return số mẫu đã đọc, 0 trở xuống là micro hỏng */
    int read(short[] buffer) {
        return record.read(buffer, 0, buffer.length);
    }

    /** @return cả câu, mỗi mẫu từ -1 tới 1 */
    float[] listen(Level level) throws IOException {
        int most = chat ? CHAT_MAX_MS : MAX_MS, wait = chat ? CHAT_WAIT_MS : WAIT_MS, quiet = chat ? CHAT_QUIET_MS : QUIET_MS;
        float[] all = new float[RATE * (most / 1000) + STEP];
        short[] buffer = new short[STEP];
        int length = 0;
        double floor = 1;
        long begun = SystemClock.elapsedRealtime(), firstVoice = 0, lastVoice = 0;
        int loud = 0;
        while (!stopped) {
            int n = read(buffer);
            if (n <= 0) throw new IOException("micro báo lỗi " + n);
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
                }
            } else {
                loud = 0;
            }
            if (lastVoice == 0 ? ms >= wait : ms - lastVoice >= (lastVoice - firstVoice < EARLY_MS ? Math.max(quiet, QUIET_EARLY_MS) : quiet) || ms >= most) break;
        }
        float[] said = new float[length];
        System.arraycopy(all, 0, said, 0, length);
        return said;
    }

    @Override public void close() {
        if (record != null) record.release();
    }
}
