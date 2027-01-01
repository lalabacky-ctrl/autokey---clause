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
import android.text.SpannableString;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.CharacterStyle;
import android.text.style.UpdateAppearance;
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
    private static final float WIDTH = 760, HEIGHT = 192, EDGE = 16, PILL = 88, ORB = 54, PAD = 17, TEXT_MAX = 440, TALK_MAX = 570, RIGHT = 32;
    /** Lúc hỏi lại: máy đang đọc câu hỏi; đang nghe trả lời; không nghe được, chỉ còn bấm nút. */
    static final int ALOUD = 0, HEARS = 1, PRESS = 2;
    /** Vạch cạn dần ở mép dưới lúc hỏi lại. */
    private static final float REST = 3, REST_LIFT = 9, REST_SIDE = 34;

    /** Dải sóng âm: mỗi vạch là một nhịp 50 ms của micro. Có chữ rồi thì dải ngắn lại, nhường chỗ. */
    private static final int BARS = 30, FEW_BARS = 16;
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
    private String titleText = "";
    /** Chữ trên thẻ vẫn là câu cũ thì đứng yên, khỏi hiện lại từ đầu. Và chữ đó có phải lời đang nghe dở không. */
    private boolean steady, live;
    private float width, height, waves, fromWidth, fromHeight, fromWaves;
    private int color, fromColor;
    private long born, changedAt, leftAt;
    private int asking;
    private long restAt, restFor;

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

    void show(int state, String titleText, String moreText) {
        long now = SystemClock.uptimeMillis();
        boolean first = this.state < 0 || leftAt != 0;
        if (first) born = now;
        leftAt = 0;
        settle(now);
        if ((state == LISTEN || state == TALK) && this.state != state) {
            java.util.Arrays.fill(levels, 0);
            loud = 0;
            levelAt = now;
        }
        steady = !first && titleText.equals(this.titleText) && (state == TALK) == (this.state == TALK);
        live = false;
        this.state = state;
        this.titleText = titleText;
        color = COLORS[state];
        title = lay(titleText, state == TALK ? small : big, state == TALK ? TALK_MAX : TEXT_MAX);
        int line = state == ASK ? moreText.indexOf('\n') : -1;
        CharSequence below = moreText;
        if (line > 0) { // dòng đầu là việc cần làm, cho nổi lên
            SpannableString lit = new SpannableString(moreText);
            lit.setSpan(new Ink(alpha(color, 0), color, now + CHANGE_MS / 2, CHANGE_MS / 2), 0, line, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            below = lit;
        }
        more = moreText.isEmpty() ? null : lay(below, small, state == TALK ? TALK_MAX : TEXT_MAX);
        asking = ALOUD;
        restFor = 0;
        resize(now, state == LISTEN ? FEW_BARS : 0);
        if (first) { // mới hiện ra: đứng đúng cỡ luôn, khỏi co giãn từ thẻ cũ
            fromWidth = width;
            fromHeight = height;
            fromWaves = waves;
            fromColor = color;
        }
        setContentDescription((moreText.isEmpty() ? titleText : titleText + ". " + moreText).replace('\n', ' '));
        invalidate();
    }

    /** Nghe tới đâu hiện tới đó: chữ cũ đứng yên, chữ mới hiện dần. Dài quá hai dòng thì bỏ bớt khúc đầu. */
    void words(String text) {
        if (state != LISTEN || leftAt != 0) return;
        long now = SystemClock.uptimeMillis();
        String old = live ? titleText : "";
        settle(now);
        steady = live = true;
        titleText = text;
        int same = 0;
        while (same < old.length() && same < text.length() && old.charAt(same) == text.charAt(same)) same++;
        same = same == text.length() ? same : text.lastIndexOf(' ', same) + 1; // đổi nửa chữ thì coi như cả chữ mới
        for (int from = 0; ; from = text.indexOf(' ', from) + 1) {
            SpannableString shown = new SpannableString(from == 0 ? text : "… " + text.substring(from));
            int fresh = Math.max(0, same - from + (from == 0 ? 0 : 2));
            if (fresh < shown.length()) shown.setSpan(new Ink(alpha(color, 0), color, now, CHANGE_MS), fresh, shown.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            title = lay(shown, big, TEXT_MAX);
            if (title.getEllipsisCount(title.getLineCount() - 1) == 0 || text.indexOf(' ', from) < 0) break;
        }
        more = null;
        resize(now, FEW_BARS);
        setContentDescription(text);
        invalidate();
    }

    /** Đang hỏi lại mà sang bước khác. @param lasts còn chờ chừng này nữa là thôi */
    void ask(int asking, long lasts) {
        if (state != ASK) return;
        this.asking = asking;
        restAt = SystemClock.uptimeMillis();
        restFor = lasts;
        invalidate();
    }

    /** Thẻ đang co giãn dở mà đổi tiếp thì đi từ chỗ đang đứng. */
    private void settle(long now) {
        float at = progress(now, changedAt, CHANGE_MS);
        fromWidth = mix(fromWidth, width, at);
        fromHeight = mix(fromHeight, height, at);
        fromWaves = mix(fromWaves, waves, at);
        fromColor = blend(fromColor, color, at);
    }

    private void resize(long now, int bars) {
        waves = bars * (BAR + GAP) * unit;
        // Đang nghe, đang hiểu thì thẻ rộng một cỡ: mỗi chữ thêm vào mà thẻ lại co giãn thì nhìn giật.
        boolean still = state == LISTEN || state == BUSY;
        float words = still ? TEXT_MAX * unit : Math.max(wide(title), more == null ? 0 : wide(more));
        width = (PAD + ORB + PAD + RIGHT) * unit + words + (still ? (WAVE_GAP + FEW_BARS * (BAR + GAP)) * unit : 0);
        height = Math.min((HEIGHT - 2 * EDGE) * unit, Math.max(PILL * unit, tall() + (state == ASK ? 38 : 30) * unit));
        changedAt = now;
    }

    private float tall() {
        return title.getHeight() + (more == null ? 0 : more.getHeight() + 3 * unit);
    }

    /** Chữ đổi màu theo lúc vẽ, để hiện dần được mà khỏi xếp lại chữ. */
    private static final class Ink extends CharacterStyle implements UpdateAppearance {
        private final int from, to;
        private final long at, lasts;

        Ink(int from, int to, long at, long lasts) {
            this.from = from;
            this.to = to;
            this.at = at;
            this.lasts = lasts;
        }

        @Override public void updateDrawState(TextPaint paint) {
            paint.setColor(blend(from, to, progress(SystemClock.uptimeMillis(), at, lasts)));
        }
    }

    int state() {
        return state;
    }

    /** Chỗ này có nằm trên thẻ không: cửa sổ rộng hơn thẻ. */
    boolean covers(float x, float y) {
        return box.contains(x, y);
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

    private StaticLayout lay(CharSequence words, TextPaint paint, float max) {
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
        if (state == ASK) rest(canvas, tint, now);
        canvas.translate(left + (PAD + ORB + PAD) * unit, orbY - tall() / 2 - (state == ASK ? 4 * unit : 0));
        (state == TALK ? small : big).setColor(alpha(TEXT, steady ? 1 : words));
        title.draw(canvas);
        if (more != null) {
            canvas.translate(0, title.getHeight() + 3 * unit);
            small.setColor(alpha(MUTED, words));
            more.draw(canvas);
        }
        canvas.restoreToCount(clip);
        if (state == LISTEN) wave(canvas, box.right - RIGHT * unit, orbY, now, mix(fromWaves, waves, change), steady ? 1 : words);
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
        if (state == LISTEN || state == TALK || state == ASK) { // quầng sáng thở theo giọng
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
            case ASK:
                if (asking == ALOUD) speaker(canvas, x, y);
                else if (asking == HEARS) mic(canvas, x, y);
                else finger(canvas, x, y, now);
                break;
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

    /** Cái loa, vành sóng xòe theo tiếng đọc. */
    private void speaker(Canvas canvas, float x, float y) {
        path.rewind();
        path.moveTo(x - 13 * unit, y - 4.5f * unit);
        path.lineTo(x - 7.5f * unit, y - 4.5f * unit);
        path.lineTo(x - 0.5f * unit, y - 10.5f * unit);
        path.lineTo(x - 0.5f * unit, y + 10.5f * unit);
        path.lineTo(x - 7.5f * unit, y + 4.5f * unit);
        path.lineTo(x - 13 * unit, y + 4.5f * unit);
        path.close();
        canvas.drawPath(path, fill);
        stroke.setStrokeWidth(2.4f * unit);
        int color = stroke.getColor();
        for (int i = 0; i < 2; i++) {
            float ring = (6.5f + 6 * i) * unit;
            stroke.setColor(alpha(color, i == 0 ? 1 : 0.35f + 0.65f * Math.min(1, loud * 2)));
            canvas.drawArc(x - ring, y - ring, x + ring, y + ring, -45, 90, false, stroke);
        }
        stroke.setColor(color);
    }

    /** Chấm tròn bị nhấn: chỉ còn cách bấm nút. */
    private void finger(Canvas canvas, float x, float y, long now) {
        float beat = 0.5f + 0.5f * (float) Math.sin(now / 260.0);
        canvas.drawCircle(x, y, (6 + 1.5f * beat) * unit, fill);
        stroke.setStrokeWidth(2.4f * unit);
        canvas.drawCircle(x, y, (13 + 1.5f * beat) * unit, stroke);
    }

    /** Còn chờ bao lâu nữa: vạch mảnh cạn dần, khỏi đếm số kẻo tưởng phải chờ hết giờ. */
    private void rest(Canvas canvas, int tint, long now) {
        float left = box.left + REST_SIDE * unit, right = box.right - REST_SIDE * unit, y = box.bottom - REST_LIFT * unit;
        float rest = restFor == 0 ? 1 : Math.max(0, Math.min(1, 1 - (now - restAt) / (float) restFor));
        stroke.setStrokeWidth(REST * unit);
        stroke.setColor(alpha(tint, 0.2f));
        canvas.drawLine(left, y, right, y, stroke);
        stroke.setColor(tint);
        if (rest > 0) canvas.drawLine(left, y, left + (right - left) * rest, y, stroke);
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

    /** Vạch mới vào từ bên phải, trôi dần sang trái rồi mờ đi. @param wide dải rộng chừng này */
    private void wave(Canvas canvas, float right, float y, long now, float wide, float shown) {
        if (shown <= 0) return;
        float slide = Math.min(1, (now - levelAt) / STEP_MS), step = (BAR + GAP) * unit, bar = BAR * unit, most = WAVE * unit;
        int saved = canvas.save();
        canvas.translate(right - most, 0);
        for (int i = 0; i <= BARS; i++) {
            float at = (i - slide) * step, in = at - (most - wide);
            if (in < 0 || at > most - bar) continue;
            float edge = Math.min(1, Math.min(in, most - bar - at) / (Math.min(34 * unit, wide / 4)));
            float idle = 0.05f + 0.035f * (float) Math.sin(now / 260.0 + i * 0.55); // chưa ai nói thì gợn nhẹ, biết là máy còn sống
            float half = Math.max(bar / 2, Math.min(1, Math.max(idle, levels[i])) * WAVE_TALL / 2 * unit);
            wave.setAlpha(Math.round(255 * shown * (0.15f + 0.85f * edge)));
            canvas.drawRoundRect(at, y - half, at + bar, y + half, bar / 2, bar / 2, wave);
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
