package vn.cockpit.keyhook;

import android.content.Context;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.os.Build;
import android.os.Process;
import android.os.UserHandle;
import android.util.Log;

import com.k2fsa.sherpa.onnx.OfflineRecognizer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Bộ nhận giọng tiếng Việt, chạy ngay trên máy: tiếng nói không gửi đi đâu.
 *
 * Thư viện nằm sẵn trong APK, còn mô hình (30 MB) thì ai dùng mới tải, một lần. Mô hình là Zipformer-30M-RNNT-6000h của
 * hynt, giấy phép CC BY-NC-ND 4.0: dùng miễn phí thì được, không được bán kèm. Vì vậy máy tải thẳng từ trang của tác giả,
 * không chép lại vào kho này.
 */
final class Voice {
    private static final String TAG = "AutoKey";
    /** Để trong assets chứ không để trong lib/: đầu máy đời khác loại chip vẫn cài được AutoKey, chỉ không có phần này. */
    private static final String LIBRARY = "autokey/" + Build.SUPPORTED_ABIS[0] + "/libsherpa-onnx-jni.so";
    /** Ghim đúng một bản: tác giả đổi file thì mã SHA-256 không khớp, máy không dùng nhầm. */
    private static final String SOURCE =
            "https://huggingface.co/hynt/Zipformer-30M-RNNT-6000h/resolve/ad6f873b5f5b6ed083821253a88d81afed2505c4/";
    private static final Part ENCODER = new Part("encoder-epoch-20-avg-10.int8.onnx", 27_699_063,
            "8ef5286dd427eb108055c2ddc1982aa31e544706072d5ea228729292dacade68");
    private static final Part DECODER = new Part("decoder-epoch-20-avg-10.int8.onnx", 1_308_690,
            "b491630c33e76146b7296ab68cee5ae3a8d572732d36a552ee231d4419e06d32");
    private static final Part JOINER = new Part("joiner-epoch-20-avg-10.int8.onnx", 1_033_417,
            "7311d2e17b810ecea515d79c71cc4668af8759256a06fa01d27047772320c821");
    /** Bảng chữ. Tác giả đặt tên là config.json. */
    private static final Part TOKENS = new Part("config.json", 23_238,
            "ca8171f8bbd516c050b627582f2125c8f5f1f6ed967ab41b0fa9aae2cf61b492");
    private static final Part[] PARTS = {TOKENS, DECODER, JOINER, ENCODER};
    private static final int TRIES = 3;

    /** Việc giao cho VoiceService. */
    static final String LISTEN = "nghe", LOAD = "tai", REPORT = "bao", GEMINI = "gemini";

    private static final class Part {
        final String name, sha256;
        final long size;

        Part(String name, long size, String sha256) {
            this.name = name;
            this.size = size;
            this.sha256 = sha256;
        }

        File in(Context c) {
            return new File(folder(c), name);
        }
    }

    private static final int BAD_OPENS = 2;

    interface Progress {
        void at(int percent);
    }

    private Voice() {
    }

    /**
     * Giao việc cho VoiceService. Luôn chạy ở người dùng 0 như phần xử lý phím, kẻo mỗi người dùng tải một bộ.
     */
    static void ask(Context c, String job) throws ReflectiveOperationException {
        Intent i = new Intent(job).setClass(c, VoiceService.class);
        Context.class.getMethod("startServiceAsUser", Intent.class, UserHandle.class).invoke(c, i, KeyHook.handle(0));
    }

    /** Lưu mã khóa Gemini rồi thử luôn. Đi thẳng tới VoiceService, không qua chỗ app khác đọc được. @param key null là tắt */
    static void gemini(Context c, String key) throws ReflectiveOperationException {
        Intent i = new Intent(GEMINI).setClass(c, VoiceService.class).putExtra("ma", key);
        Context.class.getMethod("startServiceAsUser", Intent.class, UserHandle.class).invoke(c, i, KeyHook.handle(0));
    }

