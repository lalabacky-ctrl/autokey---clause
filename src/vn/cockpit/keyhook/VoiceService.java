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
import java.util.List;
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
    /** Lời báo không được thì để lâu hơn, còn kịp đọc. */
    private static final long SHOW_FAIL_MS = 4_000;
    /** Chờ xe trả lời lâu hơn chừng này thì cất thẻ. Xe báo sau thì hiện lại. */
    private static final long WORK_MS = 9_000;
    /** Gợi ý lúc đang nghe, mỗi lần một câu. */
    private static final String[] HINTS = {"bật điều hòa", "hai mươi bốn độ", "hạ kính một nửa", "mở YouTube", "bài kế", "nóng quá", "mở camera"};
    private static int hint;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final ExecutorService ear = Executors.newSingleThreadExecutor();
    private OfflineRecognizer recognizer;
    private Sound sound;
    private boolean loading;

    /** Lệnh đang chờ người lái bấm nút đồng ý. */
    private Phrases.Command asking;
    private long askedAt;
    private final Runnable forget = new Runnable() {
        @Override public void run() {
            main.removeCallbacks(this);
            if (asking == null) return;
            asking = null;
            heardAll();
        }
    };

    private VoiceCard card;

    private final Runnable quit = new Runnable() {
        @Override public void run() {
            if (loading || sound != null) return;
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
            if (intent != null && Voice.LOAD.equals(intent.getAction())) load();
            else if (intent != null && Voice.LISTEN.equals(intent.getAction())) listen();
            else if (intent != null && Voice.REPORT.equals(intent.getAction())) report(intent.getStringExtra("loi"));
            else if (intent != null && Voice.GEMINI.equals(intent.getAction())) setGemini(intent.getStringExtra("ma"));
        } catch (Throwable t) {
            Log.w(TAG, "lỗi phần giọng nói", t);
            finish(VoiceCard.FAIL, "Giọng nói bị lỗi", String.valueOf(t.getMessage()));
        }
        rest();
        return START_NOT_STICKY;
    }

    private void rest() {
        main.removeCallbacks(quit);
        main.postDelayed(quit, IDLE_MS);
    }

    // ---------------- tải mô hình ----------------

    private void load() {
        if (loading) return;
        loading = true;
        Config.setVoiceState(this, Config.VOICE_LOADING + 0);
        work.execute(new Runnable() {
            @Override public void run() {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                String state;
                try {
                    if (!Voice.possible(VoiceService.this)) throw new IllegalStateException("loại chip này không chạy được");
                    Voice.load(VoiceService.this, new Voice.Progress() {
                        private int last;

                        @Override public void at(int percent) {
                            if (percent < last + 2) return; // ghi thưa thôi, mỗi lần ghi là cả máy chép lại file cài đặt
                            last = percent;
                            Config.setVoiceState(VoiceService.this, Config.VOICE_LOADING + percent);
                        }
                    });
                    recognizer(); // mở thử luôn: máy không chạy được thì biết ngay từ bây giờ
                    state = Config.VOICE_READY;
                } catch (Throwable t) {
                    Log.w(TAG, "không chuẩn bị được giọng nói", t);
                    state = Config.VOICE_FAILED + (t.getMessage() == null ? t.toString() : t.getMessage());
                }
                Config.setVoiceState(VoiceService.this, state);
                Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT);
                main.post(new Runnable() {
                    @Override public void run() {
                        loading = false;
                        rest();
                    }
                });
            }
        });
    }

    /** Chỉ gọi ở luồng work. */
    private OfflineRecognizer recognizer() throws IOException {
        if (recognizer == null) recognizer = Voice.open(this);
        return recognizer;
    }

    // ---------------- nghe và hiểu ----------------

    private void listen() {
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
            sound.stopped = true;
            ear.execute(new Runnable() {
                @Override public void run() { Gemini.cancel(); }
            });
            finish(VoiceCard.INFO, "Đã thôi", "");
            return;
        }
        if (loading) {
            finish(VoiceCard.INFO, "Đang tải giọng nói", "Chờ tải xong rồi bấm lại.");
            return;
        }
        if (!Voice.ready(this)) { // file bị dọn mất
            Config.setVoiceState(this, "");
            finish(VoiceCard.FAIL, "Chưa tải giọng nói", "Vào AutoKey, Cài đặt, Ra lệnh giọng nói.");
            return;
        }
        final Sound mine = newSound();
        sound = mine;
        show(VoiceCard.LISTEN, "Đang nghe", "Thử nói “" + HINTS[hint++ % HINTS.length] + "”");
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

    /** Bản giả lập không có micro thật nên có lớp thu tiếng riêng. */
    private static Sound newSound() {
        try {
            return (Sound) Class.forName("vn.cockpit.keyhook.TiengGia").getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            return new Sound();
        }
    }

    private void hear(final Sound from) {
        AudioManager audio = getSystemService(AudioManager.class);
        AudioFocusRequest focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).build();
        float[] said = null;
        String problem = null;
        try {
            audio.requestAudioFocus(focus); // nhạc tạm ngưng, kẻo micro nghe toàn tiếng nhạc
            beep();
            from.open();
            said = from.listen(new Sound.Level() {
                @Override public void at(final float level) {
                    main.post(new Runnable() {
                        @Override public void run() { pulse(level); }
                    });
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "không thu được tiếng", t);
            String holder = Talk.listener(VoiceService.this);
            problem = holder == null ? "Không nghe được: " + t.getMessage() : "Micro đang bị " + holder + " giữ";
        } finally {
            from.close();
            audio.abandonAudioFocusRequest(focus);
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
                    if (heard.isEmpty()) result(null, "Không nghe thấy gì", "Bấm nút rồi nói ngay sau tiếng bíp.");
                    else understand(from, heard);
                } catch (Throwable t) {
                    Log.w(TAG, "không nhận được giọng", t);
                    result(null, "Giọng nói bị lỗi", String.valueOf(t.getMessage()));
                }
            }
        });
    }

    private void understand(Sound from, String heard) throws ReflectiveOperationException {
        List<Phrases.Command> commands = commands();
        Phrases.Command command = Phrases.match(heard, commands);
        String unsure = "Nghe được: “" + heard + "”";
        if (command == null && Gemini.ready(this)) {
            waiting(from, "“" + heard + "”");
            try {
                List<String> titles = Gemini.ask(this, heard);
                Log.i(TAG, "Gemini: " + titles);
                command = Phrases.chosen(heard, titles, commands);
            } catch (Gemini.Refused e) {
                unsure = e.getMessage();
                if (e.badKey) Config.setGeminiState(this, Config.GEMINI_FAILED + e.getMessage());
            } catch (IOException | org.json.JSONException e) {
                Log.w(TAG, "không hỏi được Gemini", e);
                if (!from.stopped) unsure = "Gemini không trả lời. " + unsure;
            }
            if (from.stopped) { // bấm thôi trong lúc chờ
                done();
                return;
            }
        }
        if (command == null) result(null, "Không rõ lệnh", unsure);
        else if (Config.NONE.equals(command.action)) result(null, "Đã thôi", "");
        else if (Vehicle.needsConfirm(command.action)) ask(command);
        else result(command, command.title, "“" + heard + "”");
    }

    private void waiting(final Sound from, final String heard) {
        main.post(new Runnable() {
            @Override public void run() { if (sound == from && !from.stopped) show(VoiceCard.BUSY, "Đang hỏi Gemini", heard); }
        });
    }

    /** @param key null là tắt, rỗng là thử lại mã khóa đã lưu */
    private void setGemini(final String key) {
        Config.setGeminiState(this, key == null ? "" : Config.GEMINI_TRYING);
        work.execute(new Runnable() {
            @Override public void run() {
                String state = key == null ? "" : Config.GEMINI_ON;
                try {
                    if (key == null || !key.isEmpty()) Gemini.save(VoiceService.this, key);
                    if (key != null) Gemini.ask(VoiceService.this, "trong này ngộp thở quá");
                } catch (Gemini.Refused e) {
                    if (e.badKey) state = Config.GEMINI_FAILED + e.getMessage(); // hết lượt hay quá tải thì mã khóa vẫn tốt
                } catch (Exception e) {
                    Log.w(TAG, "không thử được Gemini", e);
                    state = Config.GEMINI_FAILED + "Chưa thử được, xem lại mạng";
                }
                Config.setGeminiState(VoiceService.this, state);
            }
        });
    }

    /** Kính và cửa sổ trời: hỏi lại bằng thẻ nổi, bấm nút lần nữa mới làm. */
    private void ask(final Phrases.Command command) {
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
            if (Talk.CLAUDE.equals(a.packageName) && Config.talks(this)) names.addAll(Phrases.chat());
            all.add(Phrases.openApp(Config.APP_PREFIX + a.packageName + "/" + a.name, label, names));
        }
        return all;
    }

    private void result(final Phrases.Command command, final String title, final String more) {
        main.post(new Runnable() {
            @Override public void run() {
                // Lệnh cho xe: chưa biết xe có làm không, chờ phần xử lý phím báo lại rồi mới hiện dấu tích.
                if (command != null && command.action.startsWith(Vehicle.PREFIX)) working(title, more);
                else finish(command != null ? VoiceCard.DONE : "Đã thôi".equals(title) ? VoiceCard.INFO : VoiceCard.FAIL, title, more);
                Intent i = KeyHook.command(VoiceService.this, "noi").putExtra("nghe", more.isEmpty() ? title : title + " " + more);
                if (command != null) i.putExtra("viec", command.action);
                sendBroadcast(i);
            }
        });
        done();
    }

    private void done() {
        main.post(new Runnable() {
            @Override public void run() {
                sound = null;
                rest();
                heardAll();
            }
        });
    }

    /** Báo phần xử lý phím là nghe xong, micro đã rảnh. */
    private void heardAll() {
        sendBroadcast(KeyHook.command(this, "nghe_xong"));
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
    }

    private void finish(int state, String title, String more) {
        log(title, more);
        show(state, title, more);
        main.postDelayed(hide, state == VoiceCard.FAIL ? SHOW_FAIL_MS : SHOW_MS);
    }

    /** Phần xử lý phím báo lệnh vừa rồi ra sao. @param problem null là xong */
    private void report(String problem) {
        boolean busy = sound != null || asking != null; // đã sang câu khác rồi thì đừng đè lên thẻ của câu đó
        if (problem == null) {
            if (!busy && card != null && card.state() == VoiceCard.BUSY) finish(VoiceCard.DONE, cardTitle, "");
        } else if (busy) KeyHook.toast(this, problem);
        else finish(VoiceCard.FAIL, problem, "");
    }
}
