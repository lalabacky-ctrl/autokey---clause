package vn.cockpit.keyhook;

import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.PathShape;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Màn hình gán nút vô lăng: bấm 1 / 2 / 3 lần hoặc giữ để mở app, camera 360. Chọn app tự mở lúc máy lên, xem bản mới. */
public class SettingsActivity extends Activity {
    private static final int BG_TOP = 0xFF0A0D13;
    private static final int BG_BOTTOM = 0xFF151C2A;
    private static final int PANEL = 0xFF171D2A;
    private static final int TEXT = 0xFFF2F4F8;
    private static final int MUTED = 0xFF8C96AB;
    private static final int FAINT = 0xFF737D93;
    private static final int GHOST = 0xFFC6CEDD;
    private static final int LINE = 0x1AFFFFFF;
    private static final int OK = 0xFF4CD08A;
    private static final int BAD = 0xFFFF7A6B;
    private static final int START_COLOR = 0xFFFFB454;
    /** Cỡ màn hình lúc thiết kế. Mọi kích thước nhân theo màn hình thật nên màn nào cũng cùng một bố cục. */
    private static final float DESIGN_WIDTH = 1280, DESIGN_HEIGHT = 680;
    /** Đã gọi phần xử lý phím dậy mà chừng này giây chưa thấy trả lời thì báo là chưa chạy. */
    private static final int START_SECONDS = 10;
    /** Hai cái của một lần chạm đúp cách nhau chưa tới chừng này. */
    private static final long DOUBLE_TAP_MS = 400;

    /** Thẻ tóm tắt cả bốn ô của một nút, chạm vào mới hiện từng ô. */
    private static final int SUMMARY = -1;

    /** Một ô để gán việc: nút nào, bấm mấy lần hay giữ. */
    private static final class Slot {
        /** null là ô "lúc máy lên", không thuộc nút nào. */
        final String key;
        /** Số lần bấm, Config.HOLD, hoặc SUMMARY. */
        final int clicks;
        TextView caption;
        TextView value;
        TextView arrow;
        ImageView icon;

        Slot(String key, int clicks) {
            this.key = key;
            this.clicks = clicks;
        }

        String name() {
            return key == null ? "Lúc máy lên" : clicks == Config.HOLD ? "Giữ nút" : "Bấm " + clicks + " lần";
        }

        /** Để trống ô này thì gọi là gì. Bấm 1 lần mà để trống là chặn luôn việc của xe. */
        String nothing(boolean choosing) {
            return key == null ? "Không mở gì" : clicks == 1 ? "Không làm gì" : choosing ? "Không gán" : "Chưa gán";
        }
    }

    /** Một app trong hộp chọn, đọc sẵn tên và icon để cuộn không khựng. */
    private static final class App {
        /** Tên màn hình + file APK: app được cập nhật thì file APK đổi, phải đọc lại. */
        String id;
        ComponentName name;
        String label;
        Drawable icon;
    }

    /** Hộp nổi trên màn hình này. */
    private final class Box extends Dialog {
        Box() {
            super(SettingsActivity.this);
        }

        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            return covered(this) || tooSoon(e) || super.dispatchTouchEvent(e);
        }

