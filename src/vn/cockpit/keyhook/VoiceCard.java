package vn.cockpit.keyhook;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

/**
 * Thẻ của phần ra lệnh giọng nói, nằm giữa mép trên. Cửa sổ luôn một cỡ, chỉ hình vẽ bên trong co giãn:
 * đổi cỡ cửa sổ giữa chừng thì hình bị giật.
 */
final class VoiceCard extends View {
    /** Đang nghe; đang hiểu hoặc chờ xe làm; hỏi lại; xe làm rồi; không được; thôi rồi; đang đọc câu trả lời; còn đang tải đồ về. */
    static final int LISTEN = 0, BUSY = 1, ASK = 2, DONE = 3, FAIL = 4, INFO = 5, TALK = 6, LOADING = 7;
    /** Biến đi mất chừng này. */
    static final long LEAVE_MS = 200;

    private static final int[] COLORS = {0xFFB58CFF, 0xFFB58CFF, 0xFFFFB454, 0xFF4CD08A, 0xFFFF7A6B, 0xFF8C96AB, 0xFF3CCFC0, 0xFF5B8CFF};
    private static final int BLUE = 0xFF5B8CFF, TEAL = 0xFF3CCFC0;
    private static final int TEXT = 0xFFF2F4F8, MUTED = 0xFFA3ACBE, TOP = 0xF71E2536, BOTTOM = 0xF7121724;
    private static final long ENTER_MS = 260, CHANGE_MS = 280, MARK_MS = 320;

    /** Cỡ của cửa sổ và của thẻ, tính theo màn hình cao 720. */
    private static final float WIDTH = 760, HEIGHT = 170, EDGE = 16, PILL = 88, ORB = 54, PAD = 17, TEXT_MAX = 440, TALK_MAX = 570, RIGHT = 32;
    /** Dải sóng âm: mỗi vạch là một nhịp 50 ms của micro. */
    private static final int BARS = 30;
    private static final float BAR = 3.2f, GAP = 3f, WAVE = BARS * (BAR + GAP), WAVE_GAP = 26, WAVE_TALL = 44;
    private static final float STEP_MS = 50;

    private final float unit;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wave = new Paint(Paint.ANTI_ALIAS_FLAG), body = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint big = new TextPaint(Paint.ANTI_ALIAS_FLAG), small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path path = new Path();

    private final float[] levels = new float[BARS + 1];
    private long levelAt;
    private float loud;

    private int state = -1;
    private StaticLayout title, more;
    private float width, height, fromWidth, fromHeight;
    private int color, fromColor;
    private long born, changedAt, leftAt, askUntil, askFor;

    VoiceCard(Context c) {
        super(c);
        unit = c.getResources().getDisplayMetrics().heightPixels / 720f;
        Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        big.setTypeface(medium);
        big.setTextSize(27 * unit);
        small.setTextSize(18 * unit);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        body.setShader(new LinearGradient(0, EDGE * unit, 0, (EDGE + PILL) * unit, TOP, BOTTOM, Shader.TileMode.CLAMP));
        wave.setShader(new LinearGradient(0, 0, WAVE * unit, 0, new int[]{BLUE, COLORS[LISTEN], TEAL}, null, Shader.TileMode.CLAMP));
    }

    int windowWidth() {
        return Math.round(WIDTH * unit);
    }

    int windowHeight() {
        return Math.round(HEIGHT * unit);
    }