    /** Báo lên thẻ giọng nói lệnh vừa rồi ra sao. @param problem null là xe làm xong */
    static void report(Context c, String problem) {
        if (problem != null) Log.i(TAG, "báo: " + problem);
        try {
            Intent i = new Intent(REPORT).setClass(c, VoiceService.class).putExtra("loi", problem);
            Context.class.getMethod("startServiceAsUser", Intent.class, UserHandle.class).invoke(c, i, KeyHook.handle(0));
        } catch (Throwable t) {
            Log.w(TAG, "không báo lên thẻ được", t);
            if (problem != null) KeyHook.toast(c, problem);
        }
    }

    private static File folder(Context c) {
        File folder = new File(c.getFilesDir(), "giong-noi");
        if (!folder.isDirectory() && !folder.mkdirs()) Log.w(TAG, "không tạo được " + folder);
        return folder;
    }

    /** Mô hình đã tải đủ chưa. File chỉ mang tên này khi đã đúng mã. */
    static boolean ready(Context c) {
        for (Part p : PARTS) if (p.in(c).length() != p.size) return false;
        return true;
    }

    /** Trong APK có thư viện cho loại chip này không: chip ARM đời 64 bit thì có. */
    static boolean possible(Context c) {
        if (!Process.is64Bit()) return false;
        try (AssetFileDescriptor library = c.getAssets().openFd(LIBRARY)) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    static void load(Context c, Progress progress) throws IOException {
        long all = 0, before = 0;
        for (Part p : PARTS) all += p.size;
        for (Part p : PARTS) {
            if (p.in(c).length() != p.size) load(c, p, before, all, progress);
            before += p.size;
        }
    }

    private static void load(Context c, Part p, final long before, final long all, final Progress progress) throws IOException {
        File part = new File(folder(c), "dang-tai");
        for (int n = 1; ; n++) {
            try {
                String sha256 = Download.get(SOURCE + p.name, null, part, p.size, new Download.Progress() {
                    @Override public void at(long bytes) { progress.at((int) ((before + bytes) * 100 / all)); }
                });
                if (!sha256.equals(p.sha256)) throw new IOException("file tải về không đúng");
                if (!part.renameTo(p.in(c))) throw new IOException("không ghi được file");
                return;
            } catch (IOException e) {
                Log.w(TAG, "không tải được " + p.name + ", lần " + n, e);
                if (!part.delete()) Log.w(TAG, "không xóa được " + part);
                if (n == TRIES) throw e;
            }
        }
    }

    /** Mở bộ nhận giọng. Thư viện để nguyên trong APK, Android đọc thẳng từ đó, khỏi chép ra ngoài. */
    static OfflineRecognizer open(Context c) throws IOException {
        // File đủ dung lượng mà ruột hỏng (bộ nhớ xe lỗi) thì thư viện làm sập cả tiến trình, không báo gì.
        // Đếm số lần mở dở: hai lần liền thì bỏ file, để người dùng tải lại được.
        File trying = new File(folder(c), "dang-mo");
        if (trying.length() >= BAD_OPENS) {
            for (Part p : PARTS) if (!p.in(c).delete()) Log.w(TAG, "không xóa được " + p.name);
            if (!trying.delete()) Log.w(TAG, "không xóa được " + trying);
            Config.setVoiceState(c, "");
            throw new IOException("Bộ nghe bị hỏng. Vào AutoKey, Cài đặt, tải lại.");
        }
        try (FileOutputStream out = new FileOutputStream(trying, true)) {
            out.write(1);
        }
        OfflineRecognizer opened = load(c);
        if (!trying.delete()) Log.w(TAG, "không xóa được " + trying);
        return opened;
    }

    private static OfflineRecognizer load(Context c) {
        System.load(c.getApplicationInfo().sourceDir + "!/assets/" + LIBRARY);
        return new OfflineRecognizer(ENCODER.in(c).getPath(), DECODER.in(c).getPath(), JOINER.in(c).getPath(),
                TOKENS.in(c).getPath(), 1); // một luồng là đủ nhanh, không tranh máy với bản đồ
    }
}
