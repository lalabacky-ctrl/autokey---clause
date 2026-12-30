package vn.cockpit.keyhook;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.PixelFormat;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.WindowManager;

import com.k2fsa.sherpa.onnx.OfflineRecognizer;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Ra lệnh bằng giọng nói: nghe một câu, đoán là lệnh gì rồi nhờ phần xử lý phím làm.
 *
 * Chạy ở tiến trình riêng: thư viện nhận giọng là mã máy, lỡ sập thì chỉ mất phần này, nút vô lăng vẫn chạy.
 * Rảnh một lúc thì tắt hẳn để trả bộ nhớ cho máy.
 */
public class VoiceService extends Service {
    private static final String TAG = "AutoKey";
    /** Để sẵn chừng này cho lần bấm sau nhanh, rồi tắt. */
    private static final long IDLE_MS = 5 * 60_000;
    /** Thẻ kết quả nằm lại chừng này. */
    private static final long SHOW_MS = 2_500;
    /** Chờ đồng ý chừng này. */
    private static final long ASK_MS = 6_000;
    /** Sớm hơn chừng này thì chưa ai kịp đọc câu hỏi. */
    private static final long READ_MS = 1_000;
    /** Lời báo không được, hay còn phải chờ gì, thì để lâu hơn cho kịp đọc. */
    private static final long SHOW_LONG_MS = 4_000;
    /** Chờ xe trả lời lâu hơn chừng này thì cất thẻ. Xe báo sau thì hiện lại. */
    private static final long WORK_MS = 9_000;
    /** Bấm thôi rồi mà chừng này chưa dọn xong là micro hoặc loa treo: tắt hẳn phần này, lần bấm sau nó chạy lại từ đầu. */
    private static final long STUCK_MS = 8_000;
    /** Đang trò chuyện mà làm xong một lệnh thì chừng này sau nghe tiếp. Lệnh không được thì lâu hơn, còn kịp đọc. */
    private static final long NEXT_MS = 1_000, NEXT_FAIL_MS = 2_500;
    /** Đang nghe hay đang đọc thì chừng này xem lại một lần coi có điện thoại gọi tới không. */
    private static final long CALL_CHECK_MS = 500;
    /** App khác nói chen vào thì chờ nó chừng này thôi, lâu hơn là nó quên trả tiếng lại. */
    private static final long CUT_IN_MS = 10_000;
    /** Đang trò chuyện mà câu dài hơn chừng này chữ thì để Gemini hiểu, đừng vớ vài chữ giống lệnh trong câu chuyện. */
    private static final int WORDY = 8;
    /** Làm mấy việc này là đang trò chuyện vẫn nói tiếp được. Việc khác thì thôi: người lái đang muốn xem hay nghe thứ khác. */
    private static final List<String> SMALL = Arrays.asList(Config.SAY_LOUDER, Config.SAY_QUIETER, Config.SAY_CAMERA_OFF);
    /** Gợi ý lúc đang nghe, mỗi lần một câu. */
    private static final String[] HINTS = {"bật điều hòa", "hai mươi bốn độ", "hạ kính một nửa", "mở YouTube", "bài kế", "nóng quá", "mở camera"};
    private static int hint;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final ExecutorService ear = Executors.newSingleThreadExecutor();
    private OfflineRecognizer recognizer;
    private Sound sound;
    /** Đang tải bộ nào, và bộ nào có người đang chờ: hỏng thì phải báo. Máy tự tải mà hỏng thì im, lát nữa thử lại. */
    private final Set<Voice.Kit> loading = new CopyOnWriteArraySet<>(), awaited = new CopyOnWriteArraySet<>();

    /** Mã khóa mới mà Google chê thì chừng này mới tin là hỏng, trong lúc đó cứ lâu lâu hỏi lại. */
    private static final long NEW_KEY_MS = 75_000, NEW_KEY_GAP_MS = 6_000;
    /** Lần thử mã khóa Gemini đang chạy, null là không có. Gửi mã khác hay bấm tắt thì lần trước thôi, khỏi giẫm lên lần sau. */
    private volatile Object trying;
    private Speaker.Reader reader;
    private final Object readerLock = new Object(), recognizerLock = new Object();
    /** Đang trò chuyện với Gemini: xong câu này thì tự nghe câu tiếp. */
    private volatile boolean chatting;
    /** Mấy câu gần nhất, để Gemini biết đang nói tới đâu. Mất khi phần này tự tắt. */
    private final List<Gemini.Turn> turns = new CopyOnWriteArrayList<>();
    /** Mấy câu đó nói lúc nó mang tên gì, vai gì, văn phong nào. */
    private String turnsRole = "";
    private AudioFocusRequest held;
    private final Runnable more = new Runnable() {
        @Override public void run() {
            if (chatting) sendBroadcast(KeyHook.command(VoiceService.this, Voice.MORE));
        }
    };