    /** @param lasts chỉ dùng cho ASK: còn chừng này nữa là thôi */
    void show(int state, String titleText, String moreText, long lasts) {
        long now = SystemClock.uptimeMillis();
        boolean first = this.state < 0 || leftAt != 0;
        if (first) born = now;
        leftAt = 0;
        float at = progress(now, changedAt, CHANGE_MS);
        fromWidth = mix(fromWidth, width, at);
        fromHeight = mix(fromHeight, height, at);
        fromColor = blend(fromColor, color, at);
        if ((state == LISTEN || state == TALK) && this.state != state) {
            java.util.Arrays.fill(levels, 0);
            loud = 0;
            levelAt = now;
        }
        this.state = state;
        askFor = lasts;
        askUntil = now + lasts;
        color = COLORS[state];
        title = lay(titleText, state == TALK ? small : big, state == TALK ? TALK_MAX : TEXT_MAX);
        more = moreText.isEmpty() ? null : lay(moreText, small, state == TALK ? TALK_MAX : TEXT_MAX);
        float words = Math.max(wide(title), more == null ? 0 : wide(more));
        float tall = title.getHeight() + (more == null ? 0 : more.getHeight() + 3 * unit);
        width = (PAD + ORB + PAD + RIGHT) * unit + words + (state == LISTEN ? (WAVE_GAP + WAVE) * unit : 0);
        height = Math.min((HEIGHT - 2 * EDGE) * unit, Math.max(PILL * unit, tall + 30 * unit));
        changedAt = now;
        if (first) { // mới hiện ra: đứng đúng cỡ luôn, khỏi co giãn từ thẻ cũ
            fromWidth = width;
            fromHeight = height;
            fromColor = color;
        }
        setContentDescription(moreText.isEmpty() ? titleText : titleText + ". " + moreText);
        invalidate();
    }

    int state() {
        return state;
    }

    void leave() {
        if (leftAt == 0) leftAt = SystemClock.uptimeMillis();
        invalidate();
    }

    /** Micro vừa đo xong một nhịp. @param level từ 0 tới 1 */
    void level(float level) {
        System.arraycopy(levels, 1, levels, 0, BARS);
        // Nói nhỏ cũng phải thấy vạch nhảy. Trộn với nhịp trước cho sóng tròn, khỏi lởm chởm.
        float now = (float) Math.pow(level, 0.8);
        levels[BARS] = now * 0.75f + levels[BARS - 1] * 0.25f;
        levelAt = SystemClock.uptimeMillis();
    }

