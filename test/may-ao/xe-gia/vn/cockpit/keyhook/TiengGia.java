package vn.cockpit.keyhook;

import android.os.SystemClock;
import android.provider.Settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * Micro GIẢ, chỉ có ở bản giả lập: đọc file tiếng (WAV 16 kHz, một kênh, 16 bit) ghi ở test_tieng, theo đúng nhịp thật.
 * Nhiều file cách nhau bằng dấu | là mỗi lần nghe một file, "-" là im lặng. Không ghi gì ở đó thì dùng micro của máy.
 */
final class TiengGia extends Sound {
    private static final int HEADER = 44;
    private byte[] file;
    private int at = HEADER;
    private long begun;
    /** Ghi đường dẫn ở cài đặt nào: test_tieng là nghe lệnh, test_tiep là nghe thêm sau lệnh, test_chen là nghe chen lúc máy đọc. */
    private final String where;

    TiengGia(String where) { this.where = where; }

    @Override void open() throws IOException {
        String path = path();
        super.open(); // vẫn mở micro của máy, để thấy đúng cảnh app khác đang giữ micro
        if (path == null || path.isEmpty()) return;
        file = path.equals("-") ? new byte[0] : Files.readAllBytes(Paths.get(path));
        begun = SystemClock.elapsedRealtime();
    }

    /** Tiến trình giọng nói không giữ Context nào, hỏi thẳng Android. */
    private String path() throws IOException {
        try {
            Object app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            return next((android.content.Context) app, where);
        } catch (ReflectiveOperationException e) {
            throw new IOException(e);
        }
    }

    /** Lấy phần đầu, để dành phần còn lại cho lần sau. Còn đúng một phần thì dùng hoài. */
    static String next(android.content.Context app, String name) {
        String all = Settings.Global.getString(app.getContentResolver(), name);
        int cut = all == null ? -1 : all.indexOf('|');
        if (cut < 0) return all;
        Settings.Global.putString(app.getContentResolver(), name, all.substring(cut + 1));
        return all.substring(0, cut);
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