        @Override public void dismiss() {
            super.dismiss();
            logView = null;
            changedAt = SystemClock.uptimeMillis();
        }
    }

    private final Handler h = new Handler(Looper.getMainLooper());
    /** Số điểm ảnh của một đơn vị thiết kế. */
    private float unit;
    private final List<Slot> slots = new ArrayList<>();
    private List<App> apps = Collections.emptyList();
    /** App đang gán cho ô vừa chạm (null là không có), và màu của ô đó. */
    private ComponentName chosen;
    private int chosenColor;
    /** Lưới app trong hộp chọn mở gần nhất. */
    private GridView grid;
    /** Màn hình vừa mở ra, chưa đọc danh sách app. */
    private boolean fresh;
    /** Hộp mở gần nhất, và lúc vừa mở, đổi nội dung hay đóng một hộp. */
    private Dialog shown;
    private long changedAt;
    private TextView status;
    private TextView last;
    private WheelView wheel;
    private boolean connected;
    /** Số lần hỏi liên tiếp mà phần xử lý phím không trả lời. */
    private int silentPings;
    private String lastLog;
    /** Chữ trong hộp nhật ký, null khi hộp không mở. */
    private TextView logView;
    private TextView updateBtn;
    /** Hộp cập nhật: tin chính, lời giải thích, nút làm tiếp. null khi chưa mở lần nào. */
    private TextView updateHead, updateBody, updateGo;
    /** Chữ và nút trong hộp ra lệnh giọng nói, null khi chưa mở lần nào. */
    private TextView voiceHead, voiceBody, voiceGo;
    /** Dòng trạng thái và nút tắt trong hộp Gemini, null khi chưa mở lần nào. */
    private TextView geminiHead, geminiOff, talkMark, talkHint;

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            ping();
            showLastLine();
            // Chưa chạy thì hỏi liên tục để báo sớm, đang chạy thì hỏi thưa thôi.
            h.postDelayed(this, connected ? 5000 : 1000);
        }
    };

    private final Runnable updateWatch = new Runnable() {
        @Override public void run() { showUpdateState(); }
    };

    private final ContentObserver logWatch = new ContentObserver(h) {
        @Override public void onChange(boolean self) { showLastLine(); }
    };

    private final ContentObserver voiceWatch = new ContentObserver(h) {
        @Override public void onChange(boolean self) { showVoiceState(); }
    };

    private final ContentObserver geminiWatch = new ContentObserver(h) {
        @Override public void onChange(boolean self) { showGeminiState(); }
    };

    private final ContentObserver readerWatch = new ContentObserver(h) {
        @Override public void onChange(boolean self) { showTalkState(); }
    };

    private Intent command(String cmd) {
        return KeyHook.command(this, cmd);
    }

    /** Phần xử lý phím của AutoKeyServer có đang chạy không. */
    private void ping() {
        sendOrderedBroadcast(command("ping"), null, new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                setConnected(getResultCode() == 1, getResultData());
            }
        }, null, Activity.RESULT_CANCELED, null, null);
    }

    @Override
    protected void onCreate(Bundle b) {
        setTheme(android.R.style.Theme_Material_NoActionBar);
        super.onCreate(b);
        Configuration screen = getResources().getConfiguration();
        float density = getResources().getDisplayMetrics().density;
        unit = density * Math.min(screen.screenWidthDp / DESIGN_WIDTH, screen.screenHeightDp / DESIGN_HEIGHT);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().setBackgroundDrawable(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{BG_TOP, BG_BOTTOM}));

        LinearLayout root = column();
        root.setPadding(px(32), px(16), px(32), px(14));
        root.setClipChildren(false); // quầng sáng sau vô lăng tỏa ra ngoài khung của nó
        root.setClipToPadding(false);

        buildTopBar(root);

        // Hai nút ở hai bên, vô lăng ở giữa.
        LinearLayout row = new LinearLayout(this);
        row.setClipChildren(false);
        root.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        buildKey(row, Config.HOME, WheelView.GELLY_COLOR);
        buildMiddle(row);
        buildKey(row, Config.MODE, WheelView.MODE_COLOR);

        TextView help = text(root, 16, MUTED);
        help.setGravity(Gravity.CENTER_HORIZONTAL);
        help.setText("Chạm một ô để chọn việc   ·   App đang hiện mà bấm lại nút đó thì về app trước   ·   "
                + "Nút  <  >  và con lăn điều khiển app nhạc đang phát");

        setContentView(root);
    }

    private void buildTopBar(LinearLayout root) {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(bar);

        TextView title = text(bar, 28, TEXT);
        title.setText("AutoKey");
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        title.setPadding(0, 0, px(20), 0);

        status = text(bar, 14, MUTED);
        status.setTypeface(medium());
        status.setPadding(px(14), px(6), px(14), px(6));
        showStatus("Đang kiểm tra…", MUTED);

        last = text(bar, 14, MUTED);
        last.setSingleLine();
        last.setEllipsize(TextUtils.TruncateAt.END);
        last.setPadding(px(16), 0, px(16), 0);
        last.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        updateBtn = ghost(bar, "Có bản mới", new View.OnClickListener() {
            @Override public void onClick(View v) { openUpdate(new Box()); }
        });
        updateBtn.setTextColor(OK);
        ghost(bar, "Cài đặt", new View.OnClickListener() {
            @Override public void onClick(View v) { showSettings(new Box()); }
        });
    }

    /** Cột giữa: vô lăng, dưới là ô của nút trò chuyện và ô chọn app tự mở lúc máy lên. */
    private void buildMiddle(LinearLayout row) {
        LinearLayout box = column();
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setClipChildren(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.5f);
        lp.leftMargin = lp.rightMargin = px(16);
        row.addView(box, lp);
        wheel = new WheelView(this);
        box.addView(wheel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        final Slot voice = new Slot(Config.VOICE, SUMMARY);
        middleCard(box, voice, WheelView.VOICE_COLOR, bubble(WheelView.VOICE_COLOR)).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showVoice(); }
        });
        middleCard(box, new Slot(null, 0), START_COLOR, powerSign(START_COLOR));
    }

    private View middleCard(LinearLayout box, Slot slot, int color, Drawable sign) {
        View card = card(slot, "", color);
        ((LinearLayout) card).getChildAt(0).setForeground(sign);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(360), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px(10);
        box.addView(card, lp);
        return card;
    }

    /** Hộp bốn ô của nút trò chuyện. Hai bên màn hình đã hết chỗ cho cột thứ ba. */
    private void showVoice() {
        Dialog dialog = new Box();
        LinearLayout list = column();
        final List<Slot> mine = addCards(list, Config.VOICE, WheelView.VOICE_COLOR);
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface d) { slots.removeAll(mine); }
        });
        updateSlots();
        show(dialog, Config.keyName(Config.VOICE), scrolling(list), 560, null);
    }

    /** Một cột: tên nút, ba thẻ bấm 1 / 2 / 3 lần và thẻ giữ nút. */
    private void buildKey(LinearLayout row, String key, int color) {
        LinearLayout box = column();
        box.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(box, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(px(6), 0, 0, px(4));
        box.addView(head);
        View dot = new View(this);
        dot.setBackground(oval(color));
        head.addView(dot, new LinearLayout.LayoutParams(px(9), px(9)));
        TextView title = text(head, 20, TEXT);
        title.setText(Config.keyName(key));
        title.setTypeface(medium());
        title.setPadding(px(12), 0, 0, 0);
        addCards(box, key, color);
    }

    /** Ba thẻ bấm 1 / 2 / 3 lần và thẻ giữ nút. */
    private List<Slot> addCards(LinearLayout box, String key, int color) {
        List<Slot> added = new ArrayList<>();
        for (int n : Config.SLOTS) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = px(10);
            Slot slot = new Slot(key, n);
            box.addView(card(slot, n == Config.HOLD ? "Giữ" : n + "×", color), lp);
            added.add(slot);
        }
        return added;
    }

    /** Thẻ của một ô: huy hiệu tròn, tên ô, việc đang gán. Chạm vào để chọn việc khác. */
    private View card(final Slot slot, String badge, int color) {
        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(ripple(rounded(0x0DFFFFFF, 18, LINE), 18));
        card.setPadding(px(16), px(12), px(20), px(12));
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseAction(slot); }
        });

        TextView mark = new TextView(this);
        mark.setText(badge);
        mark.setTextColor(color);
        mark.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * unit);
        mark.setTypeface(medium());
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(oval(color & 0x00FFFFFF | 0x1F000000));
        card.addView(mark, new LinearLayout.LayoutParams(px(46), px(46)));

        LinearLayout words = column();
        words.setPadding(px(16), 0, px(12), 0);
        card.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        slot.caption = text(words, 14, MUTED);
        slot.caption.setText(slot.name());
        slot.value = text(words, 21, TEXT);
        slot.value.setTypeface(medium());
        slot.value.setSingleLine();
        slot.value.setEllipsize(TextUtils.TruncateAt.END);

        slot.icon = new ImageView(this);
        card.addView(slot.icon, new LinearLayout.LayoutParams(px(40), px(40)));
        slot.arrow = text(card, 26, FAINT);
        slot.arrow.setText("›");
        slots.add(slot);
        return card;
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateSlots();
        lastLog = null; // lần đọc đầu tiên là chuyện cũ, không nháy nút
        silentPings = 0;
        fresh = true;
        getContentResolver().registerContentObserver(Config.logUri(), false, logWatch);
        getContentResolver().registerContentObserver(Config.voiceUri(), false, voiceWatch);
        getContentResolver().registerContentObserver(Config.geminiUri(), false, geminiWatch);
        getContentResolver().registerContentObserver(Config.readerUri(), false, readerWatch);
        h.post(refresh);
        Update.watcher = updateWatch;
        Update.look(getApplicationContext());
        showUpdateState();
    }

    @Override
    public void onWindowFocusChanged(boolean focused) { // màn hình đã hiện ra xong
        super.onWindowFocusChanged(focused);
        if (!focused) return;
        Update.sayUpdated(getApplicationContext());
        if (fresh) loadApps(); // đọc trước, chạm ô nào là có sẵn để chọn
        fresh = false;
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(refresh);
        getContentResolver().unregisterContentObserver(logWatch);
        getContentResolver().unregisterContentObserver(voiceWatch);
        getContentResolver().unregisterContentObserver(geminiWatch);
        getContentResolver().unregisterContentObserver(readerWatch);
        Update.watcher = null;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        return covered(null) || tooSoon(e) || super.dispatchTouchEvent(e);
    }

    /** Có hộp khác vừa mở đè lên mà máy chậm chưa vẽ kịp. */
    private boolean covered(Dialog by) {
        return shown != null && shown != by && shown.isShowing();
    }

    /** Cái thứ hai của chạm đúp: cái đầu đã mở, đổi hay đóng một hộp, nên nó rơi trúng thứ khác. Phải bỏ qua. */
    private boolean tooSoon(MotionEvent e) {
        return e.getDownTime() - changedAt < DOUBLE_TAP_MS;
    }

    /** @param startedAt phần xử lý phím bắt đầu chạy khi máy đã mở được bao lâu (ms) */
    private void setConnected(boolean now, String startedAt) {
        connected = now;
        if (now) {
            silentPings = 0;
            showStatus("Đang chạy từ " + clock(Long.parseLong(startedAt)), OK);
            return;
        }
        if (!KeyHook.onCar()) {
            showStatus("Máy này không phải xe, nút không chạy", BAD);
            return;
        }
        if (silentPings == 0) KeyHook.wake(this);
        boolean starting = silentPings++ < START_SECONDS;
        showStatus(starting ? "Đang khởi động…" : "Chưa chạy — khởi động lại đầu máy", starting ? MUTED : BAD);
    }

    /** Đổi mốc "máy đã mở được bao lâu" sang giờ trên đồng hồ. Quá một ngày thì ghi ngày. */
    private static String clock(long uptime) {
        long ago = SystemClock.elapsedRealtime() - uptime;
        return new SimpleDateFormat(ago < 24 * 3600_000L ? "HH:mm" : "dd/MM", Locale.ROOT)
                .format(new Date(System.currentTimeMillis() - ago));
    }

    private void showStatus(String s, int color) {
        String text = "●  " + s;
        if (text.contentEquals(status.getText())) return; // không đổi thì khỏi vẽ lại
        status.setText(text);
        status.setTextColor(color);
        status.setBackground(rounded(color & 0x00FFFFFF | 0x1A000000, 20, 0));
    }

    /** Hiện lần bấm gần nhất. Có dòng mới thì nháy đúng nút đó trên hình vô lăng. */
    private void showLastLine() {
        String log = Config.readLog(this);
        if (log.equals(lastLog)) return;
        if (lastLog != null) {
            String line = Config.lastLine(log);
            for (String key : Config.KEYS) if (line.contains(Config.keyName(key))) wheel.flash(key);
        }
        lastLog = log;
        String result = Config.lastResult(log);
        last.setText(result.isEmpty() ? "Bấm thử nút trên vô lăng để kiểm tra" : "Gần nhất  " + result);
        if (logView != null) logView.setText(colored(log));
    }

    /** Hiện việc đã gán. Tên và icon phải mở file của app khác nên đọc ở luồng phụ. */
    private void updateSlots() {
        final List<Slot> now = new ArrayList<>(slots); // hộp nút trò chuyện thêm bớt ô giữa chừng
        AsyncTask.SERIAL_EXECUTOR.execute(new Runnable() {
            @Override public void run() {
                for (final Slot slot : now) {
                    if (slot.clicks == SUMMARY) {
                        readSummary(slot);
                        continue;
                    }
                    final String action = action(slot);
                    final String label = Config.label(SettingsActivity.this, action);
                    final Drawable icon = appIcon(action);
                    h.post(new Runnable() {
                        @Override public void run() { showSlot(slot, action, label, icon); }
                    });
                }
            }
        });
    }

    /** Thẻ tóm tắt hiện ô đầu tiên có gán việc, và còn mấy ô nữa. */
    private void readSummary(final Slot card) {
        Slot first = null;
        int more = 0;
        for (int n : Config.SLOTS) {
            Slot slot = new Slot(card.key, n);
            if (action(slot).equals(n == 1 ? Config.DEFAULT : Config.NONE)) continue;
            if (first == null) first = slot;
            else more++;
        }
        final Slot slot = first != null ? first : new Slot(card.key, 1);
        final String caption = Config.keyName(card.key) + "  ·  "
                + (first == null ? "như xe" : slot.name().toLowerCase(Locale.ROOT) + (more == 0 ? "" : ", và " + more + " ô nữa"));
        final String action = action(slot);
        final String label = Config.label(this, action);
        final Drawable icon = appIcon(action);
        h.post(new Runnable() {
            @Override public void run() {
                showSlot(card, action, label, icon);
                card.caption.setText(caption);
                if (Config.NONE.equals(action)) card.value.setText(slot.nothing(false));
            }
        });
    }

    private String action(Slot slot) {
        return slot.key == null ? Config.startApp(this) : Config.get(this, slot.key, slot.clicks);
    }

    private void showSlot(Slot slot, String action, String label, Drawable icon) {
        boolean factory = Config.DEFAULT.equals(action);
        boolean none = Config.NONE.equals(action);
        slot.caption.setText(slot.name() + (factory && slot.clicks == 1 ? "  ·  như xe" : ""));
        slot.value.setText(factory ? Config.factoryJob(slot.key) : none ? slot.nothing(false) : label);
        boolean gone = icon == null && action.startsWith(Config.APP_PREFIX);
        slot.value.setTextColor(none ? FAINT : gone ? BAD : TEXT);
        slot.icon.setImageDrawable(icon);
        slot.icon.setVisibility(icon == null ? View.GONE : View.VISIBLE);
        slot.arrow.setVisibility(icon == null ? View.VISIBLE : View.GONE);
    }

    /** Icon của app được gán, hoặc null. */
    private Drawable appIcon(String action) {
        if (!action.startsWith(Config.APP_PREFIX)) return null;
        PackageManager pm = getPackageManager();
        ActivityInfo entry = Config.entry(pm, action);
        return entry == null ? null : entry.loadIcon(pm);
    }

    // ---------------- hộp chọn ----------------

    /** Bên trái là các việc, bên phải là các app: chạm một cái là xong. */
    private void chooseAction(final Slot slot) {
        final Dialog dialog = new Box();
        String current = action(slot);
        boolean gelly = Config.HOME.equals(slot.key);
        chosenColor = slot.key == null ? START_COLOR : gelly ? WheelView.GELLY_COLOR
                : Config.VOICE.equals(slot.key) ? WheelView.VOICE_COLOR : WheelView.MODE_COLOR;
        // Nút GELLY theo xe đã là về màn hình chính, không hiện hai dòng giống nhau.
        if (gelly && Config.GO_HOME.equals(current)) current = Config.DEFAULT;
        String[] actions = slot.key == null ? new String[]{Config.NONE}
                : gelly ? new String[]{Config.LAST_APP, Config.CAMERA_360, Config.LISTEN, Config.DEFAULT, Config.NONE}
                : new String[]{Config.LAST_APP, Config.CAMERA_360, Config.LISTEN, Config.GO_HOME, Config.DEFAULT, Config.NONE};
        LinearLayout list = column();
        for (final String action : actions) {
            boolean selected = action.equals(current);
            String name = Config.DEFAULT.equals(action)
                            ? Config.factoryJob(slot.key) + (slot.clicks == 1 ? " (như xe)" : "")
                    : Config.NONE.equals(action) ? slot.nothing(true)
                    : Config.label(this, action);
            choice(list, name, selected ? "✓" : "", selected, chosenColor, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    assign(slot, action);
                    // Chưa tải giọng nói thì bấm nút chưa có gì chạy: đưa tới chỗ tải luôn.
                    if (Config.LISTEN.equals(action) && !Config.VOICE_READY.equals(Config.voiceState(SettingsActivity.this))) {
                        showVoice(dialog);
                    } else dialog.dismiss();
                }
            });
        }

        String hint = slot.key == null ? "Màn hình chính hiện vài giây là mở. Đang lùi thì lùi xong mới mở."
                : slot.clicks == Config.HOLD ? "Giữ 0,7 giây. Gán ô này thì bấm 1 lần phải nhả tay ra mới làm."
                : slot.clicks > 1 ? "Gán ô này thì bấm 1 lần sẽ chậm hơn một nhịp." : "";
        TextView note = text(list, 15, MUTED);
        note.setText(hint);
        note.setPadding(px(18), px(12), px(18), 0);

        LinearLayout panes = new LinearLayout(this);
        panes.addView(scrolling(list), new LinearLayout.LayoutParams(px(330), ViewGroup.LayoutParams.WRAP_CONTENT));
        View line = new View(this);
        line.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.max(1, px(1)), ViewGroup.LayoutParams.MATCH_PARENT);
        lp.leftMargin = lp.rightMargin = px(12);
        panes.addView(line, lp);
        panes.addView(appGrid(dialog, slot, current),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        show(dialog, slot.key == null ? slot.name() : Config.keyName(slot.key) + "  ·  "
                + slot.name().toLowerCase(Locale.ROOT), panes, 1080, null);
    }

    /** Hộp các mục ít khi đụng tới, để thanh trên chỉ còn một nút. */
    private void showSettings(final Dialog dialog) {
        LinearLayout list = column();
        choice(list, "Nhịp bấm", Config.windowName(Config.window(this)) + "  ›", false, GHOST, new View.OnClickListener() {
            @Override public void onClick(View v) { chooseWindow(dialog); }
        });
        choice(list, "Cập nhật", (Update.release == null ? "Bản " + Config.version(this) : "Có bản mới") + "  ›", false,
                Update.release == null ? GHOST : OK, new View.OnClickListener() {
            @Override public void onClick(View v) { openUpdate(dialog); }
        });
        choice(list, "Ra lệnh giọng nói", (Config.VOICE_READY.equals(Config.voiceState(this)) ? "Đã có" : "Chưa tải") + "  ›",
                false, GHOST, new View.OnClickListener() {
            @Override public void onClick(View v) { showVoice(dialog); }
        });
        choice(list, "Nhật ký", "›", false, GHOST, new View.OnClickListener() {
            @Override public void onClick(View v) { showLog(dialog); }
        });
        choice(list, "Thử mở / tắt camera 360", "", false, GHOST, new View.OnClickListener() {
            @Override public void onClick(View v) {
                sendBroadcast(command("avm"));
                if (!connected) KeyHook.say(getApplicationContext(), "Phần xử lý phím chưa chạy");
            }
        });
        choice(list, "Thông tin", "›", false, GHOST, new View.OnClickListener() {
            @Override public void onClick(View v) { showAbout(dialog); }
        });
        show(dialog, "Cài đặt", scrolling(list), 560, null);
    }

    /** Hộp ra lệnh giọng nói: tải về, nghe thử, và nói được những gì. */
    private void showVoice(final Dialog dialog) {
        LinearLayout box = column();
        voiceHead = text(box, 22, TEXT);
        voiceHead.setPadding(px(18), px(4), px(18), px(8));
        voiceBody = text(box, 17, MUTED);
        voiceBody.setPadding(px(18), 0, px(18), px(8));
        voiceBody.setLineSpacing(px(3), 1);
        String gemini = Config.geminiState(this);
        choice(box, "Gemini: hiểu câu lạ, trò chuyện", (gemini.isEmpty() ? "Không" : Config.geminiOn(this) ? "Có" : gemini.equals(Config.GEMINI_TRYING) ? "Đang thử" : "Bị lỗi") + "  ›",
                false, Config.geminiOn(this) ? OK : gemini.startsWith(Config.GEMINI_FAILED) ? BAD : GHOST, new View.OnClickListener() {
            @Override public void onClick(View v) { showGemini(dialog); }
        });
        LinearLayout left = column(), right = (LinearLayout) halves(box, left).getChildAt(1);
        sayings(left, "Điều hòa, ghế, rèm", WheelView.MODE_COLOR, "bật điều hòa", "hai mươi bốn độ", "nóng quá", "tăng gió", "lấy gió trong", "bật ghế mát", "mở rèm");
        sayings(left, "Nhạc", START_COLOR, "bài kế", "bài trước", "dừng nhạc", "phát nhạc", "tăng âm lượng");
        sayings(right, "Kính, cửa sổ trời  ·  hỏi lại rồi mới làm", BAD, "mở cửa sổ trời", "hạ kính một nửa", "đóng hết kính rồi bật điều hòa");
        sayings(right, "App và màn hình", WheelView.GELLY_COLOR, "mở YouTube", "mở bản đồ", "mở camera", "về app trước", "về màn hình chính");
        if (Config.geminiOn(this)) sayings(right, "Nói tự nhiên với Gemini  ·  cần mạng", WheelView.VOICE_COLOR, "ngộp thở quá", "kể chuyện vui đi");
        choice(box, "Dò chức năng xe", "›", false, GHOST, new View.OnClickListener() {
            @Override public void onClick(View v) { showProbe(dialog); }
        });
        choice(box, "Ghi lại lúc mở kính, điều hòa bằng tay", "›", false, GHOST, new View.OnClickListener() {
            @Override public void onClick(View v) { showWatch(dialog); }
        });
        LinearLayout actions = hint("Nghe ngay trên máy, không gửi tiếng nói đi đâu.");
        voiceGo = ghost(actions, "", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    if (Config.VOICE_READY.equals(Config.voiceState(SettingsActivity.this))) {
                        sendBroadcast(command(Voice.LISTEN));
                        if (!connected) KeyHook.say(getApplicationContext(), "Phần xử lý phím chưa chạy");
                    } else Voice.ask(SettingsActivity.this, Voice.LOAD);
                } catch (ReflectiveOperationException e) {
                    KeyHook.say(getApplicationContext(), "Không gọi được phần giọng nói");
                }
            }
        });
        showVoiceState();
        show(dialog, "Ra lệnh giọng nói", scrolling(box), 1040, actions);
    }

    /** Hộp Gemini: nói rõ gửi gì đi đâu, rồi mới tới chỗ dán mã khóa. */
    private void showGemini(final Dialog dialog) {
        LinearLayout box = column();
        geminiHead = text(box, 22, TEXT);
        geminiHead.setPadding(px(18), px(4), px(18), px(10));
        TextView about = text(box, 17, MUTED);
        about.setLineSpacing(px(4), 1);
        about.setPadding(px(18), 0, px(18), px(16));
        about.setText("Câu quen vẫn làm ngay trên máy. Câu nào máy không hiểu mới hỏi Gemini, cần có mạng. Kính và cửa sổ trời vẫn phải bấm nút đồng ý.\n"
                + "Chỉ gửi cho Google chữ của câu đó, mấy câu ngay trước, giờ hiện tại, tên, vai, văn phong bạn đặt. Không gửi tiếng nói. Dùng gói miễn phí thì người của Google có thể đọc, đừng nói chuyện riêng tư.\n"
                + "Lấy mã khóa của riêng bạn ở aistudio.google.com/apikey. Google yêu cầu từ 18 tuổi, và ghi API này cho người làm phần mềm, không phải cho người tiêu dùng.");
        final EditText typed = field(box, Config.geminiState(this).isEmpty() ? "Dán hoặc gõ mã khóa vào đây" : "Dán mã khóa khác nếu muốn đổi",
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        talkMark = choice(box, "Trò chuyện, trả lời thành tiếng", "", false, OK, new View.OnClickListener() {
            @Override public void onClick(View v) { talkTapped(); }
        });
        talkHint = text(box, 15, MUTED);
        talkHint.setPadding(px(18), 0, px(18), px(10));
        talkHint.setLineSpacing(px(3), 1);
        showTalkState();
        String name = Config.geminiName(this);
        choice(box, "Tên, vai, văn phong", (!name.isEmpty() ? name : (Config.geminiRole(this) + Config.geminiStyle(this)).isEmpty() ? "Chưa đặt" : "Đã đặt") + "  ›", false, GHOST, new View.OnClickListener() {
            @Override public void onClick(View v) { showRole(dialog); }
        });
        LinearLayout actions = hint("Tắt là xóa luôn mã khóa khỏi máy.");
        geminiOff = ghost(actions, "Tắt", new View.OnClickListener() {
            @Override public void onClick(View v) { gemini(null); }
        });
        ghost(actions, "Lưu và thử", new View.OnClickListener() {
            @Override public void onClick(View v) {
                String key = Gemini.clean(typed.getText().toString());
                if (typed.length() == 0 && !Config.geminiState(SettingsActivity.this).isEmpty()) key = ""; // thử lại mã khóa đã lưu
                if (key == null) {
                    KeyHook.say(getApplicationContext(), typed.length() == 0 ? "Dán mã khóa vào ô rồi bấm lại" : "Mã khóa này chưa đúng, xem lại có thiếu chữ nào không");
                    return;
                }
                gemini(key);
                typed.setText("");
            }
        }).setTextColor(OK);
        showGeminiState();
        show(dialog, "Gemini", scrolling(box), 760, actions);
    }

    /** Vai có sẵn: tên hiện trên viên, và lời dặn. Chạm là điền vào ô, muốn sửa thì sửa. */
    private static final String[][] ROLES = {
            {"Bạn thân", "Bạn thân lâu năm, xưng tao gọi mày, nói thẳng, hay chọc ghẹo."},
            {"Trợ lý riêng", "Trợ lý riêng, xưng em gọi anh chị, lễ phép, nói gọn."},
            {"Bạn đường", "Bạn đường vui tính, rành món ngon và chuyện xưa các vùng miền, hay đố vui cho tỉnh ngủ."},
            {"Kể chuyện cho bé", "Người kể chuyện cho trẻ nhỏ, xưng cô gọi con, dịu dàng, lời dễ hiểu, hay đố vui."}};

    /** Đặt tên, giao vai, chọn văn phong cho Gemini. */
    private void showRole(final Dialog dialog) {
        LinearLayout box = column();
        final EditText name = field(box, "Tên, ví dụ: Bống", InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(Config.MOST_NAME)});
        name.setText(Config.geminiName(this));
        final EditText role = field(box, "Vai, ví dụ: em gái miền Tây, xưng em gọi anh Hai, hay chọc cười", InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        role.setSingleLine(false);
        role.setMinLines(3);
        role.setGravity(Gravity.TOP);
        role.setFilters(new InputFilter[]{new InputFilter.LengthFilter(Config.MOST_ROLE)});
        role.setText(Config.geminiRole(this));
        LinearLayout left = column(), halves = halves(box, left);
        Wrap roles = chips(left, "Vai có sẵn, chạm để dùng", WheelView.VOICE_COLOR);
        for (final String[] one : ROLES) {
            TextView chip = chip(roles, one[0], WheelView.VOICE_COLOR);
            chip.setBackground(ripple(chip.getBackground(), 19));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { role.setText(one[1]); }
            });
        }
        final String[] style = {Config.geminiStyle(this)};
        final Wrap styles = chips((LinearLayout) halves.getChildAt(1), "Văn phong", WheelView.MODE_COLOR);
        for (final String[] one : Gemini.STYLES) {
            chip(styles, one[0], WheelView.MODE_COLOR).setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    style[0] = one[0].equals(style[0]) ? "" : one[0]; // chạm lần nữa là bỏ chọn
                    showStyle(styles, style[0]);
                }
            });
        }
        showStyle(styles, style[0]);
        LinearLayout actions = hint("Nói miệng cũng được: “từ giờ em tên là Bống”, “từ giờ nói xéo xắt nha”. Đừng ghi chuyện riêng tư.");
        ghost(actions, "Lưu", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Config.setGeminiRole(SettingsActivity.this, name.getText().toString(), role.getText().toString(), style[0]);
                showGemini(dialog);
            }
        }).setTextColor(OK);
        show(dialog, "Tên, vai, văn phong", scrolling(box), 760, actions);
    }

    /** Viên đang chọn thì sáng lên. */
    private void showStyle(Wrap styles, String chosen) {
        for (int i = 0; i < styles.getChildCount(); i++) {
            TextView chip = (TextView) styles.getChildAt(i);
            boolean on = chosen.contentEquals(chip.getText());
            chip.setSelected(on);
            chip.setBackground(ripple(on ? rounded(WheelView.MODE_COLOR & 0x00FFFFFF | 0x5C000000, 19, WheelView.MODE_COLOR) : chipShape(WheelView.MODE_COLOR), 19));
        }
    }

    /** Hai cột cạnh nhau, cột phải là con thứ hai. */
    private LinearLayout halves(LinearLayout box, LinearLayout left) {
        LinearLayout halves = new LinearLayout(this);
        halves.setPadding(px(18), px(10), px(18), px(6));
        halves.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout.LayoutParams beside = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        beside.leftMargin = px(28);
        halves.addView(column(), beside);
        box.addView(halves);
        return halves;
    }

    /** Ô để gõ chữ. */
    private EditText field(LinearLayout box, String hint, int kind) {
        EditText typed = new EditText(this);
        typed.setTextSize(TypedValue.COMPLEX_UNIT_PX, 19 * unit);
        typed.setTextColor(TEXT);
        typed.setHintTextColor(FAINT);
        typed.setHint(hint);
        typed.setSingleLine(true);
        typed.setInputType(InputType.TYPE_CLASS_TEXT | kind);
        typed.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        typed.setPadding(px(18), px(13), px(18), px(13));
        typed.setBackground(rounded(0x14FFFFFF, 14, 0x2EFFFFFF));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = lp.rightMargin = px(18);
        lp.bottomMargin = px(8);
        box.addView(typed, lp);
        return typed;
    }

    private void gemini(String key) {
        try {
            Voice.gemini(this, key);
        } catch (ReflectiveOperationException e) {
            KeyHook.say(getApplicationContext(), "Không gọi được phần giọng nói");
        }
    }

    private void talkTapped() {
        String state = Config.readerState(this);
        if (Config.VOICE_READY.equals(state)) {
            Config.setTalks(this, !Config.talks(this));
            showTalkState();
            return;
        }
        try {
            Voice.ask(this, Voice.LOAD_READER);
        } catch (ReflectiveOperationException e) {
            KeyHook.say(getApplicationContext(), "Không gọi được phần giọng nói");
        }
    }

    private void showTalkState() {
        if (talkMark == null) return;
        String state = Config.readerState(this), mark, hint;
        boolean ready = Config.VOICE_READY.equals(state), failed = state.startsWith(Config.VOICE_FAILED);
        if (ready) {
            mark = Config.talks(this) ? "Có" : "Không";
            hint = "Nói câu không phải là lệnh thì Gemini trả lời, rồi nghe tiếp. Im vài giây hoặc bấm nút là thôi.";
        } else if (state.startsWith(Config.VOICE_LOADING)) {
            mark = "Đang tải " + state.substring(Config.VOICE_LOADING.length()) + "%";
            hint = "Cứ để đó. Đứng im lâu quá thì chạm vào đây để tải lại.";
        } else {
            mark = failed ? "Tải lại" : "Tải về";
            hint = failed ? "Chưa tải được: " + state.substring(Config.VOICE_FAILED.length()) : "Cần tải thêm giọng đọc tiếng Việt, 64 MB, một lần.";
        }
        talkMark.setText(mark);
        talkMark.setTextColor(ready && !Config.talks(this) ? GHOST : failed ? BAD : OK);
        talkHint.setText(hint);
    }

    private void showGeminiState() {
        if (geminiHead == null) return;
        String state = Config.geminiState(this);
        boolean on = Config.geminiOn(this), failed = state.startsWith(Config.GEMINI_FAILED);
        geminiHead.setText(on ? "●  Đang bật" : failed ? state.substring(Config.GEMINI_FAILED.length()) : state.isEmpty() ? "Đang tắt" : "Đang thử mã khóa…");
        geminiHead.setTextColor(on ? OK : failed ? BAD : TEXT);
        geminiOff.setVisibility(state.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** Một nhóm câu mẫu, mỗi câu một viên. */
    private void sayings(LinearLayout box, String name, int color, String... sayings) {
        Wrap chips = chips(box, name, color);
        for (String one : sayings) chip(chips, one, color);
    }

    private Wrap chips(LinearLayout box, String name, int color) {
        TextView above = text(box, 15, color);
        above.setText(name);
        above.setTypeface(medium());
        above.setPadding(0, px(4), 0, px(9));
        Wrap chips = new Wrap(this, px(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px(18);
        box.addView(chips, lp);
        return chips;
    }

    private TextView chip(Wrap chips, String s, int color) {
        TextView chip = new TextView(this);
        chip.setText(s);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * unit);
        chip.setTextColor(TEXT);
        chip.setPadding(px(14), px(7), px(14), px(8));
        chip.setBackground(chipShape(color));
        chips.addView(chip);
        return chip;
    }

    private GradientDrawable chipShape(int color) {
        return rounded(color & 0x00FFFFFF | 0x1C000000, 19, color & 0x00FFFFFF | 0x38000000);
    }

    private void showVoiceState() {
        if (voiceHead == null) return;
        String state = Config.voiceState(this), head, body, go;
        if (!Voice.possible(this)) {
            head = "Đầu máy này không chạy được";
            body = "Phần nghe giọng nói cần máy đời 64 bit.";
            go = null;
        } else if (Config.VOICE_READY.equals(state)) {
            head = "Đã sẵn sàng";
            body = "Gán “Ra lệnh giọng nói” cho một nút, bấm nút đó, chờ tiếng bíp rồi nói.";
            go = "Nghe thử";
        } else if (state.startsWith(Config.VOICE_LOADING)) {
            head = "Đang tải  ·  " + state.substring(Config.VOICE_LOADING.length()) + "%";
            body = "Cứ để đó, tải xong là dùng được. Đứng im lâu quá thì bấm Tải lại.";
            go = "Tải lại";
        } else {
            boolean failed = state.startsWith(Config.VOICE_FAILED);
            head = failed ? "Chưa tải được" : "Chưa tải giọng nói";
            body = failed ? "Xem lại mạng và chỗ trống trên máy.\n" + state.substring(Config.VOICE_FAILED.length())
                    : "Cần tải bộ nghe tiếng Việt, 30 MB, một lần. Sau đó không cần mạng.";
            go = failed ? "Tải lại" : "Tải về";
        }
        voiceHead.setText(Config.VOICE_READY.equals(state) ? "●  " + head : head);
        voiceHead.setTextColor(Config.VOICE_READY.equals(state) ? OK : TEXT);
        voiceBody.setText(body);
        voiceGo.setText(go);
        voiceGo.setTextColor(OK);
        voiceGo.setVisibility(go == null ? View.GONE : View.VISIBLE);
    }

    /** Hỏi xe có những chức năng gì, để biết sau này ra lệnh được cho cái nào. Chỉ đọc. */
    private void showProbe(final Dialog dialog) {
        LinearLayout box = column();
        final TextView words = text(box, 17, TEXT);
        words.setPadding(px(18), px(4), px(18), px(18));
        words.setLineSpacing(px(4), 1);
        words.setMinHeight(px(300));
        words.setText("Đang hỏi xe, chờ chút…");
        show(dialog, "Dò chức năng xe", scrolling(box), 820, hint("Chỉ hỏi và đọc, không điều khiển gì. Chụp màn hình này gửi người làm app."));
        final Context app = getApplicationContext();
        AsyncTask.THREAD_POOL_EXECUTOR.execute(new Runnable() {
            @Override public void run() {
                final Probe.Report r = Probe.run(app);
                h.post(new Runnable() {
                    @Override public void run() {
                        words.setText(r.summary + (r.file == null ? "" : "\n\nBản đầy đủ: " + r.file) + "\n\n" + r.full);
                    }
                });
            }
        });
    }

    /** Người lái tự bấm từng thứ, app ghi xe báo mã nào. Rời màn hình này vẫn ghi, quay lại bấm Dừng. */
    private void showWatch(final Dialog dialog) {
        LinearLayout box = column();
        final TextView how = text(box, 17, TEXT);
        how.setPadding(px(18), px(4), px(18), px(14));
        how.setLineSpacing(px(4), 1);
        how.setText("Đậu xe, nổ máy, rồi bấm Bắt đầu. Làm lần lượt, mỗi việc cách nhau chừng 5 giây:\n"
                + "1. Hạ kính bên lái một chút, rồi kéo lên\n2. Hạ kính bên phụ một chút, rồi kéo lên\n"
                + "3. Mở cửa sổ trời một chút, rồi đóng\n4. Tắt điều hòa, rồi bật lại\n5. Tăng 1 độ, rồi giảm 1 độ\n"
                + "6. Tăng 1 mức gió, rồi giảm 1 mức\nXong thì quay lại đây bấm Dừng.");
        final TextView words = text(box, 16, MUTED);
        words.setPadding(px(18), 0, px(18), px(18));
        words.setLineSpacing(px(3), 1);
        LinearLayout actions = hint("Chỉ nghe, không điều khiển gì. Tự dừng sau 5 phút.");
        final TextView[] go = new TextView[1];
        final Runnable refresh = new Runnable() {
            @Override public void run() {
                h.removeCallbacks(this);
                if (!dialog.isShowing() || go[0] == null) return;
                boolean on = Watch.on();
                go[0].setText(on ? "Dừng" : "Bắt đầu");
                String seen = Watch.text();
                how.setVisibility(on || seen.isEmpty() ? View.VISIBLE : View.GONE); // chừa chỗ để chụp màn hình được hết
                words.setText(seen.isEmpty() ? on ? "Đang ghi, chưa thấy gì đổi…" : "" : seen);
                if (on) h.postDelayed(this, 1_000);
            }
        };
        go[0] = ghost(actions, "", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Watch.on()) {
                    String file = Watch.stop();
                    refresh.run();
                    KeyHook.say(getApplicationContext(), file == null ? "Không lưu được file, chụp màn hình này" : "Đã lưu " + file);
                    return;
                }
                final Context app = getApplicationContext();
                go[0].setText("Chờ chút…");
                AsyncTask.THREAD_POOL_EXECUTOR.execute(new Runnable() {
                    @Override public void run() {
                        final String problem = Watch.start(app);
                        h.post(new Runnable() {
                            @Override public void run() {
                                refresh.run();
                                if (problem != null) words.setText("Không ghi được: " + problem);
                            }
                        });
                    }
                });
            }
        });
        go[0].setTextColor(OK);
        show(dialog, "Ghi lại lúc bấm tay", scrolling(box), 820, actions);
        refresh.run();
    }

    /** App của ai, hỏi han ở đâu. */
    private void showAbout(Dialog dialog) {
        LinearLayout box = column();
        fact(box, "Chủ sở hữu và phát triển", "Tống Thanh Tâm + Lê Trung Lực");
        fact(box, "Nhóm Zalo", "Hội chủ xe Coolray Geely Culy hội");
        fact(box, "Phiên bản", String.valueOf(Config.version(this)));
        fact(box, "Phần nghe giọng nói", "sherpa-onnx (Apache 2.0)  ·  mô hình Zipformer-30M-RNNT-6000h của hynt (CC BY-NC-ND 4.0)");
        fact(box, "Giọng đọc", "Piper vais1000 (CC BY 4.0)  ·  espeak-ng (GPL 3.0)");
        show(dialog, "Thông tin", scrolling(box), 560, null);
    }

    private void fact(LinearLayout box, String name, String value) {
        TextView above = text(box, 15, MUTED), below = text(box, 22, TEXT);
        above.setText(name);
        above.setPadding(px(18), px(4), px(18), px(3));
        below.setText(value);
        below.setPadding(px(18), 0, px(18), px(16));
    }

    private void chooseWindow(final Dialog dialog) {
        LinearLayout list = column();
        int current = Config.window(this);
        for (final int ms : Config.WINDOWS) {
            boolean selected = ms == current;
            choice(list, Config.windowName(ms) + "  ·  chờ 0," + ms / 100 + " giây", selected ? "✓" : "", selected,
                    WheelView.MODE_COLOR, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Config.setWindow(SettingsActivity.this, ms);
                    showSettings(dialog);
                }
            });
        }
        show(dialog, "Nhịp bấm 2–3 lần", scrolling(list), 560,
                hint("Bấm 2–3 lần mà hay bị tính thành 1 lần thì chọn chậm hơn."));
    }

    /** Một dòng để chọn. Dòng đang dùng có nền màu. */
    private TextView choice(LinearLayout list, String name, String mark, boolean selected, int accent, View.OnClickListener l) {
        LinearLayout item = new LinearLayout(this);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(px(18), px(14), px(18), px(14));
        item.setBackground(ripple(rounded(selected ? accent & 0x00FFFFFF | 0x1F000000 : 0, 14, 0), 14));
        item.setOnClickListener(l);
        list.addView(item);
        TextView label = text(item, 20, TEXT);
        label.setText(name);
        label.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView end = text(item, 20, accent);
        end.setText(mark);
        return end;
    }

    private ScrollView scrolling(View content) {
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        return scroll;
    }

    /** Hàng dưới cùng của hộp: lời giải thích nằm bên trái nút Đóng. */
    private LinearLayout hint(String s) {
        LinearLayout row = new LinearLayout(this);
        TextView t = text(row, 15, MUTED);
        t.setText(s);
        t.setPadding(px(18), 0, px(12), 0);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return row;
    }

    private void assign(Slot slot, String action) {
        if (slot.key == null) Config.setStartApp(this, action);
        else Config.set(this, slot.key, slot.clicks, action);
        updateSlots();
        if (slot.key != null && action.startsWith(Config.APP_PREFIX)) {
            Preloader.start(getApplicationContext(), Collections.singleton(action));
        }
    }

    /** Lưới app trong hộp chọn. App đang gán thì có nền màu, nằm khuất thì cuộn tới. */
    private View appGrid(final Dialog dialog, final Slot slot, String current) {
        ActivityInfo entry = current.startsWith(Config.APP_PREFIX) ? Config.entry(getPackageManager(), current) : null;
        chosen = entry == null ? null : new ComponentName(entry.packageName, entry.name);
        grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(px(130));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setSelector(rounded(0x22FFFFFF, 16, 0));
        grid.setAdapter(appCells);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                assign(slot, Config.APP_PREFIX + apps.get(position).name.flattenToString());
                dialog.dismiss();
            }
        });
        showChosen();
        if (!apps.isEmpty()) return grid;

        TextView loading = new TextView(this);
        loading.setText("Đang đọc danh sách ứng dụng…");
        loading.setTextColor(MUTED);
        loading.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * unit);
        loading.setGravity(Gravity.CENTER);
        grid.setEmptyView(loading);
        FrameLayout box = new FrameLayout(this);
        box.addView(grid);
        box.addView(loading);
        box.setMinimumHeight(getResources().getDisplayMetrics().heightPixels); // để sẵn chỗ, khỏi nhảy cỡ
        return box;
    }

    private void showChosen() {
        for (int i = 0; i < apps.size(); i++) if (apps.get(i).name.equals(chosen)) grid.setSelection(i);
    }

    private final BaseAdapter appCells = new BaseAdapter() {
        @Override public int getCount() { return apps.size(); }
        @Override public Object getItem(int position) { return apps.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View reuse, ViewGroup parent) {
            TextView cell = (TextView) reuse;
            if (cell == null) {
                cell = new TextView(SettingsActivity.this);
                cell.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15 * unit);
                cell.setTextColor(TEXT);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setLines(2);
                cell.setEllipsize(TextUtils.TruncateAt.END);
                cell.setCompoundDrawablePadding(px(8));
                cell.setPadding(px(6), px(12), px(6), px(8));
            }
            App app = apps.get(position);
            cell.setText(app.label);
            cell.setCompoundDrawablesWithIntrinsicBounds(null, app.icon, null, null);
            cell.setBackground(app.name.equals(chosen) ? rounded(chosenColor & 0x00FFFFFF | 0x33000000, 16, 0) : null);
            return cell;
        }
    };

    private void loadApps() {
        final List<App> known = apps;
        AsyncTask.THREAD_POOL_EXECUTOR.execute(new Runnable() {
            @Override public void run() {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                final List<App> found = readApps(known);
                h.post(new Runnable() {
                    @Override public void run() {
                        apps = found;
                        appCells.notifyDataSetChanged();
                        if (known.isEmpty() && grid != null) showChosen(); // mở hộp chọn trước khi đọc xong
                    }
                });
            }
        });
    }

    /** Các app có icon ngoài màn hình chính, xếp theo tên. App đã đọc rồi (known) thì dùng lại. */
    private List<App> readApps(List<App> known) {
        Map<String, App> old = new HashMap<>();
        for (App app : known) old.put(app.id, app);
        PackageManager pm = getPackageManager();
        List<App> found = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(Config.launcher(), Config.ANY_APP)) {
            ComponentName name = new ComponentName(r.activityInfo.packageName, r.activityInfo.name);
            String id = name.flattenToString() + " " + r.activityInfo.applicationInfo.sourceDir;
            App app = old.get(id);
            if (app == null) {
                app = new App();
                app.id = id;
                app.name = name;
                app.label = r.loadLabel(pm).toString();
                app.icon = flatten(r.loadIcon(pm), px(56));
            }
            found.add(app);
        }
        final Collator abc = Collator.getInstance(new Locale("vi"));
        Collections.sort(found, new Comparator<App>() {
            @Override public int compare(App a, App b) { return abc.compare(a.label, b.label); }
        });
        return found;
    }

    /** Vẽ sẵn icon thành ảnh vuông đúng cỡ hiển thị, giữ nguyên tỉ lệ. */
    private Drawable flatten(Drawable icon, int size) {
        Bitmap bitmap = Bitmap.createBitmap(getResources().getDisplayMetrics(), size, size, Bitmap.Config.ARGB_8888);
        int width = Math.max(1, icon.getIntrinsicWidth());
        int height = Math.max(1, icon.getIntrinsicHeight());
        float scale = (float) size / Math.max(width, height);
        int dx = Math.round((size - width * scale) / 2);
        int dy = Math.round((size - height * scale) / 2);
        icon.setBounds(dx, dy, size - dx, size - dy);
        icon.draw(new Canvas(bitmap));
        return new BitmapDrawable(getResources(), bitmap);
    }

    private void showLog(Dialog dialog) {
        logView = new TextView(this);
        logView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 16 * unit);
        logView.setLineSpacing(px(4), 1);
        logView.setPadding(px(18), 0, px(18), 0);
        logView.setMinHeight(px(300)); // đang mở mà bấm nút thì có thêm dòng, để sẵn chỗ
        logView.setText(colored(Config.readLog(this)));
        show(dialog, "Nhật ký", scrolling(logView), 820, hint("Bấm nút trên vô lăng là hiện thêm ngay ở đây."));
    }

    /** Dòng mới nhất nằm trên cùng. Dòng có kết quả thì sáng, dòng nhấn / nhả thì mờ. */
    private static CharSequence colored(String log) {
        if (log.isEmpty()) return "Chưa có gì.";
        SpannableStringBuilder all = new SpannableStringBuilder();
        String[] lines = log.split("\n");
        for (int i = lines.length - 1; i >= 0; i--) {
            int start = all.length();
            all.append(lines[i]).append('\n');
            all.setSpan(new ForegroundColorSpan(Config.isRaw(lines[i]) ? FAINT : TEXT), start, all.length(), 0);
        }
        return all;
    }

    private void openUpdate(Dialog dialog) {
        showUpdate(dialog);
        Update.check(getApplicationContext(), null);
    }

    private void showUpdate(final Dialog dialog) {
        LinearLayout box = column();
        updateHead = text(box, 22, TEXT);
        updateHead.setPadding(px(18), px(4), px(18), px(8));
        updateBody = text(box, 17, MUTED);
        updateBody.setPadding(px(18), 0, px(18), px(18));
        updateBody.setLineSpacing(px(3), 1);
        updateBody.setMinLines(4); // tải xong thì thêm chữ, để sẵn chỗ
        final boolean auto = Config.autoUpdate(this);
        if (Update.possible()) {
            choice(box, "Tự cập nhật", auto ? "✓" : "Đang tắt", auto, auto ? OK : MUTED, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Update.setAuto(getApplicationContext(), !auto);
                    showUpdate(dialog);
                }
            });
        }
        LinearLayout actions = hint(!Update.possible() ? "Bản giả lập phải cài tay. Bản trên xe thì tự cập nhật."
                : auto ? "Có mạng là tự tải về, lần máy lên sau tự cài." : "Bật lên thì có bản mới là tự tải, tự cài.");
        updateGo = ghost(actions, "", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Update.release != null && Update.possible()) Update.installNow(getApplicationContext());
                else Update.check(getApplicationContext(), null);
            }
        });
        showUpdateState();
        show(dialog, "Cập nhật", scrolling(box), 660, actions);
    }

    /** Có bản mới chưa, đang làm tới đâu: hiện lên nút ở góc và trong hộp cập nhật. */
    private void showUpdateState() {
        Update.Release found = Update.release;
        Update.Step step = Update.step;
        updateBtn.setVisibility(found == null ? View.GONE : View.VISIBLE);
        if (updateHead == null) return;

        String head, body = found == null ? running() : found.news, go = "Kiểm tra lại";
        switch (step) {
            case ASKING: head = "Đang xem có bản mới không…"; go = null; break;
            case NEWEST: head = "Đang dùng bản mới nhất"; break;
            case LOADING: head = "Đang tải bản mới  ·  " + Update.percent + "%"; go = null; break;
            case INSTALLING:
                head = "Đang cài bản mới…";
                body = "Nút vô lăng ngưng chừng 20 giây. Màn hình này tắt đi, cài xong tự mở lại, máy chậm thì chừng một phút.";
                go = null;
                break;
            case UNKNOWN: head = "Chưa biết có bản mới hay không"; break;
            default:
                head = "Có bản mới " + (found == null ? "" : found.version);
                if (!Update.possible()) break;
                go = step == Update.Step.READY ? "Cài ngay" : "Cập nhật ngay";
                body += "\n" + (step == Update.Step.READY ? "Đã tải sẵn. " : "")
                        + "Cài thì nút vô lăng ngưng chừng 20 giây, nên bấm lúc đang đỗ.";
        }
        updateHead.setText(head);
        updateBody.setText(Update.problem == null ? body : Update.problem);
        updateGo.setText(go);
        updateGo.setTextColor(found == null ? GHOST : OK);
        updateGo.setVisibility(go == null ? View.GONE : View.VISIBLE);
    }

    private String running() {
        PackageInfo me = Config.installed(this);
        return "Đang chạy bản " + me.versionCode + ", cài lúc "
                + new SimpleDateFormat("HH:mm 'ngày' dd/MM/yyyy", Locale.ROOT).format(new Date(me.lastUpdateTime)) + ".";
    }

    /** Hộp nổi bo góc: tiêu đề, nội dung, hàng nút dưới cùng. Hộp đang mở thì thay nội dung. */
    private void show(final Dialog dialog, String title, View content, int maxWidth, LinearLayout actions) {
        Window window = dialog.getWindow();
        if (!dialog.isShowing()) window.requestFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = new LinearLayout(this) {
            private final Rect free = new Rect();

            /** Bàn phím hiện lên thì Android cắt hộp ngay mép bàn phím. Co hộp vừa chỗ còn lại, kẻo nút Lưu nằm trong phần bị cắt. */
            @Override protected void onMeasure(int width, int height) {
                if (MeasureSpec.getMode(height) == MeasureSpec.EXACTLY) { // còn lúc tính cỡ thì cứ tính cho đủ, bàn phím cất là hộp nở ra
                    getWindowVisibleDisplayFrame(free);
                    if (free.height() > 0) height = MeasureSpec.makeMeasureSpec(Math.min(free.height(), MeasureSpec.getSize(height)), MeasureSpec.EXACTLY);
                }
                super.onMeasure(width, height);
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(rounded(PANEL, 24, 0x24FFFFFF));
        panel.setPadding(px(20), px(20), px(20), px(16));

        TextView head = text(panel, 22, TEXT);
        head.setText(title);
        head.setTypeface(medium());
        head.setPadding(px(6), 0, 0, px(12));
        panel.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout bottom = actions != null ? actions : new LinearLayout(this);
        bottom.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        bottom.setPadding(0, px(12), 0, 0);
        ghost(bottom, "Đóng", new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        panel.addView(bottom);
        dialog.setContentView(panel);

        // Tính cỡ trước khi hiện, chừa lề quanh hộp dù nội dung dài.
        View screen = findViewById(android.R.id.content);
        int width = Math.min(px(maxWidth), screen.getWidth() - px(48));
        panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(screen.getHeight() - px(40), View.MeasureSpec.AT_MOST));
        window.setLayout(width, panel.getMeasuredHeight());
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(0.7f);
        dialog.show();
        shown = dialog;
        changedAt = SystemClock.uptimeMillis();
    }

    // ---------------- dựng giao diện ----------------

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView text(LinearLayout root, int size, int color) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * unit);
        t.setTextColor(color);
        root.addView(t);
        return t;
    }

    /** Nút phụ: chỉ có viền mảnh. */
    private TextView ghost(LinearLayout bar, String label, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15 * unit);
        t.setTextColor(GHOST);
        t.setTypeface(medium());
        t.setPadding(px(18), px(10), px(18), px(10));
        t.setBackground(ripple(rounded(0, 22, 0x2EFFFFFF), 22));
        t.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = px(10);
        bar.addView(t, lp);
        return t;
    }

    private GradientDrawable rounded(int fill, int radius, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(px(radius));
        if (stroke != 0) d.setStroke(Math.max(1, px(1)), stroke);
        return d;
    }

    private static GradientDrawable oval(int fill) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fill);
        return d;
    }

    private RippleDrawable ripple(Drawable content, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x30FFFFFF), content, rounded(Color.WHITE, radius, 0));
    }

    /** Hình nút nguồn. Vẽ lấy vì font trên xe có thể không có ký hiệu này. */
    private Drawable powerSign(int color) {
        Path path = new Path();
        path.addArc(14.5f, 15.5f, 31.5f, 32.5f, -55, 290);
        path.moveTo(23, 12.5f);
        path.lineTo(23, 22);
        return sign(path, color);
    }

    /** Hình bóng nói. */
    private Drawable bubble(int color) {
        Path path = new Path();
        path.addRoundRect(13, 14, 33, 28.5f, 5, 5, Path.Direction.CW);
        path.moveTo(18.5f, 28.5f);
        path.lineTo(18.5f, 33);
        path.lineTo(23.5f, 28.5f);
        path.moveTo(18.5f, 21.25f);
        path.lineTo(27.5f, 21.25f);
        return sign(path, color);
    }

    private static Drawable sign(Path path, int color) {
        ShapeDrawable sign = new ShapeDrawable(new PathShape(path, 46, 46));
        Paint paint = sign.getPaint();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.4f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(color);
        return sign;
    }

    private static Typeface medium() {
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    private int px(int v) {
        return Math.round(v * unit);
    }
}
