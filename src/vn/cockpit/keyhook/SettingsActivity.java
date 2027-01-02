package vn.cockpit.keyhook;

import android.animation.ValueAnimator;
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
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Màn hình gán nút vô lăng: bấm 1 / 2 / 3 lần hoặc giữ để mở app, camera 360. Chọn app tự mở lúc máy lên, xem bản mới. */
public class SettingsActivity extends Activity {
    private static final int BG_TOP = 0xFF0A0D13;
    private static final int BG_BOTTOM = 0xFF151C2A;
    private static final int PANEL = 0xFF171D2A;
    private static final int TEXT = 0xFFF2F4F8;
    private static final int MUTED = 0xFFA3ACBE;
    private static final int FAINT = 0xFF8C96AB;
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
    /** Xóa mã khóa thì phải lấy lại từ đầu, nên bấm hai lần trong chừng này mới xóa. */
    private static final long SURE_MS = 4000;

    /** Các mục của Cài đặt, xếp như cột bên trái. */
    private static final int NOWHERE = -1, VOICE = 0, GEMINI = 1, GLASS = 2, RHYTHM = 3, UPDATE = 4, LOG = 5, ABOUT = 6;
    private static final String[] SECTIONS = {"Giọng nói", "Gemini", "Kính, lời chào", "Nhịp bấm", "Cập nhật", "Nhật ký", "Thông tin"};
    /** Dòng trong cột bên trái cao chừng này, hai dòng cách nhau chừng này. */
    private static final int ROW = 66, GAP = 4;
    /** Hàng nút dưới cùng cao chừng này, nút Đóng rộng chừng này. */
    private static final int BAR = 60, CLOSE = 104;
    /** Nút lùi to chừng này. */
    private static final int BACK = 56;
    /** Đổi mục thì trang mới trượt vào chừng này, trang cũ mờ đi nhanh gấp đôi. */
    private static final int TURN_MS = 180;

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

    /** Chạm trúng một app trong lưới. */
    interface Picked {
        void at(App app);
    }

    /** Gạt một dòng bật tắt. */
    interface Flip {
        void to(boolean on);
    }

    /** Một dòng bật tắt: tên, lời giải thích, nút gạt. Lúc chưa bật tắt được thì có chữ thay cho nút gạt. */
    private static final class Toggle {
        TextView about, word;
        Knob knob;

        void show(boolean on) {
            word.setVisibility(View.GONE);
            knob.setVisibility(View.VISIBLE);
            knob.set(on);
        }

        void instead(String what, int color) {
            word.setText(what);
            word.setTextColor(color);
            word.setVisibility(View.VISIBLE);
            knob.setVisibility(View.GONE);
        }
    }

    /** Hộp nổi trên màn hình này. */
    private final class Box extends Dialog {
        /** Về màn trước, ngay trong hộp này. null là đang ở màn đầu. */
        Runnable back;
        /** Đang ở mục nào của Cài đặt, NOWHERE là hộp này không phải Cài đặt. */
        int section = NOWHERE;
        /** Đang ở trang đặt tên, vai của Gemini, trong mục Gemini. */
        boolean role;
        /** Cất chữ đang gõ dở trước khi đóng hay đổi trang. null là trang này không có gì để cất. */
        Runnable keep;

        Box() {
            super(SettingsActivity.this);
        }

        @Override public void onBackPressed() {
            if (back == null) super.onBackPressed();
            else back.run();
        }

        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            return covered(this) || tooSoon(e) || super.dispatchTouchEvent(e);
        }

        void keep() {
            Runnable now = keep;
            keep = null;
            if (now != null) now.run();
        }

        @Override public void dismiss() {
            keep();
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
    /** Mấy app hay dùng, cũng là app trong danh sách trên. */
    private List<App> usual = Collections.emptyList();
    /** Hộp chọn việc mở gần nhất, và hàng app hay dùng trong đó. */
    private Dialog picker;
    private LinearLayout usualRow;
    private Picked usualPicked;
    /** Hộp bốn ô của nút trò chuyện. */
    private Dialog talkBox;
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
    /** Hộp Cài đặt đang mở: chỗ hiện trang của từng mục, nền sáng sau mục đang chọn, tên các mục. */
    private Box settings;
    private Runnable settingsBack;
    private FrameLayout stage;
    private View lit;
    private final TextView[] names = new TextView[SECTIONS.length];
    /** Chữ nhỏ dưới tên mục: đang tải tới đâu, bật hay tắt. null khi chưa mở Cài đặt lần nào. */
    private TextView voiceMark, geminiMark, rhythmMark, updateMark;
    /** Mục Cập nhật: tin chính, lời giải thích, nút làm tiếp. null khi chưa mở lần nào. */
    private TextView updateHead, updateBody, updateGo;
    /** Chữ và nút trong mục Giọng nói, null khi chưa mở lần nào. */
    private TextView voiceHead, voiceBody, voiceGo;
    /** Chữ và nút trong mục Gemini, null khi chưa mở lần nào. */
    private TextView geminiHead, geminiAbout, geminiOff, geminiAgain;
    private Toggle talk;
    /** Mục Gemini đang hiện trang chỉnh (true) hay trang lấy mã khóa, và điện thoại đã mở trang của xe chưa. */
    private boolean geminiSet, visited;
    /** Thẻ nút trò chuyện ở màn chính, và bốn ô trong hộp của nó. */
    private Slot talkCard;
    private List<Slot> talkSlots = Collections.emptyList();
    private TextView help;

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
        @Override public void onChange(boolean self) {
            showVoiceState();
            if (Config.VOICE_READY.equals(Config.voiceState(SettingsActivity.this))) updateSlots(); // nút trò chuyện vừa được gán
            else AsyncTask.SERIAL_EXECUTOR.execute(new Runnable() {
                @Override public void run() { readSummary(talkCard); }
            });
        }
    };

    private final ContentObserver geminiWatch = new ContentObserver(h) {
        @Override public void onChange(boolean self) {
            boolean turned = geminiHead != null && geminiHead.isAttachedToWindow() && Config.geminiOn(SettingsActivity.this) != geminiSet;
            if (turned) turn(GEMINI, false); // vừa bật hay vừa tắt: đổi trang
            else showGeminiState();
        }
    };

    private final ContentObserver readerWatch = new ContentObserver(h) {
        @Override public void onChange(boolean self) { showTalkState(); }
    };

    /** Mấy mục chỉ để xem. Mục đang gõ dở, đang coi nhật ký, đang tải bản mới thì không nằm trong này. */
    private static final List<Integer> GIVES_WAY = Arrays.asList(VOICE, GLASS, ABOUT);