    private StaticLayout lay(String words, TextPaint paint, float max) {
        return StaticLayout.Builder.obtain(words, 0, words.length(), paint, Math.round(max * unit))
                .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false)
                .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED).build();
    }

    private static float wide(StaticLayout l) {
        float w = 0;
        for (int i = 0; i < l.getLineCount(); i++) w = Math.max(w, l.getLineWidth(i));
        return w;
    }

    // ---------------- vẽ ----------------

    @Override protected void onDraw(Canvas canvas) {
        if (state < 0) return;
        long now = SystemClock.uptimeMillis();
        float in = progress(now, born, ENTER_MS), out = leftAt == 0 ? 0 : progress(now, leftAt, LEAVE_MS);
        float change = progress(now, changedAt, CHANGE_MS), shown = in * (1 - out);
        if (shown <= 0.004f && out > 0) return;
        float w = mix(fromWidth, width, change), h = mix(fromHeight, height, change);
        int tint = blend(fromColor, color, change);

        int layer = shown < 1 ? canvas.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(255 * shown)) : canvas.save();
        canvas.translate(0, -14 * unit * (1 - shown));
        float left = (getWidth() - w) / 2, top = EDGE * unit;
        box.set(left, top, left + w, top + h);
        back(canvas, tint);

        float orbX = left + (PAD + ORB / 2) * unit, orbY = top + h / 2;
        orb(canvas, orbX, orbY, tint, now);

        // Chữ mới hiện dần sau khi thẻ đã giãn được nửa đường, kẻo tràn ra mép.
        float words = Math.max(0, Math.min(1, change * 2 - 1));
        if (now - born < ENTER_MS && changedAt == born) words = 1;
        int clip = canvas.save();
        canvas.clipRect(box);
        float x = left + (PAD + ORB + PAD) * unit, tall = title.getHeight() + (more == null ? 0 : more.getHeight() + 3 * unit);
        canvas.translate(x, orbY - tall / 2);
        big.setColor(alpha(TEXT, words));
        if (state == TALK) small.setColor(alpha(TEXT, words));
        title.draw(canvas);
        if (more != null) {
            canvas.translate(0, title.getHeight() + 3 * unit);
            small.setColor(alpha(MUTED, words));
            more.draw(canvas);
        }
        canvas.restoreToCount(clip);
        if (state == LISTEN) wave(canvas, box.right - (RIGHT + WAVE) * unit, orbY, now, words);
        canvas.restoreToCount(layer);

        if (state == BUSY && in == 1 && change == 1 && out == 0) postInvalidateDelayed(33); // chip đang bận hiểu câu nói, vẽ thưa thôi
        else if (in < 1 || change < 1 || out > 0 || state == LISTEN || state == ASK || state == TALK || now - changedAt < CHANGE_MS + MARK_MS) postInvalidateOnAnimation();
    }

    /** Nền tối, viền mảnh, ánh màu nhẹ tỏa ra từ bên trái. Bóng là mấy viền mờ chồng nhau: rẻ hơn làm nhòe thật. */
    private void back(Canvas canvas, int tint) {
        float r = Math.min(box.height() / 2, PILL / 2 * unit);
        stroke.setShader(null);
        stroke.setStrokeWidth(3 * unit);
        for (int i = 4; i >= 1; i--) {
            float grow = i * 2.6f * unit;
            stroke.setColor((22 - i * 4) << 24);
            canvas.drawRoundRect(box.left - grow, box.top - grow + 2 * unit, box.right + grow, box.bottom + grow + 2 * unit, r + grow, r + grow, stroke);
        }
        canvas.drawRoundRect(box, r, r, body);
        fill.setShader(new LinearGradient(box.left, 0, box.left + Math.min(box.width(), 300 * unit), 0, alpha(tint, 0.17f), alpha(tint, 0), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(box, r, r, fill);
        fill.setShader(null);
        stroke.setStrokeWidth(Math.max(1, 1.2f * unit));
        stroke.setShader(new LinearGradient(box.left, 0, box.right, 0, alpha(tint, 0.55f), 0x24FFFFFF, Shader.TileMode.CLAMP));
        stroke.setColor(0xFFFFFFFF);
        canvas.drawRoundRect(box, r, r, stroke);
        stroke.setShader(null);
    }

    private void orb(Canvas canvas, float x, float y, int tint, long now) {
        float r = ORB / 2 * unit;
        if (state == LISTEN || state == TALK) { // quầng sáng thở theo giọng
            loud += (levels[BARS] - loud) * 0.18f;
            fill.setColor(alpha(tint, 0.14f));
            canvas.drawCircle(x, y, r + (1 + 9 * loud) * unit, fill);
        }
        fill.setColor(alpha(tint, 0.20f));
        canvas.drawCircle(x, y, r, fill);
        float mark = progress(now, changedAt + 90, MARK_MS);
        stroke.setColor(tint);
        stroke.setStrokeWidth(3 * unit);
        fill.setColor(tint);
        switch (state) {
            case LISTEN: mic(canvas, x, y); break;
            case BUSY:
                for (int i = 0; i < 3; i++) {
                    float beat = (float) Math.sin((now % 1050) / 1050f * 2 * Math.PI - i * 0.9);
                    fill.setColor(alpha(tint, 0.65f + 0.35f * beat));
                    canvas.drawCircle(x + (i - 1) * 11 * unit, y - 3 * unit * Math.max(0, beat), 3.4f * unit, fill);
                }
                break;
            case ASK: {
                float rest = Math.max(0, Math.min(1, (askUntil - now) / (float) askFor)), ring = r - 1.5f * unit;
                stroke.setColor(alpha(tint, 0.22f));
                canvas.drawCircle(x, y, ring, stroke);
                stroke.setColor(tint);
                canvas.drawArc(x - ring, y - ring, x + ring, y + ring, -90, -360 * rest, false, stroke);
                big.setColor(tint);
                big.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(String.valueOf((int) Math.ceil(rest * askFor / 1000)), x, y - (big.ascent() + big.descent()) / 2, big);
                big.setTextAlign(Paint.Align.LEFT);
                break;
            }
            case TALK:
                for (int i = 0; i < 4; i++) {
                    float beat = 0.5f + 0.5f * (float) Math.sin(now / 95.0 + i * 1.7), half = (3 + 11 * loud * beat) * unit, at = x + (i - 1.5f) * 8 * unit;
                    canvas.drawRoundRect(at - 2 * unit, y - half, at + 2 * unit, y + half, 2 * unit, 2 * unit, fill);
                }
                break;
            case DONE: tick(canvas, x, y, mark); break;
            case FAIL:
                canvas.drawLine(x, y - 11 * unit, x, y - 11 * unit + 13 * unit * mark, stroke);
                if (mark > 0.7f) canvas.drawCircle(x, y + 10 * unit, 2.2f * unit, fill);
                break;
            case LOADING: { // mũi tên rơi xuống khay
                float tip = y - 11 * unit + 15 * unit * mark, wing = 6.5f * unit * mark;
                canvas.drawLine(x, y - 11 * unit, x, tip, stroke);
                canvas.drawLine(x - wing, tip - wing, x, tip, stroke);
                canvas.drawLine(x + wing, tip - wing, x, tip, stroke);
                canvas.drawLine(x - 10 * unit, y + 11 * unit, x + 10 * unit, y + 11 * unit, stroke);
                break;
            }
            default: {
                float s = 7.5f * unit * mark;
                canvas.drawLine(x - s, y - s, x + s, y + s, stroke);
                canvas.drawLine(x + s, y - s, x - s, y + s, stroke);
            }
        }
    }

    private void mic(Canvas canvas, float x, float y) {
        canvas.drawRoundRect(x - 5 * unit, y - 14 * unit, x + 5 * unit, y + 4 * unit, 5 * unit, 5 * unit, fill);
        stroke.setStrokeWidth(2.4f * unit);
        canvas.drawArc(x - 9.5f * unit, y - 10.5f * unit, x + 9.5f * unit, y + 8.5f * unit, 10, 160, false, stroke);
        canvas.drawLine(x, y + 8.5f * unit, x, y + 13 * unit, stroke);
    }

    /** Dấu tích chạy từ đầu tới cuối nét. */
    private void tick(Canvas canvas, float x, float y, float at) {
        if (at <= 0) return;
        float ax = x - 10 * unit, ay = y + unit, bx = x - 3 * unit, by = y + 8 * unit, cx = x + 11 * unit, cy = y - 8 * unit;
        float first = Math.min(1, at / 0.35f), second = Math.max(0, (at - 0.35f) / 0.65f);
        path.rewind();
        path.moveTo(ax, ay);
        path.lineTo(mix(ax, bx, first), mix(ay, by, first));
        if (second > 0) path.lineTo(mix(bx, cx, second), mix(by, cy, second));
        stroke.setStrokeWidth(3.6f * unit);
        canvas.drawPath(path, stroke);
    }

    /** Vạch mới vào từ bên phải, trôi dần sang trái rồi mờ đi. */
    private void wave(Canvas canvas, float x, float y, long now, float shown) {
        if (shown <= 0) return;
        float slide = Math.min(1, (now - levelAt) / STEP_MS), step = (BAR + GAP) * unit, wide = BAR * unit;
        int saved = canvas.save();
        canvas.translate(x, 0);
        for (int i = 0; i <= BARS; i++) {
            float at = (i - slide) * step;
            if (at < 0 || at > (WAVE - BAR) * unit) continue;
            float edge = Math.min(1, Math.min(at, (WAVE - BAR) * unit - at) / (34 * unit));
            float idle = 0.05f + 0.035f * (float) Math.sin(now / 260.0 + i * 0.55); // chưa ai nói thì gợn nhẹ, biết là máy còn sống
            float half = Math.max(wide / 2, Math.min(1, Math.max(idle, levels[i])) * WAVE_TALL / 2 * unit);
            wave.setAlpha(Math.round(255 * shown * (0.15f + 0.85f * edge)));
            canvas.drawRoundRect(at, y - half, at + wide, y + half, wide / 2, wide / 2, wave);
        }
        canvas.restoreToCount(saved);
    }

    // ---------------- tính ----------------

    /** Nhanh lúc đầu, êm lúc dừng. */
    private static float progress(long now, long from, long lasts) {
        float t = Math.max(0, Math.min(1, (now - from) / (float) lasts)), back = 1 - t;
        return 1 - back * back * back;
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static int alpha(int color, float a) {
        return Math.round((color >>> 24) * a) << 24 | color & 0xFFFFFF;
    }

    private static int blend(int a, int b, float t) {
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) out |= Math.round(mix(a >>> shift & 0xFF, b >>> shift & 0xFF, t)) << shift;
        return out;
    }
}
