package vn.cockpit.keyhook;

import android.system.ErrnoException;
import android.system.OsConstants;

import org.json.JSONException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.security.cert.CertPathValidatorException;
import java.security.cert.CertificateException;

import javax.net.ssl.SSLException;
import javax.net.ssl.SSLHandshakeException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

/** Lỗi nào hiện lên màn hình cũng phải là tiếng Việt thường. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class PlainTest {
    @Test public void networkTroubles() {
        assertEquals("không có mạng", Plain.why(new UnknownHostException("Unable to resolve host \"github.com\": No address associated with hostname")));
        assertEquals("không có mạng", Plain.why(new ConnectException("failed to connect to github.com/140.82.112.3 (port 443)")));
        assertEquals("mạng chậm quá", Plain.why(new SocketTimeoutException("timeout")));
        assertEquals("mạng bị ngắt giữa chừng", Plain.why(new SocketException("Connection reset")));
        assertEquals("mạng bị ngắt giữa chừng", Plain.why(new SSLException("Read error: ssl=0x7b: I/O error during system call, Connection reset by peer")));
        assertEquals("mạng bị ngắt giữa chừng", Plain.why(new IOException("unexpected end of stream on com.android.okhttp.Address@1")));
        assertEquals("mạng trả về thứ lạ, có thể wifi đang bắt đăng nhập", Plain.why(new JSONException("Value <html> of type java.lang.String cannot be converted to JSONObject")));
    }

    /** Xe rút bình là đồng hồ về năm cũ, chứng chỉ nào cũng thành chưa tới ngày. */
    @Test public void wrongClock() {
        SSLHandshakeException e = new SSLHandshakeException("java.security.cert.CertPathValidatorException: Trust anchor for certification path not found.");
        e.initCause(new CertificateException(new CertPathValidatorException("Trust anchor for certification path not found.")));
        assertEquals("không nối an toàn được, xem lại ngày giờ trên máy", Plain.why(e));
    }

    @Test public void fullDiskAndFiles() {
        assertEquals("máy hết chỗ trống", Plain.why(new IOException("write failed: ENOSPC (No space left on device)", new ErrnoException("write", OsConstants.ENOSPC))));
        // Đúng lời Android 9 trả về lúc cài đè app hệ thống, cài app thường, và lúc xin chỗ ghi.
        for (String android : new String[]{"Not enough space on existing volume null for system app com.flyme.auto.keyserver upgrade", "Requested internal only, but not enough space",
                "Failed to allocate 24112484 because only 3145728 allocatable"}) assertEquals(android, "máy hết chỗ trống", Plain.why(new IOException(android)));
        assertEquals("không ghi được file", Plain.why(new FileNotFoundException("/data/x: open failed: EACCES (Permission denied)")));
    }

    @Test public void ownWordsAreKeptAndTheRestIsNamed() {
        assertEquals("loa không chạy", Plain.why(new IOException("bọc ngoài", new Plain.Told("loa không chạy"))));
        assertEquals("lỗi lạ (NullPointerException), thử lại sau", Plain.why(new NullPointerException()));
        assertEquals("lỗi lạ (IllegalStateException), thử lại sau", Plain.why(new IllegalStateException("Cannot create AudioTrack")));
        assertFalse(Plain.why(new IOException((String) null)).contains("null"));
    }

    @Test public void standsAlone() {
        assertEquals("Không có mạng.", Plain.sentence("không có mạng"));
        assertEquals("Bộ nghe bị hỏng. Vào AutoKey, Cài đặt, tải lại.", Plain.sentence("Bộ nghe bị hỏng. Vào AutoKey, Cài đặt, tải lại."));
        assertEquals("", Plain.sentence(""));
    }
}
