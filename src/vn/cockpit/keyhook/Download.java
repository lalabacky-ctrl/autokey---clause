package vn.cockpit.keyhook;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Tải file về máy, vừa tải vừa tính mã SHA-256 để đối chiếu. */
final class Download {
    private static final int TIMEOUT_MS = 20_000;
    static final String WRONG = "file tải về không đúng";

    interface Progress {
        void at(long bytes);
    }

    private Download() {
    }

    /**
     * @param accept gửi trong tiêu đề Accept, null là không gửi
     * @param max    dài hơn chừng này thì bỏ
     * @return mã SHA-256 của file đã tải
     */
    static String get(String url, String accept, File out, long max, Progress progress) throws IOException {
        return get(url, accept, out, max, false, progress);
    }

    /** @param resume lần trước tải dở thì tải tiếp khúc còn lại, khỏi tốn mạng lần nữa: max phải là đúng cỡ của file */
    static String get(String url, String accept, File out, long max, boolean resume, Progress progress) throws IOException {
        MessageDigest digest = sha256();
        long have = resume && out.length() <= max ? out.length() : 0;
        if (have > 0) {
            try (InputStream in = new FileInputStream(out)) {
                copy(in, null, 0, max, digest, null);
            }
            if (have == max) return hex(digest);
        }
        HttpURLConnection http = (HttpURLConnection) new URL(url).openConnection();
        try {
            if (have > 0) http.setRequestProperty("Range", "bytes=" + have + "-");
            http.setConnectTimeout(TIMEOUT_MS);
            http.setReadTimeout(TIMEOUT_MS);
            http.setUseCaches(false);
            http.setRequestProperty("User-Agent", "AutoKey"); // để mặc định thì Android khai cả tên đầu máy
            if (accept != null) http.setRequestProperty("Accept", accept);
            http.setRequestProperty("Accept-Encoding", "identity");
            int code = http.getResponseCode();
            if (code != 200 && (code != 206 || have == 0)) throw new Plain.Told("máy chủ trả lời " + code);
            if (code == 200) { // không cho tải tiếp
                have = 0;
                digest.reset();
            }
            try (InputStream in = http.getInputStream(); FileOutputStream to = new FileOutputStream(out, have > 0)) {
                copy(in, to, have, max, digest, progress);
                to.getFD().sync(); // xe tắt máy lúc nào cũng được: có tên file là file đã nằm trọn trong máy
            }
            return hex(digest);
        } finally {
            http.disconnect();
        }
    }

    /** @return mã SHA-256 của những gì đã chép */
    static String copy(InputStream in, OutputStream out, long max, Progress progress) throws IOException {
        MessageDigest digest = sha256();
        copy(in, out, 0, max, digest, progress);
        return hex(digest);
    }

    /** @param out null là chỉ tính mã */
    private static void copy(InputStream in, OutputStream out, long total, long max, MessageDigest digest, Progress progress) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        for (int n; (n = in.read(buffer)) > 0; ) {
            total += n;
            if (total > max) throw new Plain.Told(WRONG);
            digest.update(buffer, 0, n);
            if (out != null) out.write(buffer, 0, n);
            if (progress != null) progress.at(total);
        }
    }

    private static MessageDigest sha256() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    private static String hex(MessageDigest digest) {
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format("%02x", b));
        return hex.toString();
    }
}