    /** Lệnh đang chờ người lái bấm nút đồng ý. */
    private Phrases.Command asking;
    private long askedAt;
    private final Runnable forget = new Runnable() {
        @Override public void run() {
            main.removeCallbacks(this);
            if (asking == null) return;
            asking = null;
            if (chatting) next(0);
        }
    };

    private VoiceCard card;

    private final Runnable quit = new Runnable() {
        @Override public void run() {
            if (!loading.isEmpty() || sound != null || trying != null) return;
            stopSelf();
            Process.killProcess(Process.myPid()); // thư viện giữ cả trăm MB, chỉ tắt hẳn mới trả lại
        }
    };
    private final Runnable hide = new Runnable() {
        @Override public void run() {
            if (card == null) return;
            card.leave();
            main.postDelayed(remove, VoiceCard.LEAVE_MS);
        }
    };
    private final Runnable remove = new Runnable() {
        @Override public void run() {
            if (card == null) return;
            getSystemService(WindowManager.class).removeViewImmediate(card);
            card = null;
        }
    };

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        main.removeCallbacks(quit);
        try {
            if (intent != null && Voice.LOAD.equals(intent.getAction())) tapped(Voice.EAR);
            else if (intent != null && Voice.LOAD_READER.equals(intent.getAction())) tapped(Voice.READER);
            else if (intent != null && Voice.PREPARE.equals(intent.getAction())) prepare();
            else if (intent != null && Voice.LISTEN.equals(intent.getAction())) listen();
            else if (intent != null && Voice.MORE.equals(intent.getAction())) { if (chatting && sound == null && asking == null) listen(); }
            else if (intent != null && Voice.ENOUGH.equals(intent.getAction())) enough();
            else if (intent != null && Voice.REPORT.equals(intent.getAction())) report(intent.getStringExtra("loi"));
            else if (intent != null && Voice.GEMINI.equals(intent.getAction())) setGemini(intent.getStringExtra("ma"));
        } catch (Throwable t) {
            Log.w(TAG, "lỗi phần giọng nói", t);
            finish(VoiceCard.FAIL, "Giọng nói bị lỗi", Plain.sentence(Plain.why(t)));
        }
        rest();
        return START_NOT_STICKY;
    }

    private void rest() {
        main.removeCallbacks(quit);
        main.postDelayed(quit, IDLE_MS);
    }

    // ---------------- tải mô hình ----------------

    private void state(Voice.Kit kit, String state) {
        if (kit == Voice.EAR) Config.setVoiceState(this, state);
        else Config.setReaderState(this, state);
    }

    /** Có người bấm "Tải về", "Tải lại". */
    private void tapped(Voice.Kit kit) {
        kit.forgive(this);
        load(kit, true);
    }

    /** Không ai bấm, máy tự lo: thiếu gì tải nấy. */
    private void prepare() {
        for (Voice.Kit kit : new Voice.Kit[]{Voice.EAR, Voice.READER}) {
            if (Voice.wants(this, kit)) load(kit, false);
            else if (Voice.stuck(this, kit) && !loading.contains(kit)) state(kit, Config.VOICE_FAILED + Voice.Kit.HOPELESS_WHY);
        }
        if (trying == null && (Config.geminiUntried(this) || Config.GEMINI_TRYING.equals(Config.geminiState(this)))) setGemini("");
    }

    /** Tải ở luồng riêng, trong lúc đó việc khác vẫn chạy. @param asked có người đang chờ */
    private void load(final Voice.Kit kit, boolean asked) {
        if (asked) awaited.add(kit);
        if (!loading.add(kit)) return;
        Voice.remind(this); // hẹn trước một lần gọi lại: phần này bị tắt giữa chừng thì vẫn có người nhớ
        // Đang hiện "35%" hay "không có mạng" thì để nguyên tới lúc tải được thêm, khỏi nhảy tới nhảy lui.
        String before = Voice.state(this, kit);
        if (!before.startsWith(Config.VOICE_LOADING) && (asked || !before.startsWith(Config.VOICE_FAILED))) state(kit, Config.VOICE_LOADING + 0);
        new Thread("tai-giong-noi") {
            @Override public void run() {
                load(kit);
                main.post(new Runnable() {
                    @Override public void run() {
                        loading.remove(kit);
                        rest();
                    }
                });
            }
        }.start();
    }

    private void load(final Voice.Kit kit) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        String end;
        boolean ear = kit == Voice.EAR;
        try {
            if (!Voice.possible(this)) throw new Plain.Told("loại chip này không chạy được");
            kit.load(this, new Voice.Progress() {
                private int last;

                @Override public void at(int percent) {
                    if (percent < last + 2) return; // ghi thưa thôi, mỗi lần ghi là cả máy chép lại file cài đặt
                    last = percent;
                    state(kit, Config.VOICE_LOADING + percent);
                }
            });
            if (ear) recognizer(); // mở thử luôn: máy không chạy được thì biết ngay từ bây giờ
            else reader();
            if (ear) Config.giveTalkButton(this);
            end = Config.VOICE_READY;
        } catch (Throwable t) {
            Log.w(TAG, "không chuẩn bị được giọng nói", t);
            end = Config.VOICE_FAILED + Plain.why(t);
        }
        state(kit, end);
        boolean ready = Config.VOICE_READY.equals(end);
        String how = Config.howToTalk(this);
        final String told = !ready ? "Chưa tải được " + (ear ? "bộ nghe: " : "giọng đọc: ") + end.substring(Config.VOICE_FAILED.length())
                : !ear ? "Gemini trả lời thành tiếng được rồi"
                : how == null ? "Giọng nói đã sẵn sàng" : how + " rồi nói, ví dụ “bật điều hòa”, “mở YouTube”";
        if (awaited.remove(kit) || ready) main.post(new Runnable() { // tải lâu, người ta có thể đã qua app khác
            @Override public void run() { KeyHook.say(VoiceService.this, told); }
        });
    }

    private OfflineRecognizer recognizer() throws IOException {
        synchronized (recognizerLock) {
            if (recognizer == null) recognizer = Voice.open(this);
            return recognizer;
        }
    }

    private Speaker.Reader reader() throws IOException {
        synchronized (readerLock) {
            if (reader == null) reader = fakeReader();
            if (reader == null) reader = Voice.openReader(this);
            return reader;
        }
    }

    // ---------------- trò chuyện ----------------

    /** Chừng này nữa thì nghe câu tiếp. Đi vòng qua phần xử lý phím: chỉ nó biết xe có đang lùi, có đang gọi điện không. */
    private void next(long delay) {
        main.removeCallbacks(more);
        main.postDelayed(more, delay);
    }

    private void enough() {
        main.removeCallbacks(more);
        if (!chatting) return;
        chatting = false;
        free();
        finish(VoiceCard.INFO, OVER, "");
    }

    /** Đang trò chuyện thì giữ luôn, kẻo nhạc cứ phát lên rồi lại tắt giữa hai câu. */
    private synchronized void hold() {
        if (held != null) return;
        held = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setOnAudioFocusChangeListener(others, main).build();
        getSystemService(AudioManager.class).requestAudioFocus(held); // nhạc tạm ngưng, kẻo micro nghe toàn tiếng nhạc
    }

    /** Trả tiếng lại cho nhạc, trừ khi còn đang trò chuyện. */
    private synchronized void free() {
        if (held == null || chatting) return;
        getSystemService(AudioManager.class).abandonAudioFocusRequest(held);
        held = null;
        cutInAt = 0;
    }

    private volatile long cutInAt;
    /** Đang nói chuyện mà app chỉ đường đọc "phía trước có camera": nhường nó. */
    private final AudioManager.OnAudioFocusChangeListener others = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int change) {
            boolean lost = change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK;
            Log.i(TAG, lost ? "app khác nói chen vào" : "app khác nói xong");
            cutInAt = lost ? SystemClock.elapsedRealtime() : 0;
        }
    };

    private boolean othersTalk() {
        long at = cutInAt;
        return at != 0 && SystemClock.elapsedRealtime() - at < CUT_IN_MS;
    }

    private void remember(String heard, Gemini.Answer answer) {
        turns.add(new Gemini.Turn(heard, answer));
        while (turns.size() > Gemini.MOST_TURNS) turns.remove(0);
    }

    /** Đọc câu trả lời lên rồi nghe tiếp. Chạy ở luồng work, tiếng phát ở luồng ear. */
    private void speak(final Sound from, List<String> sentences) throws IOException, InterruptedException {
        Speaker.Reader voice = reader();
        chatting = true;
        hold();
        Speaker.say(voice, sentences, ear, new Speaker.Listener() {
            @Override public boolean stopped() { return stopForCall(from); }

            @Override public boolean cutIn() { return othersTalk(); }

            @Override public void reading(final String sentence) {
                Log.i(TAG, "đọc: " + sentence);
                main.post(new Runnable() {
                    @Override public void run() { if (sound == from && !from.stopped) show(VoiceCard.TALK, sentence, ""); }
                });
            }

            @Override public void level(final float level) {
                main.post(new Runnable() {
                    @Override public void run() { pulse(level); }
                });
            }
        });
        if (from.stopped) chatting = false;
        done();
        if (chatting) main.post(new Runnable() {
            @Override public void run() { next(0); }
        });
    }

    private volatile long callAsked;

    /** Có điện thoại gọi tới thì thôi ngay: không đọc đè lên, cũng không thu tiếng cuộc gọi. @return đã thôi chưa */
    private boolean stopForCall(Sound from) {
        long now = SystemClock.elapsedRealtime();
        if (from.stopped || now - callAsked < CALL_CHECK_MS) return from.stopped;
        callAsked = now;
        if (!KeyHook.inCall(this)) return false;
        Log.i(TAG, "có điện thoại, thôi");
        from.stopped = true;
        chatting = false;
        main.post(hide);
        return true;
    }

    // ---------------- nghe và hiểu ----------------

    private void listen() {
        main.removeCallbacks(more);
        if (asking != null && SystemClock.uptimeMillis() - askedAt < READ_MS) { // lỡ bấm dồn, chưa kịp đọc câu hỏi
            Log.i(TAG, "bấm sớm quá, bỏ qua");
            return;
        }
        if (asking != null) { // đang hỏi lại mà bấm nút: đồng ý
            Phrases.Command yes = asking;
            asking = null;
            main.removeCallbacks(forget);
            result(yes, yes.title, "");
            return;
        }
        if (sound != null && sound.stopped) return; // vừa bấm thôi, đang dọn
        if (sound != null) { // đang nghe mà bấm lần nữa: thôi
            final Sound old = sound;
            old.stopped = true;
            main.postDelayed(new Runnable() {
                @Override public void run() {
                    if (sound != old) return;
                    Log.w(TAG, "phần giọng nói bị treo, chạy lại từ đầu");
                    Process.killProcess(Process.myPid());
                }
            }, STUCK_MS);
            new Thread("thoi") {
                @Override public void run() { Gemini.cancel(); }
            }.start();
            if (chatting) enough();
            else finish(VoiceCard.INFO, "Đã thôi", "");
            return;
        }
        if (!Voice.possible(this)) {
            finish(VoiceCard.FAIL, "Đầu máy này không chạy được", "Phần nghe giọng nói cần máy đời 64 bit.");
            return;
        }
        if (loading.contains(Voice.EAR) || !Voice.EAR.ready(this)) { // chưa tải kịp, hay file bị dọn mất
            load(Voice.EAR, true);
            finish(VoiceCard.LOADING, progress(Voice.EAR), "30 MB, một lần. Xong máy sẽ báo.");
            return;
        }
        final Sound mine = newSound();
        mine.chat = chatting;
        sound = mine;
        show(VoiceCard.LISTEN, "Đang nghe", chatting ? "Bấm nút để thôi" : "Thử nói “" + HINTS[hint++ % HINTS.length] + "”");
        // Mở bộ nhận giọng cùng lúc với thu tiếng: lần đầu mất chừng một giây, người nói khỏi chờ.
        work.execute(new Runnable() {
            @Override public void run() {
                try {
                    recognizer();
                } catch (Throwable t) {
                    Log.w(TAG, "không mở được bộ nhận giọng", t); // lát nữa mở lại, báo lỗi ở đó
                }
            }
        });
        ear.execute(new Runnable() {
            @Override public void run() { hear(mine); }
        });
    }

    /** Máy ảo đọc giọng thật mất cả phút một câu, nên bản giả lập có thêm giọng giả để thử cho nhanh. */
    private Speaker.Reader fakeReader() {
        try {
            return (Speaker.Reader) Class.forName("vn.cockpit.keyhook.GiongGia").getDeclaredMethod("open", Context.class).invoke(null, this);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** Bản giả lập không có micro thật nên có lớp thu tiếng riêng. */
    private static Sound newSound() {
        try {
            return (Sound) Class.forName("vn.cockpit.keyhook.TiengGia").getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            return new Sound();
        }
    }

    private void hear(final Sound from) {
        boolean talks = Voice.talks(this);
        float[] said = null;
        String problem = null;
        try {
            hold();
            beep();
            from.open();
            said = from.listen(new Sound.Level() {
                @Override public boolean cutIn() { return othersTalk() && !stopForCall(from); }

                @Override public void at(final float level) {
                    if (stopForCall(from)) return;
                    main.post(new Runnable() {
                        @Override public void run() { pulse(level); }
                    });
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "không thu được tiếng", t);
            String holder = Voice.listener(VoiceService.this);
            problem = holder == null ? "Không nghe được: " + Plain.why(t) : "Micro đang bị " + holder + " giữ";
        } finally {
            from.close();
            if (!talks) free(); // có thể Gemini sắp trả lời: khoan cho nhạc phát lại
        }
        if (from.stopped) {
            done();
            return;
        }
        if (problem == null && from.silent) problem = "Micro không có tiếng, có thể app khác đang giữ micro";
        if (problem != null) {
            result(null, problem, "");
            return;
        }
        if (chatting && !from.spoke) { // hết chuyện rồi
            result(null, OVER, "");
            return;
        }
        final float[] samples = said;
        main.post(new Runnable() {
            @Override public void run() { if (sound == from && !from.stopped) show(VoiceCard.BUSY, "Chờ chút", ""); }
        });
        work.execute(new Runnable() {
            @Override public void run() {
                try {
                    String heard = recognizer().recognize(samples).trim().toLowerCase();
                    if (from.stopped) { // bấm thôi trong lúc đang hiểu
                        done();
                        return;
                    }
                    Log.i(TAG, "nghe: " + heard);
                    if (heard.isEmpty() && chatting) result(null, OVER, "");
                    else if (heard.isEmpty()) result(null, "Không nghe thấy gì", "Bấm nút rồi nói ngay sau tiếng bíp.");
                    else understand(from, heard);
                } catch (Throwable t) {
                    Log.w(TAG, "không nhận được giọng", t);
                    if (t instanceof Voice.Broken) reload(((Voice.Broken) t).kit);
                    result(null, "Giọng nói bị lỗi", Plain.sentence(Plain.why(t)));
                }
            }
        });
        if (talks) try {
            reader(); // mở sẵn trong lúc còn đang hiểu câu nói
        } catch (Throwable t) {
            Log.w(TAG, "không mở được giọng đọc", t); // lát nữa mở lại, báo lỗi ở đó
            if (t instanceof Voice.Broken) reload(((Voice.Broken) t).kit); // file hỏng vừa bị bỏ, từ đây không ai mở nó nữa: phải tải lại từ chỗ này
        }
    }

    private static final String STILL_LOADING = "Đang tải ";

    /** Tựa thẻ lúc còn thiếu đồ: "Đang tải giọng đọc  ·  40%". */
    private String progress(Voice.Kit kit) {
        String state = Voice.state(this, kit);
        return STILL_LOADING + (kit == Voice.EAR ? "bộ nghe" : "giọng đọc") + (state.startsWith(Config.VOICE_LOADING) ? "  ·  " + state.substring(Config.VOICE_LOADING.length()) + "%" : "");
    }

    /** File hỏng hay còn thiếu thì tải luôn, khỏi bắt ai vào cài đặt. */
    private void reload(final Voice.Kit kit) {
        main.post(new Runnable() {
            @Override public void run() { load(kit, true); }
        });
    }

    private void understand(Sound from, String heard) throws ReflectiveOperationException, IOException, InterruptedException {
        List<Phrases.Command> commands = commands();
        boolean talks = Voice.talks(this), wordy = chatting && talks && heard.split(" ").length > WORDY;
        Phrases.Command command = wordy ? null : match(heard, commands);
        List<String> reply = Collections.emptyList();
        String unsure = "Nghe được: “" + heard + "”", title = "Không rõ lệnh", wish = "ra lệnh cho xe";
        if (command == null && Gemini.ready(this)) {
            waiting(from, "“" + heard + "”");
            if (!role().equals(turnsRole)) turns.clear(); // vai mới mà còn mấy câu theo vai cũ thì nó nói theo kiểu cũ
            turnsRole = role();
            try {
                Gemini.Answer answer = Gemini.ask(this, heard, talks ? new ArrayList<>(turns) : null);
                wish = answer.wish;
                Log.i(TAG, "Gemini: " + answer.titles);
                command = Phrases.chosen(heard, answer.titles, commands);
                wordy = false;
                if (command == null && talks) {
                    boolean told = keep(heard, answer);
                    reply = Speaker.sentences(answer.words);
                    if (reply.isEmpty() && told) reply = Collections.singletonList("Nhớ rồi nha.");
                    if (reply.isEmpty() && chatting) reply = Collections.singletonList(answer.titles.isEmpty() ? "Câu này chưa nghe rõ, nói lại giúp nhé." : "Cái đó chưa làm được.");
                    else if (!reply.isEmpty()) remember(heard, new Gemini.Answer(answer.wish, Collections.<String>emptyList(), String.join(" ", reply), answer.name, answer.role, answer.style));
                } else if (command == null && Voice.missing(this, Voice.READER)) {
                    // Vừa bật Gemini là người ta nói chuyện thử liền, mà giọng đọc còn đang tải: nói rõ đang chờ gì, kẻo tưởng Gemini hỏng.
                    title = progress(Voice.READER);
                    unsure = "Xong là trò chuyện được, máy sẽ báo. " + unsure;
                    reload(Voice.READER);
                }
            } catch (Gemini.Refused e) {
                unsure = e.getMessage();
                if (e.badKey) Config.setGeminiState(this, Config.GEMINI_FAILED + e.getMessage());
            } catch (IOException | org.json.JSONException e) {
                Log.w(TAG, "không hỏi được Gemini", e);
                title = "Gemini không trả lời";
                unsure = Plain.sentence(Plain.why(e)) + " " + unsure;
            }
            if (from.stopped) { // bấm thôi trong lúc chờ
                done();
                return;
            }
        }
        if (wordy) command = match(heard, commands); // không hỏi được Gemini thì tự hiểu lấy
        if (command != null && talks) remember(heard, new Gemini.Answer(wish, Arrays.asList(command.title.split(", ")), ""));
        if (command == null && !reply.isEmpty()) speak(from, reply);
        else if (command == null) result(null, title, unsure);
        else if (Config.NONE.equals(command.action)) result(null, "Đã thôi", "");
        else if (Vehicle.needsConfirm(command.action)) ask(command);
        else result(command, command.title, "“" + heard + "”");
    }

    /** "Từ giờ em tên là Bống nha": nhớ luôn cho những lần sau. */
    private boolean keep(String heard, Gemini.Answer answer) {
        String[] told = Gemini.told(heard, answer, Config.geminiName(this), Config.geminiRole(this), Config.geminiStyle(this));
        String name = told[0], role = told[1], style = told[2];
        if (name == null && role == null && style == null) return false;
        Config.setGeminiRole(this, name == null ? Config.geminiName(this) : name, role == null ? Config.geminiRole(this) : role, style == null ? Config.geminiStyle(this) : style);
        turnsRole = role(); // vẫn là cuộc trò chuyện này, đừng quên mấy câu vừa nói
        List<String> kept = new ArrayList<>();
        if (name != null) kept.add(name.isEmpty() ? "bỏ tên" : "nhớ tên " + Config.geminiName(this));
        if (role != null) kept.add(role.isEmpty() ? "bỏ vai" : "nhớ vai mới");
        if (style != null) kept.add(style.isEmpty() ? "bỏ văn phong" : "đổi văn phong " + style.toLowerCase(Locale.ROOT));
        final String done = "Đã " + String.join(", ", kept);
        main.post(new Runnable() {
            @Override public void run() { KeyHook.say(getApplicationContext(), done); }
        });
        return true;
    }

    private String role() {
        return Config.geminiName(this) + "\n" + Config.geminiRole(this) + "\n" + Config.geminiStyle(this);
    }

    /** Gọi tên trước rồi mới ra lệnh thì bỏ cái tên ra mà dò. */
    private Phrases.Command match(String heard, List<Phrases.Command> commands) {
        Phrases.Command command = Phrases.match(heard, commands);
        return command != null ? command : Phrases.match(Phrases.uncalled(heard, Config.geminiName(this)), commands);
    }

    private void waiting(final Sound from, final String heard) {
        final String name = Config.geminiName(this);
        main.post(new Runnable() {
            @Override public void run() { if (sound == from && !from.stopped) show(VoiceCard.BUSY, name.isEmpty() ? "Đang hỏi Gemini" : name + " đang nghĩ", heard); }
        });
    }

    /** @param key null là tắt, rỗng là thử lại mã khóa đã lưu */
    private void setGemini(final String key) {
        trying = null;
        try {
            if (key == null || !key.isEmpty()) Gemini.save(this, key);
        } catch (IOException e) {
            Log.w(TAG, "không lưu được mã khóa", e);
            Config.setGeminiState(this, Config.GEMINI_FAILED + "Chưa lưu được mã khóa: " + Plain.why(e));
            return;
        }
        Config.setGeminiState(this, key == null ? "" : Config.GEMINI_TRYING);
        if (key == null) return;
        Voice.remind(this); // mất mạng hay bị tắt giữa chừng thì lát nữa thử lại
        final Object mine = trying = new Object();
        new Thread("thu-gemini") {
            @Override public void run() {
                final String state = tryKey(mine, key.isEmpty() ? 0 : NEW_KEY_MS);
                main.post(new Runnable() {
                    @Override public void run() {
                        if (trying != mine) return;
                        trying = null;
                        Config.setGeminiState(VoiceService.this, state);
                        if (Voice.missing(VoiceService.this, Voice.READER)) load(Voice.READER, false); // bật Gemini là muốn nó trả lời thành tiếng
                        rest();
                    }
                });
            }
        }.start();
    }

    /** Hỏi thử một câu bằng mã khóa đã lưu. @param patience mã còn mới thì chờ Google chừng này @return trạng thái mới */
    private String tryKey(Object mine, long patience) {
        for (long until = SystemClock.elapsedRealtime() + patience; ; SystemClock.sleep(NEW_KEY_GAP_MS)) {
            try {
                Gemini.ask(this, "trong này ngộp thở quá", null);
                return Config.GEMINI_ON;
            } catch (Gemini.Refused e) {
                if (!e.badKey) return Config.GEMINI_ON; // hết lượt hay quá tải thì mã khóa vẫn tốt
                if (!e.maybeNew || trying != mine || SystemClock.elapsedRealtime() + NEW_KEY_GAP_MS > until) return Config.GEMINI_FAILED + e.getMessage();
                Log.i(TAG, "Google chưa nhận mã khóa mới, lát hỏi lại");
            } catch (Exception e) {
                Log.w(TAG, "không thử được Gemini", e);
                return Config.GEMINI_UNTRIED + Plain.why(e);
            }
        }
    }

    /** Kính và cửa sổ trời: hỏi lại bằng thẻ nổi, bấm nút lần nữa mới làm. */
    private void ask(final Phrases.Command command) {
        free();
        main.post(new Runnable() {
            @Override public void run() {
                sound = null;
                asking = command;
                askedAt = SystemClock.uptimeMillis();
                Log.i(TAG, "hỏi lại: " + command.title);
                show(VoiceCard.ASK, command.title + "?", "Bấm nút lần nữa để đồng ý");
                main.removeCallbacks(forget);
                main.postDelayed(forget, ASK_MS);
                main.postDelayed(hide, ASK_MS);
                rest();
            }
        });
    }

    /** Lệnh có sẵn, cộng mọi app có icon của người đang ngồi trước màn hình. */
    private List<Phrases.Command> commands() {
        List<Phrases.Command> all = Phrases.builtIn();
        Context user = KeyHook.asCurrentUser(this);
        PackageManager pm = user.getPackageManager();
        for (ResolveInfo r : pm.queryIntentActivities(Config.launcher(), Config.ANY_APP)) {
            ActivityInfo a = r.activityInfo;
            if (a.packageName.equals(getPackageName())) continue;
            String label = r.loadLabel(pm).toString();
            List<String> names = Phrases.names(a.packageName, label);
            all.add(Phrases.openApp(Config.APP_PREFIX + a.packageName + "/" + a.name, label, names));
        }
        return all;
    }

    private void result(final Phrases.Command command, String said, final String more) {
        final String title = chatting && "Đã thôi".equals(said) ? OVER : said;
        if (command == null || !command.action.startsWith(Vehicle.PREFIX) && !SMALL.contains(command.action)) chatting = false;
        free(); // trước khi làm: “phát nhạc” phải thấy nhạc đang chạy hay không
        main.post(new Runnable() {
            @Override public void run() {
                // Lệnh cho xe: chưa biết xe có làm không, chờ phần xử lý phím báo lại rồi mới hiện dấu tích.
                if (command != null && command.action.startsWith(Vehicle.PREFIX)) working(title, more);
                else {
                    finish(command != null ? VoiceCard.DONE : "Đã thôi".equals(title) || OVER.equals(title) ? VoiceCard.INFO
                            : title.startsWith(STILL_LOADING) ? VoiceCard.LOADING : VoiceCard.FAIL, title, more);
                    if (chatting) next(NEXT_MS);
                }
                Intent i = KeyHook.command(VoiceService.this, "noi").putExtra("nghe", more.isEmpty() ? title : title + (more.startsWith("“") ? " " : ". ") + more);
                if (command != null) i.putExtra("viec", command.action);
                sendBroadcast(i);
            }
        });
        done();
    }

    private static final String OVER = "Nói chuyện xong";

    private void done() {
        free();
        main.post(new Runnable() {
            @Override public void run() {
                sound = null;
                rest();
            }
        });
    }

    private static void beep() {
        try {
            ToneGenerator tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 60);
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 120);
            Thread.sleep(150);
            tone.release();
        } catch (InterruptedException | RuntimeException e) {
            Log.w(TAG, "không kêu bíp được", e);
        }
    }

    // ---------------- thẻ nổi ----------------

    /** Thẻ nhỏ ở giữa mép trên, không chặn chạm vào app bên dưới. */
    private void show(int state, String title, String more) {
        main.removeCallbacks(hide);
        main.removeCallbacks(remove);
        if (card == null) {
            card = new VoiceCard(this);
            WindowManager.LayoutParams place = new WindowManager.LayoutParams(card.windowWidth(), card.windowHeight(),
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT);
            place.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            place.y = Math.round(38 * getResources().getDisplayMetrics().heightPixels / 720f);
            place.setTitle("AutoKey nghe");
            getSystemService(WindowManager.class).addView(card, place);
        }
        cardTitle = title;
        card.show(state, title, more, ASK_MS);
    }

    private String cardTitle;

    /** Sóng âm chạy theo tiếng nói: người nói biết là máy đang nghe. */
    private void pulse(float level) {
        if (card != null && sound != null) card.level(level);
    }

    private void log(String title, String more) {
        Log.i(TAG, "thẻ giọng nói: " + title + (more.isEmpty() ? "" : ". " + more));
    }

    private void working(String title, String more) {
        log(title, more);
        show(VoiceCard.BUSY, title, more);
        main.postDelayed(hide, WORK_MS);
        if (chatting) next(WORK_MS);
    }

    private void finish(int state, String title, String more) {
        log(title, more);
        show(state, title, more);
        main.postDelayed(hide, state == VoiceCard.FAIL || state == VoiceCard.LOADING ? SHOW_LONG_MS : SHOW_MS);
    }

    /** Phần xử lý phím báo lệnh vừa rồi ra sao. @param problem null là xong */
    private void report(String problem) {
        boolean busy = sound != null || asking != null; // đã sang câu khác rồi thì đừng đè lên thẻ của câu đó
        if (problem == null) {
            if (!busy && card != null && card.state() == VoiceCard.BUSY) {
                finish(VoiceCard.DONE, cardTitle, "");
                if (chatting) next(NEXT_MS);
            }
        } else if (busy) KeyHook.toast(this, problem);
        else {
            finish(VoiceCard.FAIL, problem, "");
            if (chatting) next(NEXT_FAIL_MS);
        }
    }
}
