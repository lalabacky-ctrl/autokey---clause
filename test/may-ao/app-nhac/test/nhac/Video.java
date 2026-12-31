package test.nhac;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

/** Màn hình xem video GIẢ: nhận đường dẫn như YouTube thật, mở ra là phát luôn. */
public class Video extends Activity {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        play(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { play(i); }

    private void play(Intent i) {
        Log.i("AppNhac", getPackageName() + " mo video: " + i.getDataString());
        startService(new Intent(this, Player.class).setAction("phat"));
    }
}
