package vn.cockpit.keyhook;

import android.system.ErrnoException;
import android.system.OsConstants;

import org.json.JSONException;

import java.io.EOFException;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.ProtocolException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.security.GeneralSecurityException;
import java.util.regex.Pattern;

import javax.net.ssl.SSLException;

/** Đổi lỗi của Android thành câu ai cũng hiểu để hiện lên màn hình. Câu gốc tiếng Anh chỉ ghi ở logcat. */
final class Plain {
    /** Lỗi do chính app báo, lời đã viết cho người dùng đọc. */
    static class Told extends IOException {
        Told(String words) {
            super(words);
        }

        Told(String words, Throwable cause) {
            super(words, cause);
        }
    }

    static final String NO_NET = "không có mạng";
    static final String NO_ROOM = "máy hết chỗ trống";
    /** Phần cài đặt của Android báo hết chỗ bằng lời, không có mã lỗi. */
    private static final Pattern FULL = Pattern.compile("(?i)enough space|no space left|no room|failed to allocate");

    private Plain() {
    }

    /** @return lý do, viết thường, không có dấu chấm: ghép sau "Chưa tải được: " */
    static String why(Throwable t) {
        for (Throwable e = t; e != null; e = e.getCause()) {
            if (e instanceof Told) return e.getMessage();
            if (e instanceof ErrnoException && ((ErrnoException) e).errno == OsConstants.ENOSPC
                    || e instanceof IOException && FULL.matcher(String.valueOf(e.getMessage())).find()) return NO_ROOM;
            if (e instanceof GeneralSecurityException) return "không nối an toàn được, xem lại ngày giờ trên máy";
            if (e instanceof SocketTimeoutException) return "mạng chậm quá";
            if (e instanceof UnknownHostException || e instanceof ConnectException || e instanceof NoRouteToHostException) return NO_NET;
            if (e instanceof JSONException) return "mạng trả về thứ lạ, có thể wifi đang bắt đăng nhập";
        }
        if (t instanceof FileNotFoundException) return "không ghi được file";
        if (t instanceof SocketException || t instanceof SSLException || t instanceof ProtocolException || t instanceof EOFException
                || t instanceof IOException && String.valueOf(t.getMessage()).contains("end of stream")) return "mạng bị ngắt giữa chừng";
        return "lỗi lạ (" + t.getClass().getSimpleName() + "), thử lại sau";
    }

    /** Cũng lý do đó, viết thành một câu đứng riêng. */
    static String sentence(String why) {
        return why.isEmpty() ? "" : Character.toUpperCase(why.charAt(0)) + why.substring(1) + (why.endsWith(".") ? "" : ".");
    }
}
