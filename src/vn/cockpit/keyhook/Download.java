package vn.cockpit.keyhook;

import android.util.Log;

import java.io.EOFException;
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
    private static final String TAG = "AutoKey";
    private static final int TIMEOUT_MS = 20_000, BUFFER = 64 * 1024;
    /** Tải xong phải còn dư chừng này cho xe: bộ nhớ đầy tới byte cuối thì app nào cũng lỗi. */
    private static final long SPARE_BYTES = 20 << 20;
    private static final String WRONG = "file tải về không đúng";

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

    /**
     * Tải cho bằng được một file đã biết trước cỡ và mã. Xe chạy ngoài đường, sóng đứt hoài: khúc nào tải được thì giữ, còn
     * nhích thêm được là còn tải tiếp. Không xong thì khúc đó nằm lại cho lần sau, chỉ bỏ khi sai ruột hoặc máy hết chỗ.
     *
     * @param urls  những chỗ có file này, chỗ trước không được thì tới chỗ sau
     * @param tries chừng này lần liền không nhích được chút nào thì thôi
     */
    static void whole(String[] urls, String accept, File part, long size, String sha256, int tries, Progress progress) throws IOException {
        long most = part.length();
        for (int n = 1; ; n++) {
            String url = urls[(n - 1) % urls.length];
            try {
                long room = part.getParentFile().getUsableSpace(); // 0 là máy không cho hỏi: cứ tải, hết chỗ thật thì lúc ghi sẽ báo
                if (room > 0 && room < size - part.length() + SPARE_BYTES) throw new Plain.Told(Plain.NO_ROOM);
                if (get(url, accept, part, size, true, progress).equals(sha256)) return;
                drop(part);
                throw new Plain.Told(WRONG);
            } catch (IOException e) {
                Log.w(TAG, "không tải được " + url + ", lần " + n, e);
                if (Plain.NO_ROOM.equals(Plain.why(e))) drop(part); // trả chỗ lại cho máy
                if (part.length() > most) {
                    most = part.length();
                    n = 0;
                }
                if (n == tries) throw e;
            }
        }
    }

    private static void drop(File part) {
        if (part.exists() && !part.delete()) Log.w(TAG, "không xóa được " + part);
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
            long from = code == 206 ? have : 0, more = http.getContentLengthLong(); // 200: chỗ này không cho tải tiếp, nó đưa lại từ đầu
            if (resume && more >= 0 && from + more != max) throw new Plain.Told(WRONG); // trang báo lỗi, hay file đã đổi: đừng ghi vào khúc đang tải dở
            try (InputStream in = http.getInputStream(); FileOutputStream to = new FileOutputStream(out, have > 0)) {
                skip(in, have - from);
                copy(in, to, have, max, digest, progress);
                to.getFD().sync(); // xe tắt máy lúc nào cũng được: có tên file là file đã nằm trọn trong máy
            }
            if (resume && out.length() < max) throw new EOFException("mới được " + out.length() + " trên " + max); // có khi đứt mà không ai báo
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

    private static void skip(InputStream in, long bytes) throws IOException {
        byte[] buffer = new byte[BUFFER];
        for (int n; bytes > 0; bytes -= n) {
            n = in.read(buffer, 0, (int) Math.min(bytes, BUFFER));
            if (n <= 0) throw new EOFException();
        }
    }

    /** @param out null là chỉ tính mã */
    private static void copy(InputStream in, OutputStream out, long total, long max, MessageDigest digest, Progress progress) throws IOException {
        byte[] buffer = new byte[BUFFER];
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
