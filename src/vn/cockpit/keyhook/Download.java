package vn.cockpit.keyhook;

import java.io.File;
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
        HttpURLConnection http = (HttpURLConnection) new URL(url).openConnection();
        try {
            http.setConnectTimeout(TIMEOUT_MS);
            http.setReadTimeout(TIMEOUT_MS);
            http.setUseCaches(false);
            http.setRequestProperty("User-Agent", "AutoKey"); // để mặc định thì Android khai cả tên đầu máy
            if (accept != null) http.setRequestProperty("Accept", accept);
            http.setRequestProperty("Accept-Encoding", "identity");
            if (http.getResponseCode() != 200) throw new IOException("Máy chủ trả lời " + http.getResponseCode());
            String sha256;
            try (InputStream in = http.getInputStream(); FileOutputStream to = new FileOutputStream(out)) {
                sha256 = copy(in, to, max, progress);
                to.getFD().sync(); // xe tắt máy lúc nào cũng được: có tên file là file đã nằm trọn trong máy
            }
            return sha256;
        } finally {
            http.disconnect();
        }
    }

    /** @return mã SHA-256 của những gì đã chép */
    static String copy(InputStream in, OutputStream out, long max, Progress progress) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        for (int n; (n = in.read(buffer)) > 0; ) {
            total += n;
            if (total > max) throw new IOException("file tải về dài hơn khai báo");
            digest.update(buffer, 0, n);
            out.write(buffer, 0, n);
            if (progress != null) progress.at(total);
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format("%02x", b));
        return hex.toString();
    }
}
