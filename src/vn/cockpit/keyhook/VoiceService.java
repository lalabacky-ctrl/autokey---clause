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
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import com.k2fsa.sherpa.onnx.OfflineRecognizer;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;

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
    /** Đọc câu hỏi xong thì chờ trả lời chừng này. Đang trả lời dở thì ráng thêm chút. */
    private static final long ASK_MS = 6_000, ASK_MORE_MS = 2_000;
    /** Đọc câu hỏi lâu lắm là chừng này, kể cả lúc phải chờ app chỉ đường nói xong. Quá nữa là loa treo. */
    private static final long ALOUD_MS = 14_000;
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

    /** Câu máy đang hỏi, chờ người lái gật. */
    private static final class Question {
        final Phrases.Command command;
        /** Câu đọc to. */
        final String aloud;
        final long lasts, at = SystemClock.uptimeMillis();
        /** Nghe được câu trả lời không. Đang gọi điện thì không: chỉ hiện thẻ, chờ bấm nút. */
        final boolean hears, silent;
        /** Đang nghe câu trả lời, null là chưa. */
        volatile Sound answer;
        volatile boolean over;

        Question(Phrases.Command command, String aloud, long lasts, boolean hears, boolean silent) {
            this.command = command;
            this.aloud = aloud;
            this.lasts = lasts;
            this.hears = hears;
            this.silent = silent;
        }
    }

    /** Chỉ đổi ở luồng chính. */
    private volatile Question asking;
    private long giveUpAt;
    /** Để yên là thôi. */
    private final Runnable forget = new Runnable() {
        @Override public void run() {
            Question q = asking;
            if (q == null) return;
            if (q.answer != null && q.answer.talking() && SystemClock.uptimeMillis() < giveUpAt + ASK_MORE_MS) {
                main.postDelayed(this, 200);
                return;
            }
            Log.i(TAG, "không ai trả lời, thôi");
            answered(q);
            free();
            hide.run();
            if (chatting) next(0);
        }
    };

    private VoiceCard card;

    private final Runnable quit = new Runnable() {
        @Override public void run() {
            if (!loading.isEmpty() || sound != null || asking != null || trying != null) return;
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
            else if (intent != null && Voice.TYPED.equals(intent.getAction())) typed(intent.getStringExtra("cau"));
            else if (intent != null && Voice.DO.equals(intent.getAction())) perform(intent.getStringExtra("viec"), intent.getBooleanExtra("tay", false));
            else if (intent != null && Voice.GREET.equals(intent.getAction())) greet(intent.getStringExtra("do"));
            else if (intent != null && Voice.REMIND.equals(intent.getAction())) remind(Integer.parseInt(intent.getStringExtra("kinh")));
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
        if (asking != null) { // đang hỏi lại mà bấm nút: đồng ý
            pressed();
            return;
        }
        stopGreeting();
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
            dropGemini();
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
        if (chatting) mine.chat();
        button = Config.howToTalk(this);
        sound = mine;
        prepareToListen();
        show(VoiceCard.LISTEN, "Đang nghe", chatting ? "Bấm nút để thôi" : "Thử nói “" + HINTS[hint++ % HINTS.length] + "”");
        ear.execute(new Runnable() {
            @Override public void run() { hear(mine); }
        });
    }

    private static void dropGemini() {
        new Thread("thoi") {
            @Override public void run() { Gemini.cancel(); }
        }.start();
    }

    /** Mọi lệnh hiểu được, kể cả app và câu tự đặt. Hỏi tên từng app thì lâu, nên hỏi sẵn trong lúc người ta còn đang nói. */
    private volatile FutureTask<List<Phrases.Command>> known;

    private void learnNames() {
        FutureTask<List<Phrases.Command>> asked = known = new FutureTask<>(new Callable<List<Phrases.Command>>() {
            @Override public List<Phrases.Command> call() { return commands(); }
        });
        new Thread(asked, "ten-app").start();
    }

    /** Mở bộ nhận giọng cùng lúc với thu tiếng: lần đầu mất chừng một giây, người nói khỏi chờ. */
    private void prepareToListen() {
        learnNames();
        work.execute(new Runnable() {
            @Override public void run() {
                try {
                    recognizer();
                } catch (Throwable t) {
                    Log.w(TAG, "không mở được bộ nhận giọng", t); // lát nữa mở lại, báo lỗi ở đó
                }
            }
        });
    }

    private List<Phrases.Command> known() {
        try {
            return known.get();
        } catch (InterruptedException | ExecutionException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Giải ra chữ, chỉ giữ chữ với số: tiếng ồn hay ra mấy dấu lạ như "<". */
    private String decode(float[] samples) throws IOException {
        return recognizer().recognize(samples).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}°%.,/ ]+", " ").replaceAll("\\s+", " ").trim();
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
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
        final Live live = new Live(work) {
            @Override String decode(float[] samples) throws IOException { return VoiceService.this.decode(samples); }

            @Override int heard(final String text) {
                Log.i(TAG, "nghe dở: " + text);
                main.post(new Runnable() {
                    @Override public void run() { if (card != null && sound == from && !from.stopped) card.words(capital(text)); }
                });
                if (Routines.teaching(text)) { // dạy câu mới thì kể dài
                    from.chat();
                    return 0;
                }
                return Phrases.pause(text, match(text, known()), known());
            }
        };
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

                @Override public int soFar(float[] all, int length) { return live.soFar(all, length); }
            });
        } catch (Throwable t) {
            Log.w(TAG, "không thu được tiếng", t);
            String holder = Voice.listener(VoiceService.this);
            problem = holder == null ? "Không nghe được: " + Plain.why(t) : "Micro đang bị " + holder + " giữ";
        } finally {
            from.close();
            if (!talks) free(); // có thể Gemini sắp trả lời: khoan cho nhạc phát lại
        }
        final String sofar = live.end();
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
            @Override public void run() { if (sound == from && !from.stopped) show(VoiceCard.BUSY, sofar.isEmpty() ? "Chờ chút" : capital(sofar), ""); }
        });
        work.execute(new Runnable() {
            @Override public void run() {
                try {
                    String heard = decode(samples);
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
        if (talks) openReader();
    }

    /** Mở sẵn giọng đọc trong lúc còn đang hiểu câu nói. Ở luồng riêng: luồng ear còn phải đọc câu hỏi lại. */
    private void openReader() {
        new Thread("mo-giong-doc") {
            @Override public void run() {
                try {
                    reader();
                } catch (Throwable t) {
                    Log.w(TAG, "không mở được giọng đọc", t); // lát nữa mở lại, báo lỗi ở đó
                    if (t instanceof Voice.Broken) reload(((Voice.Broken) t).kit); // file hỏng vừa bị bỏ, từ đây không ai mở nó nữa: phải tải lại từ chỗ này
                }
            }
        }.start();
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
        List<Phrases.Command> commands = known();
        if (taught(from, heard, commands)) return;
        // Câu "từ giờ tao nói..." mà chưa hiểu thì vẫn là lời dặn: đừng thấy trong đó có "hạ kính" mà hạ liền.
        boolean rule = Routines.teaching(heard), talks = Voice.talks(this), wordy = rule || chatting && talks && heard.split(" ").length > WORDY;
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
                if (!rule) command = Phrases.chosen(heard, answer.titles, commands);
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
        if (wordy && !rule) command = match(heard, commands); // không hỏi được Gemini thì tự hiểu lấy
        if (command != null && talks) remember(heard, new Gemini.Answer(wish, Arrays.asList(command.title.split(", ")), ""));
        if (command == null && !reply.isEmpty()) speak(from, reply);
        else if (command == null) result(null, title, unsure);
        else take(command, heard);
    }

    /** Hiểu rồi: việc nào phải hỏi lại thì hỏi, còn lại làm luôn. */
    private void take(Phrases.Command command, String heard) {
        List<String> actions = actions(command);
        if (Config.NONE.equals(command.action)) result(null, "Đã thôi", "");
        else if (command.action.startsWith(Routines.PREFIX)) {
            if (needsConfirm(actions)) ask(command, command.title + " nha?", told(command), "", Clips.question(actions), ASK_MS);
            else result(command, command.title, told(command));
        } else if (needsConfirm(actions)) ask(command, command.title + " nha?", "", "", Clips.question(actions), ASK_MS);
        else result(command, command.title, "“" + heard + "”");
    }

    /** Từng việc của lệnh này: câu tự đặt thì có nhiều việc. */
    private List<String> actions(Phrases.Command command) {
        Routines.Routine routine = command.action.startsWith(Routines.PREFIX) ? Routines.find(this, command.action) : null;
        List<String> all = new ArrayList<>();
        for (String one : routine == null ? Collections.singletonList(command.action) : routine.actions()) all.addAll(one.startsWith(Vehicle.PREFIX) ? Vehicle.parts(one) : Collections.singletonList(one));
        return all;
    }

    private String told(Phrases.Command command) {
        Routines.Routine routine = Routines.find(this, command.action);
        return routine == null ? "" : routine.told();
    }

    private static boolean needsConfirm(List<String> actions) {
        for (String one : actions) if (one.startsWith(Vehicle.PREFIX) && Vehicle.needsConfirm(one)) return true;
        return false;
    }

    /** "Từ giờ tao nói đi làm thì mở bản đồ, bật điều hòa", "quên câu đi làm đi". @return true là đúng kiểu câu đó, đã lo xong */
    private boolean taught(Sound from, String heard, List<Phrases.Command> commands) {
        Routines.Lesson lesson = Routines.learn(heard, commands);
        String forget = lesson == null ? Routines.forgets(heard) : null;
        if (lesson == null && forget == null) return false;
        boolean talks = Gemini.ready(this) && Voice.talks(this); // không phải dạy câu mới thì để Gemini trò chuyện tiếp
        if (forget != null) {
            Routines.Routine old = Routines.named(this, forget);
            if (old == null && talks) return false;
            if (old != null) Routines.delete(this, old);
            tell(old == null ? VoiceCard.FAIL : VoiceCard.DONE, old == null ? "Không có câu “" + forget + "”" : "Đã quên “" + old.name + "”", "");
            return true;
        }
        if (lesson.routine == null && !lesson.list.isEmpty() && Gemini.ready(this)) { // tên app nằm giữa câu hay bị nghe chệch
            waiting(from, "“" + heard + "”");
            try {
                List<String> titles = Gemini.jobs(this, lesson.list);
                Log.i(TAG, "Gemini đoán việc: " + titles);
                Routines.Lesson guessed = lesson.with(Phrases.taught(titles, commands));
                if (guessed != null) lesson = guessed;
            } catch (Exception e) {
                Log.w(TAG, "không nhờ Gemini đoán việc được", e);
            }
            if (from.stopped) { // bấm thôi trong lúc chờ
                done();
                return true;
            }
            if (lesson.routine == null && !lesson.list.isEmpty() && talks) return false;
        }
        if (lesson.routine == null) tell(VoiceCard.FAIL, lesson.problem, lesson.more);
        else if (!Routines.save(this, null, lesson.routine)) tell(VoiceCard.FAIL, "Đủ " + Routines.MOST + " câu rồi", "Nói “quên câu…” để bớt.");
        else tell(VoiceCard.DONE, "Nhớ rồi: “" + lesson.routine.name + "”", lesson.routine.told());
        return true;
    }

    /** Báo kết quả của việc làm ngay ở đây, không nhờ phần xử lý phím. */
    private void tell(final int state, final String title, final String more) {
        main.post(new Runnable() {
            @Override public void run() {
                finish(state, title, more);
                sendBroadcast(KeyHook.command(VoiceService.this, "noi").putExtra("nghe", more.isEmpty() ? title : title + ". " + more));
                if (chatting) next(NEXT_FAIL_MS);
            }
        });
        done();
    }

    /** Việc này do bấm nút nào mà ra, như "Bấm nút MODE 3 lần". Null là do chạm trên màn hình: hỏi lại thì chỉ cách chạm. */
    private String button;

    /** Chạm câu mẫu trong Cài đặt: làm y như vừa nói câu đó. */
    private void typed(final String words) {
        stopGreeting();
        if (words == null || sound != null || asking != null) return;
        button = null;
        final Sound mine = new Sound(); // không mở micro, chỉ để giữ lượt
        sound = mine;
        chatting = false;
        learnNames();
        show(VoiceCard.BUSY, capital(words), "");
        work.execute(new Runnable() {
            @Override public void run() {
                try {
                    Log.i(TAG, "chạm: " + words);
                    understand(mine, words.toLowerCase(Locale.ROOT));
                } catch (Throwable t) {
                    Log.w(TAG, "không làm được câu vừa chạm", t);
                    result(null, "Giọng nói bị lỗi", Plain.sentence(Plain.why(t)));
                }
            }
        });
    }

    /** Nút gán cho một câu tự đặt. Đang hỏi lại đúng câu đó mà bấm nữa là đồng ý. */
    private void perform(String action, boolean byHand) {
        if (asking != null) {
            if (asking.command.action.equals(action)) pressed();
            return;
        }
        stopGreeting();
        if (sound != null) return; // đang nghe hay đang nói
        button = byHand ? null : Config.howTo(this, action);
        Routines.Routine routine = Routines.find(this, action);
        if (routine == null) finish(VoiceCard.FAIL, "Câu này đã xóa", "Mở AutoKey chọn việc khác cho nút.");
        else take(routine.command(), "");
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

    // ---------------- hỏi lại ----------------

    /**
     * Kính với cửa sổ trời thì đọc to câu hỏi, gật rồi mới làm. Gật bằng nút hay bằng lời đều được, để yên là thôi.
     *
     * @param jobs   các việc của câu tự đặt, trống là chỉ có việc nằm sẵn trong tựa
     * @param then gật thì xe làm gì, để trống khi tên việc nằm sẵn trong câu hỏi
     */
    private void ask(final Phrases.Command command, final String title, final String jobs, final String then, final String aloud, final long lasts) {
        main.post(new Runnable() {
            @Override public void run() {
                if (asking != null) answered(asking);
                sound = null;
                boolean silent = KeyHook.inCall(VoiceService.this), hears = !silent && Voice.possible(VoiceService.this) && Voice.EAR.ready(VoiceService.this) && !loading.contains(Voice.EAR);
                final Question q = asking = new Question(command, aloud, lasts, hears, silent);
                Log.i(TAG, "hỏi lại: " + command.title);
                show(VoiceCard.ASK, title, how(button, hears, then) + "\n" + (jobs.isEmpty() ? "Để yên là thôi" : jobs));
                waitFor(ALOUD_MS);
                rest();
                ear.execute(new Runnable() {
                    @Override public void run() { askAloud(q); }
                });
            }
        });
    }

    /**
     * Chỉ cách gật.
     *
     * @param button nút đã gọi ra câu hỏi, bấm y vậy lần nữa là gật. Null thì chạm vào thẻ
     * @param then   có ghi là máy tự nhắc: chưa ai bấm gì, nên lúc nào cũng phải nói rõ tên nút
     */
    static String how(String button, boolean hears, String then) {
        boolean once = button != null && button.startsWith("Bấm") && !button.endsWith(" lần"); // vừa bấm một cái xong thì ai cũng biết nút nào
        return (button == null ? "Chạm vào đây" : once && then.isEmpty() ? "Bấm nút" : button)
                + (then.isEmpty() ? hears ? ", hay nói “đồng ý”" : " để đồng ý" : (hears ? " hay nói “đồng ý”" : "") + then);
    }

    /** Hết chừng này mà chưa ai trả lời thì thôi. */
    private void waitFor(long ms) {
        main.removeCallbacks(forget);
        main.postDelayed(forget, ms);
        giveUpAt = SystemClock.uptimeMillis() + ms;
    }

    /** Câu hỏi này có câu trả lời rồi, hoặc hết giờ. Chạy ở luồng chính. @return false là đã xong từ trước */
    private boolean answered(Question q) {
        if (asking != q) return false;
        asking = null;
        q.over = true;
        if (q.answer != null) q.answer.stopped = true;
        main.removeCallbacks(forget);
        return true;
    }

    /** Bấm nút, hay chạm vào thẻ, lúc đang hỏi. */
    private void pressed() {
        Question q = asking;
        if (q == null) return;
        if (SystemClock.uptimeMillis() - q.at < READ_MS) { // lỡ bấm dồn, chưa kịp đọc câu hỏi
            Log.i(TAG, "bấm sớm quá, bỏ qua");
            return;
        }
        Log.i(TAG, "đồng ý bằng tay");
        if (answered(q)) result(q.command, q.command.title, told(q.command));
    }

    /** Đọc to câu hỏi rồi nghe trả lời. Loa hay micro có trục trặc thì vẫn còn cái thẻ với nút bấm. Chạy ở luồng ear. */
    private void askAloud(final Question q) {
        if (q.over) return;
        if (q.silent) {
            step(q, VoiceCard.PRESS);
            return;
        }
        try {
            hold();
            if (q.hears) prepareToListen();
            try {
                Speaker.play(Clips.RATE, q.aloud, Clips.read(this, q.aloud), new Speaker.Listener() {
                    @Override public boolean stopped() { return q.over || stopForCall(q); }

                    @Override public boolean cutIn() { return othersTalk(); }

                    @Override public void reading(String sentence) { Log.i(TAG, "hỏi to: " + sentence); }

                    @Override public void level(final float level) {
                        main.post(new Runnable() {
                            @Override public void run() { pulse(level); }
                        });
                    }
                });
            } catch (Exception e) {
                Log.w(TAG, "không đọc được câu hỏi", e);
            }
            step(q, q.hears ? VoiceCard.HEARS : VoiceCard.PRESS);
            long until = SystemClock.uptimeMillis() + q.lasts;
            while (q.hears && !q.over && SystemClock.uptimeMillis() < until - 200) hearAnswer(q, until - SystemClock.uptimeMillis());
        } catch (Throwable t) {
            Log.w(TAG, "không nghe được câu trả lời, còn nút bấm", t);
            step(q, VoiceCard.PRESS);
        } finally {
            if (q.over || !q.hears) free();
        }
    }

    private void step(final Question q, final int step) {
        main.post(new Runnable() {
            @Override public void run() {
                if (asking != q || card == null) return;
                waitFor(q.lasts);
                card.ask(step, q.lasts);
            }
        });
    }

    /** Nghe một câu trả lời. Câu không phải trả lời thì bỏ qua, nghe tiếp tới hết giờ. Chạy ở luồng ear. */
    private void hearAnswer(final Question q, long left) throws IOException, InterruptedException, ExecutionException {
        final Sound from = newSound().answer(left);
        q.answer = from;
        if (q.over) return;
        final float[] said;
        final Live live = new Live(work) {
            @Override String decode(float[] samples) throws IOException { return VoiceService.this.decode(samples); }

            @Override int heard(String text) {
                Log.i(TAG, "trả lời dở: " + text);
                return Phrases.reply(text, q.aloud) == Phrases.UNCLEAR ? 0 : ANSWERED_MS;
            }
        };
        try {
            from.open();
            said = from.listen(new Sound.Level() {
                @Override public boolean cutIn() { return othersTalk() && !stopForCall(q); }

                @Override public void at(final float level) {
                    stopForCall(q);
                    main.post(new Runnable() {
                        @Override public void run() { pulse(level); }
                    });
                }

                @Override public int soFar(float[] all, int length) { return live.soFar(all, length); }
            });
        } finally {
            from.close();
            live.end();
        }
        if (q.over || !from.spoke) return;
        final String heard = work.submit(new Callable<String>() {
            @Override public String call() throws IOException { return decode(said); }
        }).get();
        final int reply = Phrases.reply(heard, q.aloud);
        Log.i(TAG, "nghe trả lời: " + heard + (reply == Phrases.YES ? " → đồng ý" : reply == Phrases.NO ? " → thôi" : ""));
        final Phrases.Command other = reply == Phrases.UNCLEAR ? otherOrder(q, heard) : null;
        if (reply == Phrases.UNCLEAR && other == null) return;
        q.over = true; // khỏi nghe thêm. Luồng chính còn chốt lại: có khi vừa hết giờ
        main.post(new Runnable() {
            @Override public void run() {
                if (!answered(q)) return;
                if (reply == Phrases.YES) result(q.command, q.command.title, told(q.command));
                else if (other != null) take(other, heard);
                else {
                    free();
                    finish(VoiceCard.INFO, "Đã thôi", "");
                    if (chatting) next(NEXT_MS);
                }
            }
        });
    }

    /** Trả lời dứt khoát rồi thì im chừng này là đủ. */
    private static final int ANSWERED_MS = 350;

    /** Máy hỏi mà người ta ra lệnh khác: bỏ câu cũ, làm lệnh mới. Phải nói rõ từng chữ, kẻo tiếng loa vọng lại cũng thành lệnh. */
    private Phrases.Command otherOrder(Question q, String heard) {
        Phrases.Command c = match(heard, known());
        return c == null || c.action.equals(q.command.action) || Phrases.pause(heard, c, known()) == 0 ? null : c;
    }

    /** Có điện thoại gọi tới lúc đang hỏi: thôi luôn. */
    private boolean stopForCall(final Question q) {
        long now = SystemClock.elapsedRealtime();
        if (q.over || now - callAsked < CALL_CHECK_MS) return q.over;
        callAsked = now;
        if (!KeyHook.inCall(this)) return false;
        Log.i(TAG, "có điện thoại, thôi hỏi");
        main.post(new Runnable() {
            @Override public void run() {
                if (!answered(q)) return;
                chatting = false;
                free();
                hide.run();
            }
        });
        return true;
    }

    // ---------------- nhắc, chào ----------------

    /** Lời nhắc thì chờ lâu hơn: người ta đang tháo dây, lấy đồ. */
    private static final long REMIND_MS = 9_000;
    static final String LEFT_GLASS = "Kính còn mở, đóng lại nha?", LEFT_ROOF = "Cửa sổ trời còn mở, đóng lại nha?", LEFT_BOTH = "Kính với cửa sổ trời còn mở, đóng lại nha?";

    /** Tắt máy mà mấy tấm này còn mở: nhắc, gật thì đóng giùm. */
    private void remind(int glass) {
        stopGreeting();
        button = Config.howToTalk(this);
        boolean roof = (glass & Vehicle.ROOF) != 0;
        String left = Vehicle.left(glass);
        if (sound != null || asking != null) KeyHook.say(this, left);
        else ask(new Phrases.Command(Vehicle.glass(glass, 0), Vehicle.closing(glass)), left, "", " là đóng", !roof ? LEFT_GLASS : glass == Vehicle.ROOF ? LEFT_ROOF : LEFT_BOTH, REMIND_MS);
    }

    /** Đang chào, null là không. */
    private Sound greeting;

    /** Đang chào mà có việc khác thì thôi chào, làm việc đó. */
    private void stopGreeting() {
        if (sound == null || sound != greeting) return;
        greeting.stopped = true;
        sound = greeting = null;
        dropGemini();
    }

    /** Máy vừa lên thì mạng chưa có ngay. */
    private static final long NET_MS = 12_000;

    /** Lên xe thì chào một câu. Có Gemini thì nó chào theo vai chủ xe giao, không thì đọc câu có sẵn. @param degrees null là không biết ngoài trời mấy độ */
    private void greet(final String degrees) {
        if (sound != null || asking != null || KeyHook.inCall(this)) return;
        final Sound mine = greeting = sound = new Sound(); // không mở micro, chỉ để giữ lượt
        work.execute(new Runnable() {
            @Override public void run() {
                try {
                    greet(mine, degrees);
                } catch (Throwable t) {
                    Log.w(TAG, "không chào được", t);
                }
                main.post(new Runnable() {
                    @Override public void run() {
                        if (sound != mine) { // người ta bấm nút rồi
                            if (sound == null && asking == null) free();
                            return;
                        }
                        sound = greeting = null;
                        free();
                        hide.run();
                        rest();
                    }
                });
            }
        });
    }

    private void greet(final Sound mine, String degrees) throws IOException, InterruptedException {
        String part = Greeting.partOfDay(new Date());
        final String name = Config.geminiName(this);
        List<String> words = Collections.emptyList();
        if (Voice.talks(this)) {
            for (long until = SystemClock.uptimeMillis() + NET_MS; !Gemini.ready(this) && !mine.stopped && SystemClock.uptimeMillis() < until; ) Thread.sleep(500);
            if (Gemini.ready(this)) try {
                words = Greeting.trimmed(Gemini.ask(this, Greeting.wanted(part, degrees), Collections.<Gemini.Turn>emptyList()).words);
            } catch (Exception e) {
                Log.w(TAG, "Gemini không chào được, đọc câu có sẵn", e);
            }
            if (words.isEmpty()) words = Collections.singletonList(Greeting.plain(part, degrees));
        }
        if (mine.stopped) return;
        Speaker.Listener listener = new Speaker.Listener() {
            @Override public boolean stopped() { return stopForCall(mine); }

            @Override public boolean cutIn() { return othersTalk(); }

            @Override public void reading(final String sentence) {
                Log.i(TAG, "chào: " + sentence);
                main.post(new Runnable() {
                    @Override public void run() { if (sound == mine && !mine.stopped) show(VoiceCard.TALK, sentence, name); }
                });
            }

            @Override public void level(final float level) {
                main.post(new Runnable() {
                    @Override public void run() { pulse(level); }
                });
            }
        };
        if (words.isEmpty()) {
            String clip = Greeting.plain(part, null);
            float[] samples = Clips.read(this, clip);
            hold();
            Speaker.play(Clips.RATE, clip, samples, listener);
        } else {
            Speaker.Reader voice = reader();
            hold();
            Speaker.say(voice, words, ear, listener);
        }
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
        for (Routines.Routine r : Routines.all(this)) all.add(r.command());
        return all;
    }

    private void result(final Phrases.Command command, String said, final String more) {
        final String title = chatting && "Đã thôi".equals(said) ? OVER : said;
        boolean small = command != null, some = false;
        if (command != null) for (String one : actions(command)) {
            some |= one.startsWith(Vehicle.PREFIX);
            small &= one.startsWith(Vehicle.PREFIX) || SMALL.contains(one);
        }
        final boolean car = some;
        if (!small) chatting = false;
        free(); // trước khi làm: “phát nhạc” phải thấy nhạc đang chạy hay không
        main.post(new Runnable() {
            @Override public void run() {
                // Lệnh cho xe: chưa biết xe có làm không, chờ phần xử lý phím báo lại rồi mới hiện dấu tích.
                if (car) working(title, more);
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

    private static final int NO_TOUCH = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;

    /** Thẻ nhỏ ở giữa mép trên, không chặn chạm vào app bên dưới. Chỉ lúc hỏi lại mới chạm được: chạm vào là đồng ý. */
    private void show(int state, String title, String more) {
        main.removeCallbacks(hide);
        main.removeCallbacks(remove);
        int touch = state == VoiceCard.ASK ? 0 : NO_TOUCH;
        if (card == null) {
            card = new VoiceCard(this);
            card.setOnTouchListener(new View.OnTouchListener() {
                @Override public boolean onTouch(View v, MotionEvent e) {
                    if (e.getAction() == MotionEvent.ACTION_UP && card != null && card.covers(e.getX(), e.getY())) pressed();
                    return true;
                }
            });
            WindowManager.LayoutParams place = new WindowManager.LayoutParams(card.windowWidth(), card.windowHeight(),
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | touch
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT);
            place.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            place.y = Math.round(38 * getResources().getDisplayMetrics().heightPixels / 720f);
            place.setTitle("AutoKey nghe");
            getSystemService(WindowManager.class).addView(card, place);
        } else {
            WindowManager.LayoutParams place = (WindowManager.LayoutParams) card.getLayoutParams();
            if ((place.flags & NO_TOUCH) != touch) {
                place.flags ^= NO_TOUCH;
                getSystemService(WindowManager.class).updateViewLayout(card, place);
            }
        }
        cardTitle = title;
        card.show(state, title, more);
    }

    private String cardTitle;

    /** Sóng âm chạy theo tiếng nói: người nói biết là máy đang nghe. */
    private void pulse(float level) {
        if (card != null && (sound != null || asking != null)) card.level(level);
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
        if (!chatting && (state == VoiceCard.DONE || state == VoiceCard.FAIL)) Chime.ring(main, state == VoiceCard.DONE);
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
