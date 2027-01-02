package vn.cockpit.keyhook;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.media.AudioManager;
import android.media.AudioRecordingConfiguration;
import android.os.Build;
import android.os.Process;
import android.os.UserHandle;
import android.util.Log;

import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineTts;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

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
    private static final int TRIES = 3;

    /**
     * Việc giao cho VoiceService. PREPARE: thiếu gì tải nấy. MORE: đang trò chuyện, nghe câu tiếp. ENOUGH: thôi trò chuyện.
     * TYPED: làm như vừa nói câu này. GREET: lên xe, chào. WAKE: chờ gọi tên, nếu có bật. REMIND: tắt máy mà kính còn mở.
     * SAMPLE: đọc thử một câu cho biết to nhỏ.
     */
    static final String TYPED = "cau_san", GREET = "chao", REMIND = "nhac", LISTEN = "nghe", LOAD = "tai", LOAD_READER = "tai_doc", PREPARE = "lo_san", REPORT = "bao", GEMINI = "gemini", MORE = "nghe_tiep", WAKE = "cho_goi_ten", ENOUGH = "thoi_chuyen", SAMPLE = "doc_thu";

    /** Số của việc hẹn giờ, số lạ kẻo đè mất việc của app hệ thống khác. */
    static final int JOB = 1_263_827_492;
    private static final long RETRY_MS = 30_000;

    static final class Part {
        final String name, source, sha256;
        final long size;

        Part(String name, long size, String sha256) {
            this(name, null, size, sha256);
        }

        /** @param source chỗ tải riêng, null là cùng chỗ với cả bộ */
        Part(String name, String source, long size, String sha256) {
            this.name = name;
            this.source = source;
            this.size = size;
            this.sha256 = sha256;
        }

        /** Cỡ file trên máy, sau khi {@link #fit}. */
        long kept() {
            return name.equals(VOICE) ? size + ABOUT.length : size;
        }

        /**
         * Giọng đọc lấy thẳng của tác giả nên phải sửa hai chỗ thì sherpa-onnx mới đọc đúng:
         * mô hình chưa ghi mình là loại gì, nối thêm mấy dòng đó vào đuôi file;
         * thư viện quên chừa một nhịp ở đầu câu nên cụt mất phụ âm đầu, "bật" nghe ra "vật": cho dấu đầu câu (^) mang số của khoảng trắng (3) thì hết.
         */
        void fit(File file) throws IOException {
            if (!name.equals(VOICE) && !name.equals(SOUNDS)) return;
            try (RandomAccessFile out = new RandomAccessFile(file, "rws")) {
                out.seek(name.equals(VOICE) ? size : "_ 0\n^ ".length());
                out.write(name.equals(VOICE) ? ABOUT : new byte[]{'3'});
            }
        }
    }

    /** Một bộ file phải tải. Địa chỉ ghim đúng một bản: tác giả đổi file thì mã SHA-256 không khớp, máy không dùng nhầm. */
    static final class Kit {
        private final String folder, source;
        private final Part[] parts;

        Kit(String folder, String source, Part... parts) {
            this.folder = folder;
            this.source = source;
            this.parts = parts;
        }

        private File in(Context c, String name) {
            File file = new File(new File(c.getFilesDir(), folder), name), parent = file.getParentFile();
            if (!parent.isDirectory() && !parent.mkdirs()) Log.w(TAG, "không tạo được " + parent);
            return file;
        }

        /** Đã tải đủ chưa. File chỉ mang tên này khi đã đúng mã. */
        boolean ready(Context c) {
            for (Part p : parts) if (in(c, p.name).length() != p.kept()) return false;
            return true;
        }

        void load(Context c, Progress progress) throws IOException {
            File old = in(c, "dang-tai"); // bản 2026122908 về trước tải dở để lại
            if (old.exists() && !old.delete()) Log.w(TAG, "không xóa được " + old);
            long all = 0, before = 0;
            for (Part p : parts) all += p.size;
            for (Part p : parts) {
                if (in(c, p.name).length() != p.kept()) load(c, p, before, all, progress);
                before += p.size;
            }
        }

        private void load(Context c, Part p, final long before, final long all, final Progress progress) throws IOException {
            File part = in(c, p.name + ".dang-tai");
            Download.whole(new String[]{(p.source == null ? source : p.source) + p.name}, null, part, p.size, p.sha256, TRIES, new Download.Progress() {
                @Override public void at(long bytes) { progress.at((int) ((before + bytes) * 100 / all)); }
            });
            p.fit(part);
            if (!part.renameTo(in(c, p.name))) throw new Plain.Told("không ghi được file");
        }

        private static final String OPENING = "dang-mo";
        private static final int BAD_OPENS = 2, HOPELESS = 4;
        static final String HOPELESS_WHY = "đầu máy này không chạy được";

        /**
         * File đủ dung lượng mà ruột hỏng (bộ nhớ xe lỗi) thì thư viện làm sập cả tiến trình, không báo gì.
         * Đếm số lần mở dở: hai lần liền thì bỏ file, tải lại một lần. Tải lại rồi mà vẫn sập thì thôi, xem {@link #hopeless}.
         *
         * @return true là đã bỏ
         */
        private boolean broken(Context c) throws IOException {
            File trying = in(c, OPENING);
            boolean bad = trying.length() == BAD_OPENS;
            if (bad) for (Part p : parts) if (!in(c, p.name).delete()) Log.w(TAG, "không xóa được " + p.name);
            try (FileOutputStream out = new FileOutputStream(trying, true)) {
                out.write(1);
            }
            return bad;
        }

        /** File đúng mà mở lần nào cũng sập: đầu máy này không chạy được. Đừng tự tải lại nữa, tốn mạng của người ta. */
        boolean hopeless(Context c) {
            return in(c, OPENING).length() >= HOPELESS;
        }

        /** Mở được rồi, hoặc người ta bấm "Tải lại": đếm lại từ đầu. */
        void forgive(Context c) {
            File trying = in(c, OPENING);
            if (trying.exists() && !trying.delete()) Log.w(TAG, "không xóa được " + trying);
        }

        private void open(Context c) throws IOException {
            if (hopeless(c)) throw new Plain.Told(HOPELESS_WHY);
            if (!ready(c) || broken(c)) throw new Broken(this);
            library(c);
        }
    }

    private static final String ENCODER = "encoder-epoch-20-avg-10.int8.onnx", DECODER = "decoder-epoch-20-avg-10.int8.onnx",
            JOINER = "joiner-epoch-20-avg-10.int8.onnx", LETTERS = "config.json"; // bảng chữ, tác giả đặt tên như vậy

    static final Kit EAR = new Kit("giong-noi", "https://huggingface.co/hynt/Zipformer-30M-RNNT-6000h/resolve/ad6f873b5f5b6ed083821253a88d81afed2505c4/",
            new Part(LETTERS, 23_238, "ca8171f8bbd516c050b627582f2125c8f5f1f6ed967ab41b0fa9aae2cf61b492"),
            new Part(DECODER, 1_308_690, "b491630c33e76146b7296ab68cee5ae3a8d572732d36a552ee231d4419e06d32"),
            new Part(JOINER, 1_033_417, "7311d2e17b810ecea515d79c71cc4668af8759256a06fa01d27047772320c821"),
            new Part(ENCODER, 27_699_063, "8ef5286dd427eb108055c2ddc1982aa31e544706072d5ea228729292dacade68"));

    private static final String VOICE = "vi_VN-vais1000-medium.onnx", SOUNDS = "tokens.txt", DATA = "espeak-ng-data";

    /** Loại mô hình, kiểu siêu dữ liệu của ONNX (protobuf): mỗi dòng là mục 14, trong đó mục 1 là tên, mục 2 là giá trị. */
    private static final byte[] ABOUT = about("model_type=vits,comment=piper,language=Vietnamese,voice=vi,has_espeak=1,n_speakers=1,sample_rate=22050");

    static byte[] about(String lines) {
        StringBuilder all = new StringBuilder();
        for (String line : lines.split(",")) {
            String[] f = line.split("=");
            String one = "\n" + (char) f[0].length() + f[0] + (char) 18 + (char) f[1].length() + f[1];
            all.append('r').append((char) one.length()).append(one);
        }
        return all.toString().getBytes(StandardCharsets.US_ASCII);
    }

    /** Giọng đọc vais1000 của Piper, lấy thẳng của tác giả, dữ liệu giọng theo CC BY 4.0. Bảng ký hiệu và phần tiếng Việt của espeak-ng thì lấy ở bộ của sherpa-onnx. */
    static final Kit READER = new Kit("giong-doc", "https://huggingface.co/csukuangfj/vits-piper-vi_VN-vais1000-medium/resolve/3d92898cf942406c23330da466a831d3d923c2a2/",
            new Part(SOUNDS, 921, "87c8ef66eae5473ed0cc0366b3964c736ca6c5f676c979522ea31234e47430b9"),
            new Part(DATA + "/phonindex", 39_074, "3ca7b8fa3b42624e4b0f152707e7a39245fce569aa99ea47c055d9e622fcf0c4"),
            new Part(DATA + "/phondata", 550_424, "4e0288957874029a8c3c9f41a8f517ad4bf18127046decbdd4b9d1d6807ce3a3"),
            new Part(DATA + "/phontab", 55_796, "886f3fa402cb0ba73d483aa8ad000af47a6b7cc06293c75a97913fba68a530f6"),
            new Part(DATA + "/lang/aav/vi", 111, "3199c980f9e23a88a2aa693cd631bf4fcb0f3408c4272bc01b7ac0ff8e79d778"),
            new Part(DATA + "/intonations", 2_040, "3f8af65fd3eda9759a10f021d61361c120871f463515229c925995c7f90918cc"),
            new Part(DATA + "/vi_dict", 52_608, "bbf7cab4ba733b2f5d9d3b61eb1194ef745232fa3adebb4bc92456e948cb3722"),
            new Part(VOICE, "https://huggingface.co/rhasspy/piper-voices/resolve/b35e8d70c72a6e090b48d2886a80bce91d8a9593/vi/vi_VN/vais1000/medium/",
                    63_221_984, "0567643f67b8329a46b3f0b549befc58e1e7e21ef558677768068d23a41d8471"));

    interface Progress {
        void at(int percent);
    }

    private Voice() {
    }

    /**
     * Giao việc cho VoiceService. Luôn chạy ở người dùng 0 như phần xử lý phím, kẻo mỗi người dùng tải một bộ.
     */
    static void ask(Context c, String job) throws ReflectiveOperationException {
        start(c, new Intent(job));
    }

    /**
     * Cài xong là xài: còn thiếu bộ nghe, hay giọng đọc nếu đã bật Gemini, thì máy tự tải, khỏi ai phải vào bấm. Mã khóa Gemini
     * chưa thử được thì thử lại.
     * Gọi lúc máy lên, lúc vừa cài, lúc mở AutoKey, và theo hẹn của {@link #remind}.
     *
     * @return true là không còn gì phải làm
     */
    static boolean prepare(Context c) {
        if (canWake(c)) try {
            ask(c, WAKE); // máy vừa lên, hay vừa cài đè: chờ gọi tên lại như cũ
        } catch (ReflectiveOperationException e) {
            Log.w(TAG, "không gọi được phần giọng nói", e);
        }
        if (Config.VOICE_READY.equals(Config.voiceState(c))) Config.giveTalkButton(c); // đã tải từ bản trước mà chưa gán nút nào
        boolean untried = Config.geminiUntried(c) || Config.GEMINI_TRYING.equals(Config.geminiState(c)); // mất mạng, hay máy tắt lúc đang thử mã khóa
        if (!wants(c, EAR) && !wants(c, READER) && !stuck(c, EAR) && !stuck(c, READER) && !untried || !possible(c)) return true;
        try {
            ask(c, PREPARE);
        } catch (ReflectiveOperationException e) {
            Log.w(TAG, "không gọi được phần giọng nói", e);
        }
        return false;
    }

    /**
     * Mở lần nào cũng sập thì phần giọng nói chết trước khi kịp ghi kết quả, Cài đặt hiện "Đang tải 98%" hoài: phải có người ghi lại.
     * Chỉ VoiceService mới được ghi: lần mở thứ tư có thể vẫn đang chạy, và chỉ nó biết.
     */
    static boolean stuck(Context c, Kit kit) {
        return kit.hopeless(c) && state(c, kit).startsWith(Config.VOICE_LOADING);
    }

    /** Chờ gọi tên được chưa: có bật, và đã có bộ nghe. */
    static boolean canWake(Context c) {
        return Config.wakes(c) && Config.VOICE_READY.equals(Config.voiceState(c)) && EAR.ready(c) && !EAR.hopeless(c) && possible(c);
    }

    /** Bộ này đang cần mà chưa dùng được. */
    static boolean missing(Context c, Kit kit) {
        boolean needed = kit == EAR || Config.geminiOn(c) && Config.talks(c);
        return needed && !(Config.VOICE_READY.equals(state(c, kit)) && kit.ready(c)) && !kit.hopeless(c);
    }

    /** Còn thiếu và máy nên tự tải, khỏi đợi ai. Tắt "Tự tải bản mới" là thôi, trừ khi đang tải dở vì có người bấm. */
    static boolean wants(Context c, Kit kit) {
        return missing(c, kit) && (Config.autoUpdate(c) || state(c, kit).startsWith(Config.VOICE_LOADING));
    }

    static String state(Context c, Kit kit) {
        return kit == EAR ? Config.voiceState(c) : Config.readerState(c);
    }

    /**
     * Hẹn Android gọi lại UpdateJob sau nửa phút, rồi một phút, phút rưỡi… cho tới khi đủ đồ: mất mạng, hay app bị tắt
     * giữa chừng, thì vẫn có người nhớ. Đang có hẹn rồi thì thôi, kẻo cứ dời mãi.
     */
    static void remind(Context c) {
        JobScheduler jobs = c.getSystemService(JobScheduler.class);
        if (jobs.getPendingJob(JOB) != null) return;
        try {
            jobs.schedule(new JobInfo.Builder(JOB, new ComponentName(c, UpdateJob.class)).setMinimumLatency(RETRY_MS)
                    .setBackoffCriteria(RETRY_MS, JobInfo.BACKOFF_POLICY_LINEAR).build());
        } catch (IllegalStateException e) { // các app hệ thống dùng chung một mức, app khác hẹn quá nhiều là hết chỗ
            Log.w(TAG, "không hẹn giờ được, chờ máy lên lần sau", e);
        }
    }

    private static void ask(Context c, String job, String name, String value) throws ReflectiveOperationException {
        start(c, new Intent(job).putExtra(name, value));
    }

    private static void start(Context c, Intent i) throws ReflectiveOperationException {
        Context.class.getMethod("startServiceAsUser", Intent.class, UserHandle.class).invoke(c, i.setClass(c, VoiceService.class), KeyHook.handle(0));
    }

    /** Lưu mã khóa Gemini rồi thử luôn. Đi thẳng tới VoiceService, không qua chỗ app khác đọc được. @param key null là tắt */
    static void gemini(Context c, String key) throws ReflectiveOperationException {
        ask(c, GEMINI, "ma", key);
    }

    /** Làm như vừa nói câu này. */
    static void typed(Context c, String words) throws ReflectiveOperationException {
        ask(c, TYPED, "cau", words);
    }

    /** @param degrees ngoài trời bao nhiêu độ, null là không biết */
    static void greet(Context c, Integer degrees) throws ReflectiveOperationException {
        ask(c, GREET, "do", degrees == null ? null : degrees.toString());
    }

    static void remind(Context c, int glass) throws ReflectiveOperationException {
        ask(c, REMIND, "kinh", String.valueOf(glass));
    }

    static void report(Context c, String problem) {
        report(c, problem, null);
    }

    /** Báo lên thẻ giọng nói lệnh vừa rồi ra sao. @param problem null là xe làm xong @param told xe đang ra sao, null là không có gì thêm */
    static void report(Context c, String problem, String told) {
        if (problem != null) Log.i(TAG, "báo: " + problem);
        try {
            start(c, new Intent(REPORT).putExtra("loi", problem).putExtra("xong", told));
        } catch (Throwable t) {
            Log.w(TAG, "không báo lên thẻ được", t);
            if (problem != null) KeyHook.toast(c, problem);
        }
    }

    /** Tên app đang giữ micro, null là không biết ai. Android chỉ cho một app thu tiếng một lúc. */
    static String listener(Context c) {
        try {
            for (AudioRecordingConfiguration one : c.getSystemService(AudioManager.class).getActiveRecordingConfigurations()) {
                int uid = (Integer) AudioRecordingConfiguration.class.getMethod("getClientUid").invoke(one);
                if (uid == Process.myUid()) continue; // chính mình: chung mã với cả hệ thống nên hỏi tên thì Android kể là "android"
                String[] names = c.getPackageManager().getPackagesForUid(uid);
                String label = names == null ? null : Config.appName(c, names[0]);
                return label == null || label.equals(names[0]) ? "app khác" : label;
            }
        } catch (Exception e) {
            Log.w(TAG, "không hỏi được ai đang giữ micro", e);
        }
        return null;
    }

    /** Gemini trả lời thành tiếng được không: bật Gemini, chọn có trò chuyện, và đã tải giọng đọc. */
    static boolean talks(Context c) {
        return Config.geminiOn(c) && Config.talks(c) && Config.VOICE_READY.equals(Config.readerState(c)) && READER.ready(c);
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

    /** Thư viện để nguyên trong APK, Android đọc thẳng từ đó, khỏi chép ra ngoài. */
    private static void library(Context c) {
        System.load(c.getApplicationInfo().sourceDir + "!/assets/" + LIBRARY);
    }

    /** File đủ dung lượng mà mở không được, đã bỏ: phải tải lại. */
    static final class Broken extends Plain.Told {
        final Kit kit;

        Broken(Kit kit) {
            super((kit == EAR ? "Bộ nghe" : "Giọng đọc") + " bị hỏng, đang tải lại. Xong máy sẽ báo.");
            this.kit = kit;
        }
    }

    static OfflineRecognizer open(Context c) throws IOException {
        EAR.open(c);
        OfflineRecognizer opened = new OfflineRecognizer(EAR.in(c, ENCODER).getPath(), EAR.in(c, DECODER).getPath(), EAR.in(c, JOINER).getPath(),
                EAR.in(c, LETTERS).getPath(), 1); // một luồng là đủ nhanh, không tranh máy với bản đồ
        EAR.forgive(c);
        return opened;
    }

    /** Đọc chậm hơn giọng gốc một chút: ngồi trên xe ồn, đọc nhanh nghe không kịp. */
    private static final float SLOWER = 1.12f;

    /** Mở giọng đọc và đọc thử một tiếng, có đọc được mới coi là tốt. */
    static Speaker.Reader openReader(Context c) throws IOException {
        READER.open(c);
        final OfflineTts opened = new OfflineTts(READER.in(c, VOICE).getPath(), READER.in(c, SOUNDS).getPath(), READER.in(c, DATA).getPath(), SLOWER, 2);
        if (opened.read("ừ").length == 0) throw new Plain.Told("giọng đọc không ra tiếng");
        READER.forgive(c);
        return new Speaker.Reader() {
            @Override public int rate() { return opened.rate(); }

            @Override public float[] read(String sentence) { return opened.read(sentence); }

            @Override public void close() { opened.close(); }
        };
    }
}
