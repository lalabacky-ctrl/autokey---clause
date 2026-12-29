package test.noi;

import android.app.Activity;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * App giả có hàng nút như app nói chuyện: đính kèm, đọc cho gõ chữ, nói chuyện. Hàng nút hiện trễ 1,5 giây như app thật lúc
 * mới mở. Cài đặt chung test_noi = thieu là không có nút nói chuyện, = cham là hiện trễ 6 giây,
 * = dong là nút kết thúc chỉ tên Close, = mu là không có nút kết thúc nào nhận ra được.
 */
public class Main extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        TextView chat = new TextView(this);
        chat.setText("Start voice mode");  // chữ trong cuộc trò chuyện, không phải nút
        chat.setClickable(true);
        chat.setOnClickListener(v -> Log.i("AppNoi", "cham nham chu"));
        root.addView(chat);
        final LinearLayout bar = new LinearLayout(this);
        root.addView(bar, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.RIGHT));
        setContentView(root);
        final String kind = Settings.Global.getString(getContentResolver(), "test_noi");
        root.postDelayed(() -> {
            button(bar, "Attach");
            button(bar, "Voice dictation");
            if ("thieu".equals(kind)) return;
            Button talk = button(bar, "Voice mode");
            talk.setOnClickListener(v -> {
                boolean on = "Voice mode".contentEquals(v.getContentDescription());
                v.setContentDescription(!on ? "Voice mode" : "mu".equals(kind) ? "Orb" : "dong".equals(kind) ? "Close" : "End voice mode");
                mic(on);
                Log.i("AppNoi", on ? "bat noi chuyen" : "tat noi chuyen");
            });
        }, "cham".equals(kind) ? 6000 : 1500);
    }

    /** Lúc nói chuyện thì giữ micro thật, như app thật. */
    private static AudioRecord record;

    private static void mic(boolean on) {
        try {
            if (record != null) record.release();
            record = null;
            if (!on) return;
            record = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, 32000);
            record.startRecording();
            Log.i("AppNoi", "giu micro: " + (record.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING));
        } catch (RuntimeException e) {
            Log.w("AppNoi", "khong mo duoc micro", e);
        }
    }

    private Button button(LinearLayout bar, final String name) {
        Button b = new Button(this);
        b.setContentDescription(name);
        b.setOnClickListener((View v) -> Log.i("AppNoi", "cham nham " + name));
        bar.addView(b, 120, 120);
        return b;
    }
}
