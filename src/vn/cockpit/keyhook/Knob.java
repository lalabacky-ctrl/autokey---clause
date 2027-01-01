package vn.cockpit.keyhook;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

/** Nút gạt bật tắt. Nút gạt có sẵn của Android tính cỡ theo mật độ màn hình, lên màn xe thì bé tí. Chạm thì dòng chứa nó lo. */
final class Knob extends View {
    private static final int OFF_COLOR = 0xFF4A5468;
    private static final int SLIDE_MS = 180;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int width, height, color;
    private boolean on;
    /** Cục tròn đang ở đâu: 0 là tắt, 1 là bật. */
    private float at;
    private ValueAnimator slide;

    Knob(Context c, int width, int height, int color) {
        super(c);
        this.width = width;
        this.height = height;
        this.color = color;
        setContentDescription("Đang tắt");
    }

    boolean on() { return on; }

    void set(boolean now) {
        if (on == now) return;
        on = now;
        setContentDescription(on ? "Đang bật" : "Đang tắt");
        if (slide != null) slide.cancel();
        if (!isLaidOut()) { // trang vừa dựng: đứng sẵn đúng chỗ, khỏi trượt
            at = on ? 1 : 0;
            invalidate();
            return;
        }
        slide = ValueAnimator.ofFloat(at, on ? 1 : 0).setDuration(SLIDE_MS);
        slide.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                at = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        slide.start();
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(width, height);
    }

    @Override protected void onDraw(Canvas canvas) {
        float round = height / 2f, edge = height * 0.12f;
        paint.setColor(Color.rgb(mix(Color.red(OFF_COLOR), Color.red(color)), mix(Color.green(OFF_COLOR), Color.green(color)), mix(Color.blue(OFF_COLOR), Color.blue(color))));
        canvas.drawRoundRect(0, 0, width, height, round, round, paint);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(round + (width - height) * at, round, round - edge, paint);
    }

    private int mix(int from, int to) {
        return Math.round(from + (to - from) * at);
    }
}