    /** Đang ở đây mà bấm nút trên vô lăng, trúng ô còn trống: mở luôn hộp chọn của ô đó. */
    private final ContentObserver chooseWatch = new ContentObserver(h) {
        @Override public void onChange(boolean self) {
            String[] to = Config.choosing(SettingsActivity.this);
            boolean open = shown != null && shown.isShowing() && shown != talkBox;
            if (to != null && (!open || shown == picker || GIVES_WAY.contains(((Box) shown).section))) chooseAction(open ? shown : new Box(), new Slot(to[0], Integer.parseInt(to[1])));
        }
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
        buildKey(row, Config.HOME, WheelView.GEELY_COLOR);
        buildMiddle(row);
        buildKey(row, Config.MODE, WheelView.MODE_COLOR);

        help = text(root, 16, MUTED);
        help.setGravity(Gravity.CENTER_HORIZONTAL);
        help.setLineSpacing(px(3), 1);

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
            @Override public void onClick(View v) { showSettings(new Box(), UPDATE, null); }
        });
        updateBtn.setTextColor(OK);
        ghost(bar, "Cài đặt", new View.OnClickListener() {
            @Override public void onClick(View v) { showSettings(new Box(), VOICE, null); }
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

        talkCard = new Slot(Config.VOICE, SUMMARY);
        middleCard(box, talkCard, WheelView.VOICE_COLOR, bubble(WheelView.VOICE_COLOR)).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTalkButton(new Box()); }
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

    /** Hộp bốn ô của nút trò chuyện, hai bên màn hình đã hết chỗ cho cột thứ ba. Dưới cùng là chỗ xem nói được những gì. */
    private void showTalkButton(final Dialog dialog) {
        talkBox = dialog;
        LinearLayout list = column();
        slots.removeAll(talkSlots);
        talkSlots = addCards(list, Config.VOICE, WheelView.VOICE_COLOR);
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface d) { slots.removeAll(talkSlots); }
        });
        updateSlots();
        LinearLayout actions = hint("");
        ghost(actions, "Nói được những gì", new View.OnClickListener() {
            @Override public void onClick(View v) {
                showSettings(dialog, VOICE, new Runnable() {
                    @Override public void run() { showTalkButton(dialog); }
                });
            }
        }).setTextColor(WheelView.VOICE_COLOR);
        show(dialog, Config.keyName(Config.VOICE), scrolling(list), 560, actions);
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
            @Override public void onClick(View v) { chooseAction(new Box(), slot); }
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
        getContentResolver().registerContentObserver(Config.chooseUri(), false, chooseWatch);
        h.post(refresh);
        Update.watcher = updateWatch;
        Update.look(getApplicationContext());
        showUpdateState();
        showVoiceState(); // lúc đi khỏi đây không ai canh, hộp đang mở có thể đã cũ
        showTalkState();
        geminiWatch.onChange(false);
        final Context app = getApplicationContext();
        AsyncTask.THREAD_POOL_EXECUTOR.execute(new Runnable() {
            @Override public void run() { Voice.prepare(app); } // mở thư viện ra xem nên làm ở luồng phụ
        });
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
        getContentResolver().unregisterContentObserver(chooseWatch);
        sendBroadcast(command("thoi_xem"));
        Update.watcher = null;
    }

    /** Máy đổi cỡ chữ, ngôn ngữ, cỡ cửa sổ là dựng lại màn hình này: đóng hộp cho đàng hoàng, chữ gõ dở thì cất. */
    @Override
    protected void onDestroy() {
        if (shown != null) shown.dismiss();
        super.onDestroy();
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
        showStatus(starting ? "Đang khởi động…" : "Chưa chạy, khởi động lại đầu máy", starting ? MUTED : BAD);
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
        if (logView != null && ((View) logView.getParent()).getScrollY() == 0) logView.setText(colored(log)); // đang cuộn xem dòng cũ thì đừng đẩy đi
    }

    /** Hiện việc đã gán. Tên và icon phải mở file của app khác nên đọc ở luồng phụ. */
    private void updateSlots() {
        String talk = Config.howToTalk(this);
        help.setText("Chạm một ô để chọn việc. Hay bấm thẳng nút trên vô lăng, 2 lần, 3 lần hoặc giữ: ô còn trống tự hiện ra cho chọn.\n"
                + (talk != null && Config.VOICE_READY.equals(Config.voiceState(this)) ? talk + " rồi nói, ví dụ “bật điều hòa”   ·   " : "")
                + "App đang hiện mà bấm lại nút đó thì về app trước" + (talk != null ? "" : "   ·   Nút  <  >  và con lăn điều khiển app nhạc đang phát"));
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
        String voice = Config.voiceState(this);
        final String caption = Config.keyName(card.key) + "  ·  "
                + (voice.startsWith(Config.VOICE_LOADING) ? "đang tải giọng nói " + voice.substring(Config.VOICE_LOADING.length()) + "%"
                : voice.startsWith(Config.VOICE_FAILED) ? "chưa tải được giọng nói"
                : first == null ? "như xe" : slot.name().toLowerCase(Locale.ROOT) + (more == 0 ? "" : ", và " + more + " ô nữa"));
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
    private void chooseAction(final Dialog dialog, final Slot slot) {
        picker = dialog;
        String current = action(slot);
        boolean geely = Config.HOME.equals(slot.key);
        chosenColor = slot.key == null ? START_COLOR : geely ? WheelView.GEELY_COLOR
                : Config.VOICE.equals(slot.key) ? WheelView.VOICE_COLOR : WheelView.MODE_COLOR;
        // Nút GEELY theo xe đã là về màn hình chính, không hiện hai dòng giống nhau.
        if (geely && Config.GO_HOME.equals(current)) current = Config.DEFAULT;
        String[] actions = slot.key == null ? new String[]{Config.NONE}
                : geely ? new String[]{Config.LAST_APP, Config.CAMERA_360, Config.LISTEN, Config.DEFAULT, Config.NONE}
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
                    // Chưa có bộ nghe thì tải luôn, và cho xem đang tải tới đâu.
                    if (Config.LISTEN.equals(action) && !Config.VOICE_READY.equals(Config.voiceState(SettingsActivity.this))) {
                        ask(Voice.LOAD);
                        showSettings(dialog, VOICE, null);
                    } else dialog.dismiss();
                }
            });
        }

        String hint = slot.key == null ? "Màn hình chính hiện vài giây là mở. Đang lùi thì lùi xong mới mở."
                : slot.clicks == Config.HOLD && Config.VOICE.equals(slot.key) ? "Giữ 0,7 giây. Không gán thì lúc nối CarPlay, Android Auto, giữ nút là gọi trợ lý của điện thoại."
                : slot.clicks == Config.HOLD ? "Giữ 0,7 giây. Gán ô này thì bấm 1 lần phải nhả tay ra mới làm."
                : slot.clicks > 1 ? "Gán ô này thì bấm 1 lần sẽ chậm hơn một nhịp." : "Chọn “Không làm gì” thì nút này mất luôn việc của xe.";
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
        Picked picked = new Picked() {
            @Override public void at(App app) {
                assign(slot, Config.APP_PREFIX + app.name.flattenToString());
                dialog.dismiss();
            }
        };
        LinearLayout right = column();
        usualRow = column();
        usualPicked = picked;
        right.addView(usualRow);
        View all = appGrid(picked, current);
        showUsual();
        right.addView(all, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        panes.addView(right, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        show(dialog, slot.key == null ? slot.name() : Config.keyName(slot.key) + "  ·  "
                + slot.name().toLowerCase(Locale.ROOT), panes, 1080, null);
    }

    /** App hay dùng nằm sẵn trên đầu, khỏi cuộn tìm. Đọc xong danh sách app thì mới có. */
    private void showUsual() {
        if (usualRow == null) return;
        usualRow.removeAllViews();
        if (usual.isEmpty()) return;
        section("Hay dùng");
        LinearLayout row = new LinearLayout(this);
        usualRow.addView(row);
        for (int i = 0; i < Usual.MOST; i++) {
            if (i >= usual.size()) {
                // Chừa chỗ, kẻo hai app giãn ra cả hàng. Phải ghi cao 0: để WRAP_CONTENT thì View trơn cao hết hộp, đẩy lưới app ra ngoài.
                row.addView(new View(this), new LinearLayout.LayoutParams(0, 0, 1));
                continue;
            }
            final App app = usual.get(i);
            final Picked picked = usualPicked;
            TextView cell = cell(null, app);
            cell.setLines(1);
            cell.setBackground(ripple(cell.getBackground() == null ? rounded(0, 16, 0) : cell.getBackground(), 16));
            cell.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { picked.at(app); }
            });
            row.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        section("Tất cả");
    }

    private void section(String name) {
        TextView t = text(usualRow, 15, MUTED);
        t.setText(name);
        t.setPadding(px(10), px(4), 0, px(2));
    }

    // ---------------- Cài đặt ----------------

    /**
     * Cài đặt nằm gọn trong một hộp: cột bên trái là các mục, bên phải là trang của mục đang chọn. Hộp không đổi cỡ.
     *
     * @param back từ hộp khác qua đây thì về đâu, null là không có
     */
    private void showSettings(final Dialog dialog, int section, Runnable back) {
        settings = (Box) dialog;
        settings.keep();
        settings.section = NOWHERE;
        settingsBack = back;
        talkBox = null; // hộp của nút trò chuyện mà đổi thành Cài đặt thì theo lệ của Cài đặt
        LinearLayout panel = panel(dialog);
        panel.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout left = column();
        panel.addView(left, new LinearLayout.LayoutParams(px(250), ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout top = top(left, "Cài đặt", back);
        top.setPadding(px(back == null ? 18 : 0), 0, 0, px(10));
        top.setMinimumHeight(px(BACK + 10)); // có nút lùi hay không thì các mục vẫn nằm đúng chỗ đó
        FrameLayout list = new FrameLayout(this);
        lit = new View(this);
        lit.setBackground(rounded(WheelView.VOICE_COLOR & 0x00FFFFFF | 0x2E000000, 16, 0));
        list.addView(lit, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(ROW)));
        LinearLayout rows = column();
        list.addView(rows);
        TextView[] marks = new TextView[SECTIONS.length];
        for (int i = 0; i < SECTIONS.length; i++) marks[i] = sectionRow(rows, i);
        voiceMark = marks[VOICE];
        geminiMark = marks[GEMINI];
        rhythmMark = marks[RHYTHM];
        updateMark = marks[UPDATE];
        mark(rhythmMark, Config.windowName(Config.window(this)), MUTED);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        left.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        View line = new View(this);
        line.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.max(1, px(1)), ViewGroup.LayoutParams.MATCH_PARENT);
        lp.leftMargin = lp.rightMargin = px(14);
        panel.addView(line, lp);

        FrameLayout right = new FrameLayout(this);
        panel.addView(right, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        stage = new FrameLayout(this) {
            /** Trang cũ còn đang mờ đi: đừng để ngón tay trúng nút của nó. */
            @Override public boolean dispatchTouchEvent(MotionEvent e) {
                return getChildCount() > 1 || super.dispatchTouchEvent(e);
            }
        };
        right.addView(stage);
        big(right, "Đóng", new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        }).setLayoutParams(new FrameLayout.LayoutParams(px(CLOSE), px(BAR), Gravity.BOTTOM | Gravity.END));

        turn(section, false);
        showVoiceState();
        showGeminiState();
        showUpdateState();
        put(dialog, panel, 1200, true);
    }

    /** Một mục trong cột bên trái. Trả về dòng chữ nhỏ dưới tên, chưa có chữ thì ẩn. */
    private TextView sectionRow(LinearLayout rows, final int section) {
        LinearLayout row = column();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(18), 0, px(10), 0);
        row.setBackground(ripple(rounded(0, 16, 0), 16));
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (settings.section != section || settings.role) turn(section, false);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(ROW));
        lp.bottomMargin = px(GAP);
        rows.addView(row, lp);
        names[section] = text(row, 20, GHOST);
        names[section].setText(SECTIONS[section]);
        TextView mark = text(row, 15, MUTED);
        mark.setSingleLine();
        mark.setVisibility(View.GONE);
        return mark;
    }

    private static void mark(TextView mark, String what, int color) {
        mark.setText(what);
        mark.setTextColor(color);
        mark.setVisibility(View.VISIBLE);
    }

    /** Qua mục khác: chỉ thay trang bên phải, trang cũ mờ đi, trang mới trượt vào. */
    private void turn(int section, boolean role) {
        final Box box = settings;
        box.keep();
        View typing = box.getCurrentFocus();
        if (typing instanceof EditText) hideKeyboard(typing);
        logView = null;
        boolean same = section == box.section, down = section > box.section, deeper = role || !box.role;
        if (same) changedAt = SystemClock.uptimeMillis(); // đổi ngay dưới ngón tay thì bỏ qua cái thứ hai của chạm đúp
        box.section = section;
        box.role = role;
        box.setCanceledOnTouchOutside(!role); // đang gõ mà chạm trượt ra ngoài thì đừng đóng
        Runnable up = new Runnable() {
            @Override public void run() { turn(GEMINI, false); }
        };
        box.back = role ? up : settingsBack;

        LinearLayout page = column(), bar = new LinearLayout(this);
        bar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        View content = role ? rolePage(bar) : section == VOICE ? voicePage(bar) : section == GEMINI ? geminiPage(bar) : section == GLASS ? glassPage()
                : section == RHYTHM ? rhythmPage() : section == UPDATE ? updatePage(bar) : section == LOG ? logPage(bar) : aboutPage();
        if (role) top(page, "Tên, vai, văn phong", up);
        page.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(BAR));
        under.topMargin = px(12);
        under.rightMargin = px(CLOSE + 10);
        page.addView(bar, under);

        final View old = stage.getChildAt(stage.getChildCount() - 1);
        if (stage.getChildCount() > 1) stage.removeViewAt(0); // chạm liền mấy mục: trang cũ hơn khỏi chờ mờ hết
        stage.addView(page);
        for (int i = 0; i < names.length; i++) names[i].setTextColor(i == section ? TEXT : GHOST);
        int y = px(ROW) * section + px(GAP) * section;
        if (old == null || !ValueAnimator.areAnimatorsEnabled()) {
            if (old != null) stage.removeView(old);
            lit.setTranslationY(y);
            return;
        }
        DecelerateInterpolator slow = new DecelerateInterpolator(1.6f);
        lit.animate().translationY(y).setDuration(TURN_MS).setInterpolator(slow);
        page.setAlpha(0);
        if (same) page.setTranslationX(px(deeper ? 28 : -28));
        else page.setTranslationY(px(down ? 28 : -28));
        page.animate().alpha(1).translationX(0).translationY(0).setDuration(TURN_MS).setInterpolator(slow).withLayer();
        old.animate().cancel();
        old.animate().alpha(0).setDuration(TURN_MS / 2).withLayer().withEndAction(new Runnable() {
            @Override public void run() { stage.removeView(old); }
        });
    }

    private void hideKeyboard(View typed) {
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(typed.getWindowToken(), 0);
    }

    /** Một dòng bật tắt. Chạm đâu trong dòng cũng được, nút gạt trượt ngay tại chỗ, không dựng lại gì. */
    private Toggle toggle(LinearLayout list, String name, String about, boolean on, final Flip flip) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(px(76));
        row.setPadding(px(18), px(12), px(18), px(12));
        row.setBackground(ripple(rounded(0, 16, 0), 16));
        list.addView(row);
        LinearLayout words = column();
        words.setPadding(0, 0, px(24), 0);
        row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        text(words, 20, TEXT).setText(name);
        final Toggle t = new Toggle();
        t.about = text(words, 16, MUTED);
        t.about.setText(about);
        t.about.setLineSpacing(px(3), 1);
        t.about.setPadding(0, px(3), 0, 0);
        t.word = text(row, 20, MUTED);
        t.knob = new Knob(this, px(62), px(34), OK);
        row.addView(t.knob);
        t.show(on);
        row.setOnClickListener(new View.OnClickListener() {
            private long before = -DOUBLE_TAP_MS;

            @Override public void onClick(View v) {
                long now = SystemClock.uptimeMillis();
                if (now - before < DOUBLE_TAP_MS) return; // chạm đúp thì chỉ gạt một lần
                before = now;
                boolean want = !t.knob.on();
                if (t.knob.getVisibility() == View.VISIBLE) t.knob.set(want);
                flip.to(want);
            }
        });
        return t;
    }

    /** Dòng to đầu trang và lời giải thích dưới nó. */
    private TextView head(LinearLayout box) {
        TextView head = text(box, 24, TEXT);
        head.setPadding(px(18), px(8), px(18), px(6));
        return head;
    }

    private TextView body(LinearLayout box) {
        TextView body = text(box, 17, MUTED);
        body.setLineSpacing(px(3), 1);
        body.setPadding(px(18), 0, px(18), px(12));
        return body;
    }

    /** Nhắc quên kính, hỏi lại trước khi mở, đóng, và chào lúc lên xe. */
    private View glassPage() {
        LinearLayout box = column();
        final boolean tells = Config.tellsParked(this);
        Toggle reminds = toggle(box, "Nhắc khi quên đóng kính", "Tắt máy mà kính hay cửa sổ trời còn mở thì máy nói cho biết.", Config.reminds(this), new Flip() {
            @Override public void to(boolean on) {
                if (tells) Config.setReminds(SettingsActivity.this, on);
                else KeyHook.say(getApplicationContext(), "Xe này không cho app biết lúc tắt máy, nên chưa nhắc được");
            }
        });
        if (!tells) reminds.instead("Xe không báo", FAINT);
        toggle(box, "Hỏi lại trước khi mở, đóng kính", "Bấm nút hay nói “đồng ý” rồi mới làm. Tắt thì nói là kính chạy liền.", Config.asksGlass(this), new Flip() {
            @Override public void to(boolean on) {
                Config.setAsksGlass(SettingsActivity.this, on);
                if (!on) KeyHook.say(getApplicationContext(), "Nói mở, đóng kính là chạy liền. Coi chừng kẹt tay");
            }
        });
        toggle(box, "Chào lúc lên xe", "Có nhiệt độ ngoài trời. Đang bật Gemini thì chào đúng tên, đúng vai đã đặt.", Config.greets(this), new Flip() {
            @Override public void to(boolean on) { Config.setGreets(SettingsActivity.this, on); }
        });
        return scrolling(box);
    }

    /** Giọng nói: tải tới đâu rồi, nghe thử, và nói được những gì. */
    private View voicePage(LinearLayout bar) {
        LinearLayout box = column();
        voiceHead = head(box);
        voiceBody = body(box);
        String name = Config.geminiName(this);
        toggle(box, "Nói “" + Wake.phrase(this) + "” là nghe, khỏi bấm nút", (name.isEmpty() || Wake.callable(name) ? "" : "Tên “" + name + "” thì máy nghe không ra. ")
                + "Micro mở suốt lúc màn hình sáng, nghe ngay trên máy, không lưu lại. Có điện thoại hay app khác cần thì nhường.", Config.wakes(this), new Flip() {
            @Override public void to(boolean on) {
                Config.setWakes(SettingsActivity.this, on);
                if (on) ask(Voice.WAKE);
            }
        });
        loudness(box);
        LinearLayout left = column(), right = (LinearLayout) halves(box, left).getChildAt(1);
        sayings(left, "Điều hòa, ghế, rèm", WheelView.MODE_COLOR, "bật điều hòa", "hai mươi bốn độ", "nóng quá", "tăng gió", "lấy gió trong", "bật ghế mát", "mở rèm");
        sayings(left, "Nhạc", START_COLOR, "mở bài lạc trôi", "mở nhạc", "bài kế", "dừng nhạc");
        sayings(right, Config.asksGlass(this) ? "Kính, cửa sổ trời  ·  hỏi lại rồi mới làm" : "Kính, cửa sổ trời", BAD, "mở cửa sổ trời", "hạ kính một nửa", "đóng hết kính rồi bật điều hòa");
        sayings(right, "App và màn hình", WheelView.GEELY_COLOR, "mở YouTube", "mở bản đồ", "mở camera", "về app trước", "về màn hình chính");
        if (Config.geminiOn(this)) sayings(left, "Nói tự nhiên với Gemini  ·  cần mạng", WheelView.VOICE_COLOR, "ngộp thở quá", "kể chuyện vui đi");
        note(bar, "Chạm một câu là xe làm thử liền. Nghe ngay trên máy, không gửi tiếng nói đi đâu.");
        voiceGo = big(bar, "", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!Config.VOICE_READY.equals(Config.voiceState(SettingsActivity.this))) ask(Voice.LOAD);
                else if (talkButtonFree()) {
                    assign(new Slot(Config.VOICE, 1), Config.LISTEN);
                    showVoiceState();
                } else {
                    sendBroadcast(command(Voice.LISTEN));
                    if (!connected) KeyHook.say(getApplicationContext(), "Phần xử lý phím chưa chạy");
                }
            }
        });
        showVoiceState();
        return scrolling(box);
    }

    /** Máy nói to cỡ nào. Chạm mức nào là nghe thử liền mức đó. */
    private void loudness(LinearLayout box) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(px(76));
        row.setPadding(px(18), px(12), px(18), px(12));
        box.addView(row);
        LinearLayout words = column();
        words.setPadding(0, 0, px(24), 0);
        row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        text(words, 20, TEXT).setText("Giọng máy nói to cỡ nào");
        TextView about = text(words, 16, MUTED);
        about.setText("So với nhạc đang nghe. Chạm là nghe thử.");
        about.setPadding(0, px(3), 0, 0);
        final LinearLayout levels = new LinearLayout(this);
        row.addView(levels);
        for (int i = 0; i < Config.LOUDNESS.length; i++) {
            final int which = i;
            TextView level = chip(levels, Config.LOUDNESS[i], WheelView.MODE_COLOR);
            ((LinearLayout.LayoutParams) level.getLayoutParams()).leftMargin = px(8);
            level.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Config.setLoudness(SettingsActivity.this, which);
                    showStyle(levels, Config.LOUDNESS[which]);
                    ask(Voice.SAMPLE);
                }
            });
        }
        showStyle(levels, Config.LOUDNESS[Config.loudness(this)]);
    }

    private void ask(String job) {
        try {
            Voice.ask(this, job);
        } catch (ReflectiveOperationException e) {
            KeyHook.say(getApplicationContext(), "Không gọi được phần giọng nói");
        }
    }

    boolean canListen() {
        return Voice.possible(this);
    }

    /** Chưa nút nào gọi được giọng nói, mà nút trò chuyện còn để như xe: mời gán luôn cho nút đó. */
    private boolean talkButtonFree() {
        return Config.howToTalk(this) == null && Config.DEFAULT.equals(Config.get(this, Config.VOICE, 1));
    }

    /** Gemini. Chưa bật thì chỉ cách lấy mã khóa, bật rồi thì để chỉnh. */
    private View geminiPage(LinearLayout bar) {
        geminiSet = Config.geminiOn(this);
        visited = false;
        LinearLayout box = column();
        geminiHead = head(box);
        geminiAbout = body(box);
        note(bar, geminiSet ? "Tắt là xóa luôn mã khóa khỏi máy." : "");
        geminiOff = big(bar, geminiSet ? "Tắt" : "Bỏ mã này", new View.OnClickListener() {
            private long asked;

            @Override public void onClick(View v) {
                final TextView off = (TextView) v;
                long since = SystemClock.uptimeMillis() - asked;
                if (asked != 0 && since < DOUBLE_TAP_MS) return;
                if (asked != 0 && since < SURE_MS) {
                    gemini(null);
                    return;
                }
                asked = SystemClock.uptimeMillis();
                final CharSequence name = off.getText();
                off.setText("Bấm lần nữa để xóa mã");
                off.setTextColor(BAD);
                h.postDelayed(new Runnable() {
                    @Override public void run() {
                        off.setText(name);
                        off.setTextColor(GHOST);
                    }
                }, SURE_MS);
            }
        });
        geminiAgain = big(bar, "Thử lại", new View.OnClickListener() {
            @Override public void onClick(View v) { gemini(""); }
        });
        geminiAgain.setTextColor(OK);
        if (geminiSet) geminiChoices(box);
        else geminiSetup(box);
        TextView small = text(box, 15, MUTED);
        small.setLineSpacing(px(3), 1);
        small.setPadding(px(18), px(geminiSet ? 10 : 4), px(18), 0);
        small.setText("Google nhận chữ của câu đó, mấy câu trước, giờ, tên, vai, văn phong; không nhận tiếng nói. Gói miễn phí thì người của Google có thể đọc, "
                + "đừng nói chuyện riêng tư. Google yêu cầu từ 18 tuổi, và ghi API này cho người làm phần mềm.");
        showGeminiState();
        return scrolling(box);
    }

    /** Trò chuyện có thành tiếng không, tên, vai, văn phong. */
    private void geminiChoices(LinearLayout box) {
        talk = toggle(box, "Trò chuyện, trả lời thành tiếng", "", Config.talks(this), new Flip() {
            @Override public void to(boolean on) {
                if (Config.VOICE_READY.equals(Config.readerState(SettingsActivity.this))) Config.setTalks(SettingsActivity.this, on);
                else ask(Voice.LOAD_READER);
            }
        });
        showTalkState();
        String name = Config.geminiName(this);
        TextView end = choice(box, "Tên, vai, văn phong", (!name.isEmpty() ? name : (Config.geminiRole(this) + Config.geminiStyle(this)).isEmpty() ? "Chưa đặt" : "Đã đặt") + "  ›", false, GHOST, new View.OnClickListener() {
            @Override public void onClick(View v) { turn(GEMINI, true); }
        });
        ((View) end.getParent()).setMinimumHeight(px(76));
    }

    /** Hình để quét bằng điện thoại, ba bước, và ô để gõ cho ai không quét được. */
    private void geminiSetup(LinearLayout box) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(18), 0, px(18), px(12));
        box.addView(row);
        LinearLayout steps = column();
        steps.setPadding(px(26), 0, 0, 0);
        final TextView join = step(steps, 1, ""), openWifi = text(steps, 16, WheelView.VOICE_COLOR);
        final Intent wifi = new Intent(Settings.ACTION_WIFI_SETTINGS);
        openWifi.setText("Mở cài đặt wifi  ›");
        openWifi.setTypeface(medium());
        openWifi.setPadding(px(50), px(2), px(18), px(12));
        openWifi.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(wifi); }
        });
        step(steps, 2, "Mở máy ảnh trên điện thoại, quét hình này");
        step(steps, 3, "Làm theo trang vừa hiện trên điện thoại");

        FrameLayout frame = new FrameLayout(this);
        frame.setBackground(rounded(0x14FFFFFF, 14, 0x2EFFFFFF));
        final TextView none = new TextView(this);
        none.setText("Xe chưa vào wifi nào");
        none.setTextColor(MUTED);
        none.setTextSize(TypedValue.COMPLEX_UNIT_PX, 17 * unit);
        none.setGravity(Gravity.CENTER);
        frame.addView(none);
        Phone.Host host = new Phone.Host() {
            @Override public void wifi(String name) {
                visited = false;
                none.setVisibility(name == null ? View.VISIBLE : View.GONE);
                openWifi.setVisibility(name == null && wifi.resolveActivity(getPackageManager()) != null ? View.VISIBLE : View.GONE);
                join.setText(name == null ? "Cho xe vào wifi. Không có thì bật điểm phát sóng trên điện thoại rồi cho xe bắt"
                        : (name.isEmpty() ? "Cho điện thoại vào chung wifi với xe" : "Cho điện thoại vào wifi “" + name + "”") + ". Chính điện thoại đang phát wifi đó thì bỏ qua bước này");
                showGeminiState();
            }

            @Override public void visited() {
                visited = true;
                showGeminiState();
            }
        };
        join.setMinLines(2); // đổi wifi thì chữ dài ngắn khác nhau, để sẵn chỗ
        host.wifi(Phone.wifi(this));
        Phone code = new Phone(this, host);
        code.setBackground(rounded(Color.WHITE, 14, 0));
        frame.addView(code);
        row.addView(frame, new LinearLayout.LayoutParams(px(270), px(270)));
        row.addView(steps, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView other = text(box, 16, MUTED);
        other.setText("Không quét được thì lấy mã khóa ở aistudio.google.com/apikey rồi gõ vào đây:");
        other.setPadding(px(18), 0, px(18), px(8));
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, 0, px(18), px(8));
        box.addView(line);
        final EditText typed = field(line, "Dán hoặc gõ mã khóa vào đây", InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        LinearLayout.LayoutParams wide = (LinearLayout.LayoutParams) typed.getLayoutParams();
        wide.width = 0;
        wide.weight = 1;
        typed.setMinHeight(px(BAR)); // cao bằng nút Lưu, kẻo bàn phím hiện lên thì cuộn tới ô mà nút còn khuất
        wide.bottomMargin = 0; // lề dưới mà để ở đây thì ô bị đẩy lên, mất mép trên
        wide.rightMargin = px(10);
        final TextView save = big(line, "Lưu và thử", new View.OnClickListener() {
            @Override public void onClick(View v) {
                String key = Gemini.clean(typed.getText().toString());
                if (key == null) {
                    KeyHook.say(getApplicationContext(), typed.length() == 0 ? "Dán mã khóa vào ô rồi bấm lại" : "Mã khóa này chưa đúng, xem lại có thiếu chữ nào không");
                    return;
                }
                gemini(key);
                typed.setText("");
                // Cất bàn phím, kéo lên đầu trang: phải thấy ngay dòng "Đang thử mã khóa…".
                hideKeyboard(typed);
                geminiHead.requestRectangleOnScreen(new Rect(0, 0, geminiHead.getWidth(), geminiHead.getHeight()));
            }
        });
        save.setTextColor(OK);
        typed.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int action, KeyEvent e) {
                if (e == null || e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) save.performClick();
                return true;
            }
        });
    }

    /** Một bước có số thứ tự. */
    private TextView step(LinearLayout box, int number, String what) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, px(9), 0, px(9));
        box.addView(row);
        TextView mark = new TextView(this);
        mark.setText(String.valueOf(number));
        mark.setTextColor(WheelView.VOICE_COLOR);
        mark.setTextSize(TypedValue.COMPLEX_UNIT_PX, 17 * unit);
        mark.setTypeface(medium());
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(oval(WheelView.VOICE_COLOR & 0x00FFFFFF | 0x26000000));
        row.addView(mark, new LinearLayout.LayoutParams(px(34), px(34)));
        TextView words = text(row, 20, TEXT);
        words.setText(what);
        words.setLineSpacing(px(3), 1);
        words.setPadding(px(16), px(2), 0, 0);
        words.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return words;
    }

    /** Vai có sẵn: tên hiện trên viên, và lời dặn. Chạm là điền vào ô, muốn sửa thì sửa. */
    private static final String[][] ROLES = {
            {"Bạn thân", "Bạn thân lâu năm, xưng tao gọi mày, nói thẳng, hay chọc ghẹo."},
            {"Trợ lý riêng", "Trợ lý riêng, xưng em gọi anh chị, lễ phép, nói gọn."},
            {"Bạn đường", "Bạn đường vui tính, rành món ngon và chuyện xưa các vùng miền, hay đố vui cho tỉnh ngủ."},
            {"Kể chuyện cho bé", "Người kể chuyện cho trẻ nhỏ, xưng cô gọi con, dịu dàng, lời dễ hiểu, hay đố vui."}};

    /** Đặt tên, giao vai, chọn văn phong cho Gemini. */
    private View rolePage(LinearLayout bar) {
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
        note(bar, "Nói miệng cũng được: “từ giờ em tên là Bống”, “từ giờ nói xéo xắt nha”. Đừng ghi chuyện riêng tư.");
        final String[] mine = {null};
        final TextView undo = big(bar, "Lấy lại vai cũ", new View.OnClickListener() {
            @Override public void onClick(View v) {
                role.setText(mine[0]);
                v.setVisibility(View.GONE);
            }
        });
        undo.setVisibility(View.GONE);
        Wrap roles = chips(left, "Vai có sẵn, chạm để dùng", WheelView.VOICE_COLOR);
        for (final String[] one : ROLES) {
            tappable(chip(roles, one[0], WheelView.VOICE_COLOR), new View.OnClickListener() {
                @Override public void onClick(View v) {
                    String now = role.getText().toString();
                    if (!now.trim().isEmpty() && !readyMade(now)) { // chữ tự viết thì phải lấy lại được
                        mine[0] = now;
                        undo.setVisibility(View.VISIBLE);
                    }
                    role.setText(one[1]);
                }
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
        big(bar, "Lưu", new View.OnClickListener() {
            @Override public void onClick(View v) { turn(GEMINI, false); } // rời trang là cất, xem keep
        }).setTextColor(OK);
        final String before = name.getText() + "|" + role.getText() + "|" + style[0];
        settings.keep = new Runnable() {
            @Override public void run() {
                if (before.equals(name.getText() + "|" + role.getText() + "|" + style[0])) return; // không sửa gì thì đừng ghi đè tên vừa đổi bằng miệng
                Config.setGeminiRole(SettingsActivity.this, name.getText().toString(), role.getText().toString(), style[0]);
            }
        };
        return scrolling(box);
    }

    private static boolean readyMade(String role) {
        for (String[] one : ROLES) if (one[1].equals(role)) return true;
        return false;
    }

    /** Viên đang chọn thì sáng lên. */
    private void showStyle(ViewGroup styles, String chosen) {
        for (int i = 0; i < styles.getChildCount(); i++) {
            TextView chip = (TextView) styles.getChildAt(i);
            boolean on = chosen.contentEquals(chip.getText());
            chip.setSelected(on);
            chip.setBackground(ripple(on ? rounded(WheelView.MODE_COLOR & 0x00FFFFFF | 0x5C000000, 23, WheelView.MODE_COLOR) : chipShape(WheelView.MODE_COLOR), 23));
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
        EditText typed = new EditText(this) {
            /** Android soát chính tả bằng tiếng Anh: chạm vào tên Bống là nó bung bảng gợi ý che hết hộp. Bàn phím thì vẫn gợi ý như thường. */
            @Override public boolean isSuggestionsEnabled() { return false; }

            /** Bàn phím hiện lên thì Android chỉ cuộn cho thấy dòng chữ, mép dưới của ô còn khuất. Ô một dòng thì cho thấy cả ô. */
            @Override public boolean requestRectangleOnScreen(Rect part, boolean now) {
                if (getMaxLines() == 1) part = new Rect(0, 0, getWidth(), getHeight());
                return super.requestRectangleOnScreen(part, now);
            }
        };
        typed.setTextSize(TypedValue.COMPLEX_UNIT_PX, 19 * unit);
        typed.setTextColor(TEXT);
        typed.setHintTextColor(FAINT);
        SpannableString plain = new SpannableString(hint);
        plain.setSpan(new TypefaceSpan("sans-serif"), 0, hint.length(), 0); // ô mã khóa dùng chữ đều nét cho dễ dò, lời nhắc thì không cần
        typed.setHint(plain);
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

    private void showTalkState() {
        if (talk == null) return;
        String state = Config.readerState(this);
        boolean failed = state.startsWith(Config.VOICE_FAILED);
        if (Config.VOICE_READY.equals(state)) {
            talk.show(Config.talks(this));
            talk.about.setText("Nói câu không phải là lệnh thì Gemini trả lời, rồi nghe tiếp. Im vài giây hoặc bấm nút là thôi.");
        } else if (state.startsWith(Config.VOICE_LOADING)) {
            talk.instead("Đang tải " + state.substring(Config.VOICE_LOADING.length()) + "%", OK);
            talk.about.setText("Cứ để đó, tải xong là Gemini trả lời thành tiếng.");
        } else {
            talk.instead(failed ? "Tải lại" : "Tải về", failed ? BAD : OK);
            talk.about.setText(failed ? "Chưa tải được: " + state.substring(Config.VOICE_FAILED.length()) + "." + (Voice.wants(this, Voice.READER) ? " Lát nữa máy tự tải lại." : "")
                    : "Cần tải thêm giọng đọc tiếng Việt, 64 MB, một lần.");
        }
    }

    private void showGeminiState() {
        String state = Config.geminiState(this);
        boolean on = Config.geminiOn(this), failed = state.startsWith(Config.GEMINI_FAILED);
        if (geminiMark != null) mark(geminiMark, on ? "Đang bật" : failed ? "Bị lỗi" : state.isEmpty() ? "Đang tắt" : "Đang thử", on ? OK : failed ? BAD : MUTED);
        if (geminiHead == null) return;
        boolean untried = Config.geminiUntried(this);
        geminiHead.setText(on ? "●  Đang bật" : failed ? state.substring(Config.GEMINI_FAILED.length()) : !state.isEmpty() ? "Đang thử mã khóa…"
                : visited ? "Điện thoại đã vào, làm tiếp trên đó" : "Nói sao xe cũng hiểu, và trò chuyện được");
        geminiHead.setTextColor(on ? OK : failed ? BAD : TEXT);
        geminiAbout.setText(on ? "Câu nào máy không hiểu thì hỏi Gemini của Google, cần có mạng. Kính và cửa sổ trời mà Gemini tự đoán ra thì luôn hỏi lại rồi mới làm."
                : untried ? "Mã khóa đã giữ lại rồi, có mạng là máy tự thử lại."
                : !state.isEmpty() && !failed ? "Mã vừa tạo thì Google cần chừng một phút mới nhận, máy tự thử lại trong lúc đó."
                : "Google bắt mỗi người dùng một mã khóa riêng, miễn phí. Quét hình này để lấy mã và gửi qua xe bằng điện thoại, làm một lần. Không bật thì vẫn ra lệnh giọng nói bình thường.");
        geminiOff.setVisibility(on || failed ? View.VISIBLE : View.GONE);
        geminiAgain.setVisibility(failed ? View.VISIBLE : View.GONE);
    }

    /** Một nhóm câu mẫu, mỗi câu một viên. Chạm vào thì làm y như vừa nói câu đó. */
    private void sayings(LinearLayout box, String name, int color, String... sayings) {
        Wrap chips = chips(box, name, color);
        for (final String one : sayings) tappable(chip(chips, one, color), new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!connected) KeyHook.say(getApplicationContext(), "Phần xử lý phím chưa chạy");
                else try {
                    Voice.typed(SettingsActivity.this, one);
                } catch (ReflectiveOperationException e) {
                    KeyHook.say(getApplicationContext(), "Không gọi được phần giọng nói");
                }
            }
        });
    }

    private void tappable(TextView chip, View.OnClickListener tap) {
        chip.setBackground(ripple(chip.getBackground(), 23));
        chip.setOnClickListener(tap);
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

    private TextView chip(ViewGroup chips, String s, int color) {
        TextView chip = new TextView(this);
        chip.setText(s);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * unit);
        chip.setTextColor(TEXT);
        chip.setPadding(px(16), px(11), px(16), px(12));
        chip.setBackground(chipShape(color));
        chips.addView(chip);
        return chip;
    }

    private GradientDrawable chipShape(int color) {
        return rounded(color & 0x00FFFFFF | 0x1C000000, 23, color & 0x00FFFFFF | 0x38000000);
    }

    private void showVoiceState() {
        String state = Config.voiceState(this), head, body, go;
        if (voiceMark != null) mark(voiceMark, Config.VOICE_READY.equals(state) ? "Đã sẵn sàng" : state.startsWith(Config.VOICE_FAILED) ? "Chưa tải được"
                : state.startsWith(Config.VOICE_LOADING) ? "Đang tải " + state.substring(Config.VOICE_LOADING.length()) + "%" : "Chưa tải",
                Config.VOICE_READY.equals(state) ? OK : state.startsWith(Config.VOICE_FAILED) ? BAD : MUTED);
        if (voiceHead == null) return;
        if (!canListen()) {
            head = "Đầu máy này không chạy được";
            body = "Phần nghe giọng nói cần máy đời 64 bit.";
            go = null;
        } else if (Config.VOICE_READY.equals(state)) {
            head = "Đã sẵn sàng";
            String how = Config.howToTalk(this);
            boolean offer = talkButtonFree();
            body = how != null ? how + ", chờ tiếng bíp rồi nói."
                    : offer ? "Còn một bước: chọn nút để gọi. Muốn dùng nút khác thì đóng hộp này rồi chạm ô của nút đó."
                    : "Gán “Ra lệnh giọng nói” cho một nút, bấm nút đó, chờ tiếng bíp rồi nói.";
            go = offer ? "Gán cho nút trò chuyện" : "Nghe thử";
        } else if (state.startsWith(Config.VOICE_LOADING)) {
            head = "Đang tải  ·  " + state.substring(Config.VOICE_LOADING.length()) + "%";
            body = "Cứ để đó hay qua app khác, tải xong là dùng được, máy sẽ báo.";
            go = null;
        } else {
            boolean failed = state.startsWith(Config.VOICE_FAILED);
            head = failed ? "Chưa tải được" : "Chưa tải giọng nói";
            body = failed ? Plain.sentence(state.substring(Config.VOICE_FAILED.length())) + (Voice.wants(this, Voice.EAR) ? " Lát nữa máy tự tải lại." : "")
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

    /** App của ai, hỏi han ở đâu. */
    private View aboutPage() {
        LinearLayout box = column();
        fact(box, "Chủ sở hữu và phát triển", "Tống Thanh Tâm + Lê Trung Lực");
        fact(box, "Nhóm Zalo", "Hội chủ xe Coolray Geely Culy hội");
        fact(box, "Phiên bản", String.valueOf(Config.version(this)));
        fact(box, "Phần nghe giọng nói", "sherpa-onnx (Apache 2.0)  ·  mô hình Zipformer-30M-RNNT-6000h của hynt (CC BY-NC-ND 4.0)");
        fact(box, "Giọng đọc", "Piper vais1000 (CC BY 4.0)  ·  espeak-ng (GPL 3.0)");
        return scrolling(box);
    }

    private void fact(LinearLayout box, String name, String value) {
        TextView above = text(box, 15, MUTED), below = text(box, 22, TEXT);
        above.setText(name);
        above.setPadding(px(18), px(4), px(18), px(3));
        below.setText(value);
        below.setPadding(px(18), 0, px(18), px(16));
    }

    /** Chờ bao lâu thì coi là bấm xong. Chọn là dấu ✓ dời chỗ, trang đứng yên. */
    private View rhythmPage() {
        LinearLayout box = column();
        head(box).setText("Nhịp bấm 2–3 lần");
        body(box).setText("Bấm 2–3 lần mà hay bị tính thành 1 lần thì chọn chậm hơn.");
        final LinearLayout list = column();
        box.addView(list);
        for (final int ms : Config.WINDOWS) {
            TextView end = choice(list, Config.windowName(ms) + "  ·  chờ 0," + ms / 100 + " giây", "", true, WheelView.MODE_COLOR, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Config.setWindow(SettingsActivity.this, ms);
                    showRhythm(list);
                }
            });
            ((View) end.getParent()).setMinimumHeight(px(64));
        }
        showRhythm(list);
        return scrolling(box);
    }

    private void showRhythm(LinearLayout list) {
        int now = Config.window(this);
        for (int i = 0; i < Config.WINDOWS.length; i++) {
            LinearLayout row = (LinearLayout) list.getChildAt(i);
            boolean on = Config.WINDOWS[i] == now;
            ((GradientDrawable) ((RippleDrawable) row.getBackground()).getDrawable(0)).setColor(on ? WheelView.MODE_COLOR & 0x00FFFFFF | 0x1F000000 : 0);
            ((TextView) row.getChildAt(1)).setText(on ? "✓" : "");
        }
        mark(rhythmMark, Config.windowName(now), MUTED);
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
        scroll.setScrollbarFadingEnabled(false); // còn nội dung bên dưới thì phải thấy là còn
        scroll.addView(content);
        return scroll;
    }

    /** Hàng dưới cùng của hộp: lời giải thích nằm bên trái nút Đóng. */
    private LinearLayout hint(String s) {
        LinearLayout row = new LinearLayout(this);
        note(row, s);
        return row;
    }

    private void note(LinearLayout row, String s) {
        TextView t = text(row, 15, MUTED);
        t.setText(s);
        t.setPadding(px(18), 0, px(12), 0);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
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
    private View appGrid(final Picked picked, String current) {
        ActivityInfo entry = current.startsWith(Config.APP_PREFIX) ? Config.entry(getPackageManager(), current) : null;
        chosen = entry == null ? null : new ComponentName(entry.packageName, entry.name);
        grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(px(130));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setScrollbarFadingEnabled(false);
        grid.setSelector(rounded(0x22FFFFFF, 16, 0));
        grid.setAdapter(appCells);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                picked.at(apps.get(position));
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
            return cell((TextView) reuse, apps.get(position));
        }
    };

    /** Ô của một app: hình trên, tên dưới. App đang gán thì có nền màu. */
    private TextView cell(TextView cell, App app) {
        if (cell == null) {
            cell = new TextView(this);
            cell.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15 * unit);
            cell.setTextColor(TEXT);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setLines(2);
            cell.setEllipsize(TextUtils.TruncateAt.END);
            cell.setCompoundDrawablePadding(px(8));
            cell.setPadding(px(6), px(12), px(6), px(8));
        }
        cell.setText(app.label);
        cell.setCompoundDrawablesWithIntrinsicBounds(null, app.icon, null, null);
        cell.setBackground(app.name.equals(chosen) ? rounded(chosenColor & 0x00FFFFFF | 0x33000000, 16, 0) : null);
        return cell;
    }

    private void loadApps() {
        final List<App> known = apps;
        AsyncTask.THREAD_POOL_EXECUTOR.execute(new Runnable() {
            @Override public void run() {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                final List<App> found = readApps(known), often = often(found);
                h.post(new Runnable() {
                    @Override public void run() {
                        apps = found;
                        usual = often;
                        if (known.isEmpty()) showUsual(); // đang mở hộp thì chỉ thêm hàng này lần đầu, khỏi nhảy chỗ dưới tay người ta
                        appCells.notifyDataSetChanged();
                        if (known.isEmpty() && grid != null) showChosen(); // mở hộp chọn trước khi đọc xong
                    }
                });
            }
        });
    }

    private List<App> often(List<App> all) {
        Map<String, App> named = new LinkedHashMap<>();
        for (App app : all) if (!named.containsKey(app.name.getPackageName()) && !app.name.getPackageName().equals(getPackageName())) named.put(app.name.getPackageName(), app);
        List<App> often = new ArrayList<>();
        for (String one : Usual.pick(named.keySet(), Usual.used(this))) often.add(named.get(one));
        return often;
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

    private View logPage(LinearLayout bar) {
        logView = new TextView(this);
        logView.setTextSize(TypedValue.COMPLEX_UNIT_PX, 16 * unit);
        logView.setLineSpacing(px(4), 1);
        logView.setPadding(px(18), px(8), px(18), 0);
        logView.setText(colored(Config.readLog(this)));
        note(bar, "Bấm nút trên vô lăng là hiện thêm ngay ở đây.");
        return scrolling(logView);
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

    private View updatePage(LinearLayout bar) {
        LinearLayout box = column();
        updateHead = head(box);
        updateBody = body(box);
        updateBody.setMinLines(4); // tải xong thì thêm chữ, để sẵn chỗ
        if (Update.possible()) toggle(box, "Tự tải bản mới", "Có bản mới thì tự tải sẵn. Chỉ cài khi bấm nút.", Config.autoUpdate(this), new Flip() {
            @Override public void to(boolean on) { Update.setAuto(getApplicationContext(), on); }
        });
        note(bar, Update.possible() ? "" : "Bản giả lập phải cài tay. Bản trên xe thì bấm là cài.");
        updateGo = big(bar, "", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Update.release != null && Update.possible()) Update.installNow(getApplicationContext());
                else Update.check(getApplicationContext(), null);
            }
        });
        showUpdateState();
        Update.check(getApplicationContext(), null);
        return scrolling(box);
    }

    /** Có bản mới chưa, đang làm tới đâu: hiện lên nút ở góc và trong mục Cập nhật. */
    private void showUpdateState() {
        Update.Release found = Update.release;
        Update.Step step = Update.step;
        updateBtn.setVisibility(found == null ? View.GONE : View.VISIBLE);
        if (updateMark != null) mark(updateMark, found == null ? "Bản " + Config.version(this) : "Có bản mới", found == null ? MUTED : OK);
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
        ((Box) dialog).keep();
        dialog.setCanceledOnTouchOutside(true);
        ((Box) dialog).back = null;
        ((Box) dialog).section = NOWHERE;
        LinearLayout panel = panel(dialog);
        panel.setOrientation(LinearLayout.VERTICAL);
        top(panel, title, null);
        panel.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout bottom = actions != null ? actions : new LinearLayout(this);
        bottom.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        bottom.setPadding(0, px(12), 0, 0);
        ghost(bottom, "Đóng", new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        panel.addView(bottom);
        put(dialog, panel, maxWidth, false);
    }

    /** Khung bo góc của hộp. */
    private LinearLayout panel(Dialog dialog) {
        if (!dialog.isShowing()) dialog.getWindow().requestFeature(Window.FEATURE_NO_TITLE);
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
        panel.setBackground(rounded(PANEL, 24, 0x24FFFFFF));
        panel.setPadding(px(20), px(20), px(20), px(16));
        return panel;
    }

    /** Hàng trên cùng: nút về màn trước nếu có, rồi tới tên. */
    private LinearLayout top(LinearLayout box, String title, final Runnable back) {
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(px(6), 0, 0, px(back == null ? 12 : 8));
        box.addView(top);
        if (back != null) {
            TextView up = text(top, 28, GHOST);
            up.setText("‹");
            up.setContentDescription("Về màn trước");
            up.setGravity(Gravity.CENTER);
            up.setIncludeFontPadding(false);
            up.setPadding(0, 0, 0, px(4)); // dấu này nằm hơi thấp trong ô chữ
            up.setBackground(ripple(rounded(0, BACK / 2, 0x2EFFFFFF), BACK / 2));
            up.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { back.run(); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(BACK), px(BACK));
            lp.rightMargin = px(12);
            up.setLayoutParams(lp);
        }
        TextView head = text(top, 22, TEXT);
        head.setText(title);
        head.setTypeface(medium());
        return top;
    }

    /** Tính cỡ trước khi hiện, chừa lề quanh hộp dù nội dung dài. */
    private void put(Dialog dialog, View panel, int maxWidth, boolean tall) {
        Window window = dialog.getWindow();
        dialog.setContentView(panel);
        View screen = findViewById(android.R.id.content);
        int width = Math.min(px(maxWidth), screen.getWidth() - px(48)), height = screen.getHeight() - px(40);
        if (!tall) {
            panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.AT_MOST));
            height = panel.getMeasuredHeight();
        }
        window.setLayout(width, height);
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
    private TextView ghost(ViewGroup bar, String label, View.OnClickListener l) {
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

    /** Nút ở hàng dưới của Cài đặt: như nút phụ mà to hơn cho dễ bấm. */
    private TextView big(ViewGroup bar, String label, View.OnClickListener l) {
        TextView t = ghost(bar, label, l);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * unit);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(px(BAR));
        t.setBackground(ripple(rounded(0, BAR / 2, 0x2EFFFFFF), BAR / 2));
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
