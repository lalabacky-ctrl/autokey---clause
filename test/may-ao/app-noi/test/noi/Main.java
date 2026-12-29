package test.noi;

import android.app.Activity;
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
 * mới mở. Cài đặt chung test_noi = thieu là không có nút nói chuyện, = cham là hiện trễ 6 giây.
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
                v.setContentDescription(on ? "End voice mode" : "Voice mode");
                Log.i("AppNoi", on ? "bat noi chuyen" : "tat noi chuyen");
            });
        }, "cham".equals(kind) ? 6000 : 1500);
    }

    private Button button(LinearLayout bar, final String name) {
        Button b = new Button(this);
        b.setContentDescription(name);
        b.setOnClickListener((View v) -> Log.i("AppNoi", "cham nham " + name));
        bar.addView(b, 120, 120);
        return b;
    }
}
