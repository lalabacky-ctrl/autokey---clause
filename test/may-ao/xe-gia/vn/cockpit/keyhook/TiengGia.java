package vn.cockpit.keyhook;

import android.os.SystemClock;
import android.provider.Settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Micro GIẢ, chỉ có ở bản giả lập: đọc file tiếng (WAV 16 kHz, một kênh, 16 bit) ghi ở test_tieng, theo đúng nhịp thật.
 * Không ghi gì ở đó thì dùng micro của máy.
 */
final class TiengGia extends Sound {
    private static final int HEADER = 44;
    private byte[] file;
    private int at = HEADER;
    private long begun;

    @Override void open() throws IOException {
        String path = path();
        super.open(); // vẫn mở micro của máy, để thấy đúng cảnh app khác đang giữ micro
        if (path == null || path.isEmpty()) return;
        file = Files.readAllBytes(Paths.get(path));
        begun = SystemClock.elapsedRealtime();
    }

    /** Tiến trình giọng nói không giữ Context nào, hỏi thẳng Android. */
    private static String path() throws IOException {
        try {
            Object app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            return Settings.Global.getString(((android.content.Context) app).getContentResolver(), "test_tieng");
        } catch (ReflectiveOperationException e) {
            throw new IOException(e);
        }
    }

    @Override int read(short[] buffer) {
        if (file == null) return super.read(buffer);
        for (int i = 0; i < buffer.length; i++, at += 2) {
            // Hết file thì im, vẫn có chút tạp âm như micro thật.
            buffer[i] = at + 1 < file.length ? (short) (file[at] & 0xFF | file[at + 1] << 8) : (short) (i % 3 - 1);
        }
        long due = begun + (at - HEADER) / 2 * 1000L / RATE;
        SystemClock.sleep(Math.max(0, due - SystemClock.elapsedRealtime()));
        return buffer.length;
    }
}
