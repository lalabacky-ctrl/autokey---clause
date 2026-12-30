package vn.cockpit.keyhook;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * Lên xe thì chào, tắt máy mà quên đóng kính thì nhắc. Chạy ở phần xử lý phím vì chỉ phần này lúc nào cũng sống;
 * nói ra lời là việc của VoiceService. Xe không cho biết lúc tắt máy hay kính đang mở thì im, không đoán.
 */
final class Greeter {
    private static final String TAG = "AutoKey";
    /** Máy vừa lên còn bận dựng màn hình: chờ chừng này rồi mới chào. */
    private static final long CALM_MS = 8_000;
    /** Chưa chào được (chưa nổ máy, đang lùi, đang gọi điện) thì chừng này sau xem lại, quá lâu thì thôi. */
    private static final long CHECK_MS = 3_000, PATIENCE_MS = 10 * 60_000;
    /** Ghé mua đồ rồi lên xe lại thì khỏi chào nữa. */
    private static final long AGAIN_MS = 3_600_000;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Runnable waiting;

    private Greeter() {
    }

    /** Gọi một lần, lúc phần phím bắt đầu chạy. */
    static void watch(final Context app) {
        Vehicle.watch(app, new Vehicle.Parked() {
            @Override public void leftOpen(int glass) {
                if (!Config.reminds(app)) return;
                KeyHook.note(app, "Tắt máy, " + Vehicle.left(glass).toLowerCase(), null);
                try {
                    Voice.remind(app, glass);
                } catch (ReflectiveOperationException e) {
                    Log.w(TAG, "không nhắc được", e);
                }
            }
        });
    }

    /** Máy vừa lên hay vừa thức dậy. */
    static void arrived(final Context app) {
        MAIN.removeCallbacks(waiting);
        waiting = new Runnable() {
            private long left = PATIENCE_MS;

            @Override public void run() {
                try {
                    if (!Config.greets(app) || (left -= CHECK_MS) < 0) return;
                    if (!KeyHook.booted() || Boolean.FALSE.equals(Vehicle.running()) || KeyHook.inCall(app) || !KeyHook.canStartApp() || KeyHook.cameraShown()) MAIN.postDelayed(this, CHECK_MS);
                    else greet(app);
                } catch (Throwable t) {
                    Log.w(TAG, "không chào được", t);
                }
            }
        };
        MAIN.postDelayed(waiting, CALM_MS);
    }

    private static void greet(final Context app) {
        long now = System.currentTimeMillis();
        if (Math.abs(now - Config.greetedAt(app)) < AGAIN_MS) return;
        Config.setGreetedAt(app, now);
        Vehicle.outside(app, new Vehicle.Weather() {
            @Override public void at(Integer degrees) {
                KeyHook.note(app, "Lên xe, chào" + (degrees == null ? "" : ", ngoài trời " + degrees + " độ"), null);
                try {
                    Voice.greet(app, degrees);
                } catch (ReflectiveOperationException e) {
                    Log.w(TAG, "không chào được", e);
                }
            }
        });
    }
}
