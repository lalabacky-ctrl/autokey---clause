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
import java.util.Iterator;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.BlockingQueue;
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
    private static final long WORK_MS = 9_000, MUSIC_MS = 22_000;
    /** Bấm thôi rồi mà chừng này chưa dọn xong là micro hoặc loa treo: tắt hẳn phần này, lần bấm sau nó chạy lại từ đầu. */
    private static final long STUCK_MS = 8_000;
    /** Đang trò chuyện mà làm xong một lệnh thì chừng này sau nghe tiếp. Lệnh không được thì lâu hơn, còn kịp đọc. */
    private static final long NEXT_MS = 700, NEXT_FAIL_MS = 2_500;
    /** Đang nghe hay đang đọc thì chừng này xem lại một lần coi có điện thoại gọi tới không. */
    private static final long CALL_CHECK_MS = 500;
    /** App khác nói chen vào thì chờ nó chừng này thôi, lâu hơn là nó quên trả tiếng lại. */
    private static final long CUT_IN_MS = 10_000;
    /** Đang trò chuyện mà câu dài hơn chừng này chữ thì để Gemini hiểu, đừng vớ vài chữ giống lệnh trong câu chuyện. */
    private static final int WORDY = 8;
    /** Làm mấy việc này là đang trò chuyện vẫn nói tiếp được. Việc khác thì thôi: người lái đang muốn xem hay nghe thứ khác. */
    private static final List<String> SMALL = Arrays.asList(Config.SAY_LOUDER, Config.SAY_QUIETER, Config.SAY_VOICE_UP, Config.SAY_VOICE_DOWN, Config.SAY_CAMERA_OFF);
    /** Gợi ý lúc đang nghe, mỗi lần một câu. */
    private static final String[] HINTS = {"bật điều hòa", "hai mươi bốn độ", "hạ kính một nửa", "mở YouTube", "bài kế", "nóng quá", "mở camera"};
    private static int hint;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final ExecutorService ear = Executors.newSingleThreadExecutor();
    private OfflineRecognizer recognizer;
    private volatile Sound sound;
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
            if (chatting || following) sendBroadcast(KeyHook.command(VoiceService.this, Voice.MORE));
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

    private volatile VoiceCard card;

    private final Runnable quit = new Runnable() {
        @Override public void run() {
            if (!loading.isEmpty() || sound != null || asking != null || trying != null) return;
            if (wake != null) { // còn chờ gọi tên thì bộ nghe phải ở lại, chỉ trả bộ nhớ của giọng đọc
                dropReader();
                return;
            }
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
            else if (intent != null && Voice.MORE.equals(intent.getAction())) { if ((chatting || following) && sound == null && asking == null) listen(!chatting, null); }
            else if (intent != null && Voice.ENOUGH.equals(intent.getAction())) enough();
            else if (intent != null && Voice.REPORT.equals(intent.getAction())) report(intent.getStringExtra("loi"), intent.getStringExtra("xong"));
            else if (intent != null && Voice.GEMINI.equals(intent.getAction())) setGemini(intent.getStringExtra("ma"));
            else if (intent != null && Voice.TYPED.equals(intent.getAction())) typed(intent.getStringExtra("cau"));
            else if (intent != null && Voice.GREET.equals(intent.getAction())) greet(intent.getStringExtra("do"), false);
            else if (intent != null && Voice.SAMPLE.equals(intent.getAction())) { stopGreeting(); greet(null, true); }
            else if (intent != null && Voice.REMIND.equals(intent.getAction())) remind(Integer.parseInt(intent.getStringExtra("kinh")));
        } catch (Throwable t) {
            Log.w(TAG, "lỗi phần giọng nói", t);
            finish(VoiceCard.FAIL, "Giọng nói bị lỗi", Plain.sentence(Plain.why(t)));
        }
        rest();
        waitForName();
        return wake == null ? START_NOT_STICKY : START_STICKY; // đang chờ gọi tên mà bị tắt ngang thì Android gọi dậy lại
    }

    private void rest() {
        main.removeCallbacks(quit);
        main.postDelayed(quit, IDLE_MS);
    }

    // ---------------- chờ gọi tên ----------------

    /** Đang chờ chủ xe gọi tên, null là không bật. Chỉ đổi ở luồng chính. */
    private Wake wake;

    private void waitForName() {
        if (wake != null || !Voice.canWake(this)) return;
        wake = new Wake(this) {
            @Override boolean busy() { return sound != null || asking != null || chatting || following && card != null; } // đọc trả lời, nghe chen, nghe thêm đều là đang bận

            @Override Sound microphone() { return newSound("test_goi"); }

            @Override String decode(float[] samples) throws IOException { return VoiceService.this.decode(samples); }

            @Override void called(final Sound rest) {
                main.post(new Runnable() {
                    @Override public void run() {
                        if (wake != null && !busy() && !KeyHook.inCall(VoiceService.this)) listen(false, rest);
                        else if (rest != null) rest.close();
                    }
                });
            }

            @Override void off() {
                wake = null;
                main.removeCallbacks(quit);
                main.post(quit); // tắt là trả máy lại hết, khỏi đợi
            }
        };
    }

    private void dropReader() {
        synchronized (readerLock) {
            if (reader != null) reader.close();
            reader = null;
        }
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
                        waitForName();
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
        following = false;
        if (!chatting) return;
        chatting = false;
        free();
        finish(VoiceCard.INFO, OVER, "");
    }

    /** Đang trò chuyện thì giữ luôn, kẻo nhạc cứ phát lên rồi lại tắt giữa hai câu. */
    private void hold() {
        hold(false);
    }

    /** Nhạc đang chạy thì nhờ Android vặn nhỏ dần rồi mới cho ngưng, khỏi tắt cái rụp. Lúc trả lại nó cũng tự to dần. @param soft chỉ vặn nhỏ, không ngưng */
    private synchronized void hold(boolean soft) {
        if (held != null && (soft || !heldSoft)) return;
        heldSoft = soft;
        boolean music = getSystemService(AudioManager.class).isMusicActive();
        if (!soft) musicBefore = music;
        focus(soft || music ? AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK : AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE);
        if (!soft && music) main.postDelayed(stopMusic, FADE_MS);
    }

    /** Đang chỉ vặn nhỏ nhạc thôi. Sau đó phải hỏi lại thì vẫn cần ngưng hẳn mới nghe rõ câu trả lời. */
    private boolean heldSoft;
    private static final long FADE_MS = 300;
    /** Lúc bấm nói có nhạc đang chạy không: "dừng nhạc", "mở nhạc" cần biết. */
    private volatile boolean musicBefore;
    private final Runnable stopMusic = new Runnable() {
        @Override public void run() {
            synchronized (VoiceService.this) {
                if (held != null) focus(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE);
            }
        }
    };

    private void focus(int gain) {
        held = new AudioFocusRequest.Builder(gain)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setOnAudioFocusChangeListener(others, main).build();
        getSystemService(AudioManager.class).requestAudioFocus(held); // nhạc tạm ngưng, kẻo micro nghe toàn tiếng nhạc
    }

    /** Trả tiếng lại cho nhạc, trừ khi còn đang trò chuyện. */
    private synchronized void free() {
        if (held == null || chatting) return;
        main.removeCallbacks(stopMusic);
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

    private void speak(Sound from, List<String> sentences) throws IOException, InterruptedException {
        final Iterator<String> all = sentences.iterator();
        aloud(from, new Speaker.Source() {
            @Override public String next() { return all.hasNext() ? all.next() : null; }
        });
        spoken(from);
    }

    /** Đọc câu trả lời lên. Chạy ở luồng work, tiếng phát ở luồng ear. */
    private void aloud(final Sound from, Speaker.Source sentences) throws IOException, InterruptedException {
        Speaker.Reader voice = reader();
        chatting = true;
        hold();
        final CutIn cut = new CutIn();
        cut.start();
        try {
        Speaker.say(voice, sentences, ear, new Speaker.Listener() {
            @Override public boolean stopped() { return stopForCall(from) || cut.heard; }

            @Override public boolean cutIn() { return othersTalk(); }

            @Override public float gain() { return Config.gain(VoiceService.this); }

            @Override public void reading(final String sentence) {
                Log.i(TAG, "đọc: " + sentence);
                cut.reading(sentence);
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
        } finally {
            cut.end();
        }
    }

    /** Đọc xong, hay bị bảo thôi: tới lượt người ta nói. */
    private void spoken(Sound from) {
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
        listen(false, null);
    }

    /** Vừa làm xong một lệnh: nghe thêm vài giây, khỏi phải bấm lại. */
    private volatile boolean following;
    /** Đang nghe thêm mà bấm nút: nghe lại từ đầu. */
    private boolean again;

    /** @param begun gọi tên rồi nói luôn lệnh thì đây là micro đang mở sẵn, null là mở mới */
    private void listen(boolean follow, Sound begun) {
        main.removeCallbacks(more);
        if (sound != null && sound.follow) {
            again = true;
            sound.stopped = true;
            return;
        }
        following = false;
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
            if (begun != null) begun.close();
            load(Voice.EAR, true);
            finish(VoiceCard.LOADING, progress(Voice.EAR), "30 MB, một lần. Xong máy sẽ báo.");
            return;
        }
        final Sound mine = begun != null ? begun : newSound(follow ? "test_tiep" : "test_tieng");
        if (chatting) mine.chat();
        else if (follow) mine.follow();
        button = Config.howToTalk(this);
        sound = mine;
        prepareToListen();
        if (follow) Log.i(TAG, "nghe thêm");
        show(VoiceCard.LISTEN, follow ? "Nói tiếp đi" : "Đang nghe", chatting ? "Bấm nút để thôi" : follow ? "Không nói gì thì thôi" : "Thử nói “" + HINTS[hint++ % HINTS.length] + "”");
        ear.execute(new Runnable() {
            @Override public void run() { hear(mine); }
        });
    }

    private static void dropGemini() {
        new Thread("thoi") {
            @Override public void run() { Gemini.cancel(); }
        }.start();
    }

    /** Mọi lệnh hiểu được, kể cả mở app. Hỏi tên từng app thì lâu, nên hỏi sẵn trong lúc người ta còn đang nói. */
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
    private static Sound newSound(String test) {
        try {
            return (Sound) Class.forName("vn.cockpit.keyhook.TiengGia").getDeclaredConstructor(String.class).newInstance(test);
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
                final Phrases.Command c = match(text, known());
                if (from.follow && c == null) return 0; // có khi là tiếng nhạc: đừng hiện bậy lên thẻ
                Log.i(TAG, "nghe dở: " + text);
                main.post(new Runnable() {
                    @Override public void run() { if (card != null && sound == from && !from.stopped) card.words(capital(text)); }
                });
                return Phrases.pause(text, c, known());
            }
        };
        early = null;
        if (!from.follow) new Thread("noi-san") {
            @Override public void run() { Gemini.warm(VoiceService.this); }
        }.start();
        try {
            hold(from.follow);
            if (!from.follow && !from.begun()) beep();
            if (!from.begun()) from.open();
            said = from.listen(new Sound.Level() {
                @Override public boolean cutIn() { return othersTalk() && !stopForCall(from); }

                @Override public void at(final float level) {
                    if (stopForCall(from)) return;
                    main.post(new Runnable() {
                        @Override public void run() { pulse(level); }
                    });
                }

                @Override public int soFar(float[] all, int length) {
                    int enough = live.soFar(all, length);
                    if (!from.follow) askEarly(from, live.whole(from.lastVoiceMs));
                    return enough;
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
        final String sofar = live.end(), whole = live.whole(from.lastVoiceMs);
        if (from.stopped) {
            done();
            return;
        }
        if (from.follow && (problem != null || from.silent || !from.spoke)) {
            quiet();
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
            @Override public void run() { if (sound == from && !from.stopped && !from.follow) show(VoiceCard.BUSY, sofar.isEmpty() ? "Chờ chút" : capital(sofar), ""); }
        });
        work.execute(new Runnable() {
            @Override public void run() {
                try {
                    String heard = whole != null ? whole : decode(samples); // đã nghe trọn câu rồi thì khỏi giải lại
                    if (from.stopped) { // bấm thôi trong lúc đang hiểu
                        done();
                        return;
                    }
                    if (from.follow) {
                        Phrases.Command next = match(heard, known());
                        if (next == null || !Phrases.exactly(heard, next) && !next.action.startsWith(Config.SONG)) quiet();
                        else {
                            Log.i(TAG, "nghe thêm được: " + heard);
                            take(next, heard);
                        }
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

    /** Nghe thêm mà không có gì: cất thẻ, không báo lỗi. */
    private void quiet() {
        done();
        main.post(new Runnable() {
            @Override public void run() { if (sound == null && asking == null) hide.run(); }
        });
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
        boolean talks = Voice.talks(this), wordy = chatting && talks && heard.split(" ").length > WORDY;
        Phrases.Command command = wordy ? null : match(heard, commands);
        List<String> reply = Collections.emptyList();
        String unsure = "Nghe được: “" + heard + "”", title = "Không rõ lệnh", wish = "ra lệnh cho xe";
        boolean asked = command == null && Gemini.ready(this);
        if (asked) {
            waiting(from, "“" + heard + "”");
            if (!role().equals(turnsRole)) turns.clear(); // vai mới mà còn mấy câu theo vai cũ thì nó nói theo kiểu cũ
            turnsRole = role();
            try {
                final Asking sent = asked(heard, talks);
                final String first = talks ? sent.next() : null;
                if (first != null) { // có câu đầu là đọc liền, câu sau về tới đâu đọc tới đó
                    aloud(from, new Speaker.Source() {
                        private String one = first;

                        @Override public String next() throws InterruptedException {
                            String now = one == null ? sent.next() : one;
                            one = null;
                            return now;
                        }
                    });
                    if (!sent.answer.isDone()) dropGemini(); // bị bảo thôi giữa chừng
                    else {
                        Gemini.Answer all = sent.get();
                        Log.i(TAG, "Gemini: " + all.titles);
                        keep(heard, all);
                        remember(heard, all);
                    }
                    spoken(from);
                    return;
                }
                Gemini.Answer answer = sent.get();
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
        boolean guessed = asked && command != null;
        if (wordy) { // không hỏi được Gemini thì tự hiểu lấy
            command = match(heard, commands);
            guessed = false;
        }
        if (command != null && talks) remember(heard, new Gemini.Answer(wish, Arrays.asList(command.title.split(", ")), ""));
        if (command == null && !reply.isEmpty()) speak(from, reply);
        else if (command == null) result(null, title, unsure);
        else take(command, heard, guessed);
    }

    /** Một câu đang hỏi Gemini, ở luồng riêng. Câu trả lời về tới đâu thì lấy ra đọc được tới đó. */
    private final class Asking {
        final String heard;
        final FutureTask<Gemini.Answer> answer;
        private final BlockingQueue<String> said = new LinkedBlockingQueue<>();

        Asking(final String heard, final List<Gemini.Turn> before) {
            this.heard = heard;
            answer = new FutureTask<Gemini.Answer>(new Callable<Gemini.Answer>() {
                @Override public Gemini.Answer call() throws Exception {
                    return Gemini.askFast(VoiceService.this, heard, before, before == null ? null : new Gemini.Hearer() {
                        @Override public void said(String sentence) { said.add(sentence); }
                    });
                }
            }) {
                @Override protected void done() { said.add(""); }
            };
            new Thread(answer, "hoi-gemini").start();
        }

        /** Câu kế, chưa có thì chờ. @return null là hết */
        String next() throws InterruptedException {
            String one = said.take();
            if (!one.isEmpty()) return one;
            said.add(""); // ai hỏi nữa cũng biết là hết
            return null;
        }

        Gemini.Answer get() throws Gemini.Refused, IOException, org.json.JSONException, InterruptedException {
            try {
                return answer.get();
            } catch (ExecutionException e) {
                Throwable why = e.getCause();
                if (why instanceof Gemini.Refused) throw (Gemini.Refused) why;
                if (why instanceof IOException) throw (IOException) why;
                if (why instanceof org.json.JSONException) throw (org.json.JSONException) why;
                throw new IOException(why);
            }
        }
    }

    /** Câu hỏi gửi đi từ lúc người ta vừa ngừng, chưa chắc đã nói hết. */
    private volatile Asking early;

    /** Vừa ngừng nói là hỏi luôn, trong lúc máy còn chờ xem có nói tiếp không. Mỗi lần nghe chỉ hỏi trước một câu, kẻo tốn lượt miễn phí. */
    private void askEarly(Sound from, String heard) {
        if (early != null || heard == null || from.stopped || Phrases.hangs(heard) || !role().equals(turnsRole) && !turns.isEmpty() || !Gemini.ready(this)) return;
        boolean talks = Voice.talks(this);
        if (!(chatting && talks && heard.split(" ").length > WORDY) && match(heard, known()) != null) return;
        early = new Asking(heard, talks ? new ArrayList<>(turns) : null);
    }

    private Asking asked(String heard, boolean talks) {
        Asking sent = early;
        early = null;
        return sent != null && sent.heard.equals(heard) ? sent : new Asking(heard, talks ? new ArrayList<>(turns) : null);
    }

    /**
     * Máy đang đọc mà người ta nói "thôi", "khoan đã", hay gọi tên nó: ngưng, nghe người ta nói.
     * Micro nghe cả tiếng loa nên không dựa vào to nhỏ, phải nghe ra chữ mà máy không đọc.
     */
    private final class CutIn extends Thread {
        volatile boolean heard;
        private final Sound mic = newSound("test_chen").whole();
        private volatile boolean over;
        private volatile String reading = "", before = "";
        private String last = "";
        private long next;

        CutIn() {
            super("nghe-chen");
        }

        void reading(String sentence) {
            before = reading;
            reading = sentence;
        }

        void end() {
            over = true;
            mic.stopped = true;
            try {
                join(600); // trả micro lại rồi mới nghe câu kế
            } catch (InterruptedException e) {
                interrupt();
            }
        }

        @Override public void run() {
            if (tooSlow) return;
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            try {
                mic.open();
                mic.listen(new Sound.Level() {
                    @Override public boolean cutIn() { return false; }

                    @Override public void at(float level) { }

                    @Override public int soFar(float[] all, int length) {
                        look(all, length);
                        return CUT_MOST_MS;
                    }
                });
            } catch (Throwable t) {
                Log.i(TAG, "không nghe chen được: " + t); // thì bấm nút như cũ
            } finally {
                mic.close();
            }
        }

        private void look(float[] all, int length) {
            long begun = SystemClock.elapsedRealtime();
            if (over || begun < next) return;
            String now;
            try {
                now = decode(Arrays.copyOfRange(all, Math.max(0, length - CUT_WINDOW), length));
            } catch (IOException e) {
                over = true;
                return;
            }
            long took = SystemClock.elapsedRealtime() - begun;
            next = begun + took + Math.max(CUT_GAP_MS, 2 * took);
            if (took > CUT_SLOW_MS) { // chip yếu: để sức cho giọng đọc, kẻo đọc bị ngắc
                Log.i(TAG, "giải mất " + took + " ms, thôi nghe chen");
                tooSlow = mic.stopped = true;
            }
            String cut = Phrases.cuts(now, before + " " + reading, Config.geminiName(VoiceService.this));
            // Một tiếng thì dễ nghe lộn: phải nghe ra hai lần liền.
            if (!over && !cut.isEmpty() && (cut.contains(" ") || cut.equals(last))) {
                Log.i(TAG, "nói chen: " + cut);
                heard = mic.stopped = true;
            }
            last = cut;
        }
    }

    private static final int CUT_WINDOW = Sound.RATE * 16 / 10, CUT_MOST_MS = 60_000;
    private static final long CUT_GAP_MS = 250, CUT_SLOW_MS = 500;
    private static volatile boolean tooSlow;

    private void take(Phrases.Command command, String heard) {
        take(command, heard, false);
    }

    /** Hiểu rồi: việc nào phải hỏi lại thì hỏi, còn lại làm luôn. @param guessed Gemini đoán ra chứ máy không nghe đúng câu lệnh: kính thì lúc nào cũng hỏi */
    private void take(Phrases.Command command, String heard, boolean guessed) {
        List<String> actions = actions(command);
        if (Config.NONE.equals(command.action)) result(null, "Đã thôi", "");
        else if (needsConfirm(actions) && (guessed || Config.asksGlass(this) || !Phrases.namesGlass(heard))) ask(command, command.title + " nha?", "", Clips.question(actions), ASK_MS);
        else result(command, command.title, "“" + heard + "”");
    }

    /** Từng việc của lệnh này: "đóng hết kính rồi bật điều hòa" là hai việc. */
    private static List<String> actions(Phrases.Command command) {
        return command.action.startsWith(Vehicle.PREFIX) ? Vehicle.parts(command.action) : Collections.singletonList(command.action);
    }

    private static boolean needsConfirm(List<String> actions) {
        for (String one : actions) if (one.startsWith(Vehicle.PREFIX) && Vehicle.needsConfirm(one)) return true;
        return false;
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
        if (command == null) command = Phrases.match(Phrases.uncalled(heard, Config.geminiName(this)), commands);
        String rest = command == null ? Wake.rest(heard, Wake.name(this)) : null; // "bốn ở bật điều hòa": tiếng "ơi" cũng nghe chệch
        return rest == null ? command : Phrases.match(rest, commands);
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
     * @param then gật thì xe làm gì, để trống khi tên việc nằm sẵn trong câu hỏi
     */
    private void ask(final Phrases.Command command, final String title, final String then, final String aloud, final long lasts) {
        main.post(new Runnable() {
            @Override public void run() {
                if (asking != null) answered(asking);
                sound = null;
                boolean silent = KeyHook.inCall(VoiceService.this), hears = !silent && Voice.possible(VoiceService.this) && Voice.EAR.ready(VoiceService.this) && !loading.contains(Voice.EAR);
                final Question q = asking = new Question(command, aloud, lasts, hears, silent);
                Log.i(TAG, "hỏi lại: " + command.title);
                show(VoiceCard.ASK, title, how(button, hears, then) + "\nĐể yên là thôi");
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
        if (answered(q)) result(q.command, q.command.title, "");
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

                    @Override public float gain() { return Config.gain(VoiceService.this); }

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
        final Sound from = newSound("test_tieng").answer(left);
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
                if (reply == Phrases.YES) result(q.command, q.command.title, "");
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
        else ask(new Phrases.Command(Vehicle.glass(glass, 0), Vehicle.closing(glass)), left, " là đóng", !roof ? LEFT_GLASS : glass == Vehicle.ROOF ? LEFT_ROOF : LEFT_BOTH, REMIND_MS);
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

    private static final String SAMPLE = "Chúc đi đường bình an.";

    /** Máy vừa lên thì mạng chưa có ngay. */
    private static final long NET_MS = 12_000;

    /** Lên xe thì chào một câu. Có Gemini thì nó chào theo vai chủ xe giao, không thì đọc câu có sẵn. @param degrees null là không biết ngoài trời mấy độ @param sample chỉ đọc thử một câu có sẵn */
    private void greet(final String degrees, final boolean sample) {
        if (sound != null || asking != null || sample && chatting || KeyHook.inCall(this)) return;
        final Sound mine = greeting = sound = new Sound(); // không mở micro, chỉ để giữ lượt
        work.execute(new Runnable() {
            @Override public void run() {
                try {
                    greet(mine, degrees, sample);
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

    private void greet(final Sound mine, String degrees, final boolean sample) throws IOException, InterruptedException {
        String part = Greeting.partOfDay(new Date());
        final String name = Config.geminiName(this);
        List<String> words = Collections.emptyList();
        if (!sample && Voice.talks(this)) {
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

            @Override public float gain() { return Config.gain(VoiceService.this); }

            @Override public void reading(final String sentence) {
                Log.i(TAG, (sample ? "đọc thử: " : "chào: ") + sentence);
                if (sample) return; // đang mở Cài đặt, đừng che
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
            String clip = sample ? SAMPLE : Greeting.plain(part, null);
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
        return all;
    }

    private void result(final Phrases.Command command, String said, final String more) {
        final String title = chatting && "Đã thôi".equals(said) ? OVER : said;
        boolean small = command != null, some = false;
        if (command != null) for (String one : actions(command)) {
            some |= one.startsWith(Vehicle.PREFIX);
            some |= WAITED.contains(one) || one.startsWith(Config.SONG);
            small &= one.startsWith(Vehicle.PREFIX) || SMALL.contains(one);
        }
        final boolean car = some, follows = command != null && !chatting && button != null && (small || FOLLOWED.contains(command.action));
        if (!small) chatting = false;
        free(); // trước khi làm: “phát nhạc” phải thấy nhạc đang chạy hay không
        main.post(new Runnable() {
            @Override public void run() {
                // Lệnh cho xe: chưa biết xe có làm không, chờ phần xử lý phím báo lại rồi mới hiện dấu tích.
                following = follows;
                if (car) working(title, command.action.startsWith(Config.SONG) ? "Đang tìm bài…" : more);
                else {
                    finish(command != null ? VoiceCard.DONE : "Đã thôi".equals(title) || OVER.equals(title) ? VoiceCard.INFO
                            : title.startsWith(STILL_LOADING) ? VoiceCard.LOADING : VoiceCard.FAIL, title, more);
                    if (chatting || following) next(NEXT_MS);
                }
                Intent i = KeyHook.command(VoiceService.this, "noi").putExtra("nghe", more.isEmpty() ? title : title + (more.startsWith("“") ? " " : ". ") + more);
                if (command != null) i.putExtra("viec", command.action);
                sendBroadcast(i.putExtra("nhac", musicBefore));
            }
        });
        done();
    }

    /** Nhạc thì chờ nghe thấy rồi mới báo xong. */
    private static final List<String> WAITED = Arrays.asList(Config.SAY_PLAY, Config.SAY_PAUSE, Config.SAY_VOICE_UP, Config.SAY_VOICE_DOWN);
    /** Xong mấy việc này, và việc của xe, thì nghe thêm. Mở app, mở bài thì thôi: người ta xem, nghe cái đó rồi. */
    private static final List<String> FOLLOWED = Arrays.asList(Config.SAY_NEXT, Config.SAY_PREVIOUS, Config.SAY_PAUSE);
    private static final String OVER = "Nói chuyện xong";

    private void done() {
        free();
        main.post(new Runnable() {
            @Override public void run() {
                sound = null;
                rest();
                if (!again) return;
                again = false;
                listen();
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
        main.postDelayed(hide, title.startsWith("Phát ") ? MUSIC_MS : WORK_MS);
        if (chatting) next(WORK_MS);
    }

    private void finish(int state, String title, String more) {
        log(title, more);
        show(state, title, more);
        if (!chatting && (state == VoiceCard.DONE || state == VoiceCard.FAIL)) Chime.ring(main, state == VoiceCard.DONE);
        main.postDelayed(hide, state == VoiceCard.FAIL || state == VoiceCard.LOADING ? SHOW_LONG_MS : SHOW_MS);
    }

    /** Phần xử lý phím báo lệnh vừa rồi ra sao. @param problem null là xong */
    private void report(String problem, String told) {
        boolean busy = sound != null || asking != null; // đã sang câu khác rồi thì đừng đè lên thẻ của câu đó
        if (problem == null) {
            if (!busy && card != null && card.state() == VoiceCard.BUSY) {
                finish(VoiceCard.DONE, told == null ? cardTitle : told, "");
                if (chatting || following) next(NEXT_MS);
            }
        } else if (busy) KeyHook.toast(this, problem);
        else {
            following = false;
            finish(VoiceCard.FAIL, problem, "");
            if (chatting) next(NEXT_FAIL_MS);
        }
    }
}
