package vn.cockpit.keyhook;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.content.Context;
import android.graphics.Rect;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/**
 * Mở Claude bằng nút vô lăng thì chạm giùm nút nói chuyện (sóng âm) của nó. Claude không có đường nào mở thẳng vào đó.
 *
 * Đọc màn hình bằng đúng bộ Android dùng để thử app, nối vào lúc cần, chạm xong là ngắt. Chỉ nhìn cửa sổ của Claude, chỉ đọc
 * tên của nút, không đọc nội dung trò chuyện. Không chắc là nút nào thì không chạm.
 */
final class Talk {
    static final String CLAUDE = "com.anthropic.claude";
    private static final String TAG = "AutoKey";
    /** App chưa chạy sẵn thì lên khá lâu. */
    private static final long WAIT_MS = 20_000;
    private static final long LOOK_EVERY_MS = 200;
    /** Rời Claude quá chừng này thì thôi. Lúc app đang hiện, có thoáng chốc không cửa sổ nào ở trên. */
    private static final long AWAY_MS = 1500;
    /** Android có khi nối xong mà không đưa cửa sổ nào ra. Quá chừng này thì nối lại. */
    private static final long BLIND_MS = 1500;
    private static final int MAX_NAME = 60, MAX_NODES = 3000;
    private static final int FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES = 1;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    /** Mỗi lần bấm nút là một lượt mới, lượt cũ đang dở thì bỏ. */
    private static volatile int turn;

    /** Để riêng: mẫu chữ nào Android không nhận thì chỉ hỏng việc tìm nút, nút vô lăng vẫn chạy. */
    private static final class Names {
        static final int WORDS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        static final Pattern VOICE = Pattern.compile(
                "\\bvoice\\b|\\b(talk|speak) (to|with) claude\\b|giọng nói|đàm thoại|\\bthoại\\b|nói chuyện", WORDS);
        /** Đọc cho gõ chữ, chọn giọng...: có chữ "voice" mà không phải nút cần tìm. */
        static final Pattern OTHER = Pattern.compile(
                "dictat|transcri|\\b(microphone|mic|record|recording|input|typing|note|memo|message|settings?|select|choose|change|play)\\b"
                        + "|chính tả|micrô|micro|ghi âm|nhập|tin nhắn|cài đặt|chọn|đổi giọng|phát", WORDS);
        /** Nút chỉ hiện khi đang nói chuyện. */
        static final Pattern ENDING = Pattern.compile(
                "\\b(end|exit|stop|close|leave|mute|unmute|pause)\\b|kết thúc|thoát|dừng|đóng|tắt", WORDS);
    }

    private Talk() {
    }

    static boolean startsTalking(String name) {
        return isVoice(name) && !Names.ENDING.matcher(name).find();
    }

    static boolean endsTalking(String name) {
        return isVoice(name) && Names.ENDING.matcher(name).find();
    }

    private static boolean isVoice(String name) {
        return name.length() <= MAX_NAME && Names.VOICE.matcher(name).find() && !Names.OTHER.matcher(name).find();
    }

    static void cancel() {
        turn++;
    }

    static void start(final Context app) {
        final int mine = ++turn;
        WORKER.execute(new Runnable() {
            @Override public void run() {
                if (mine != turn) return;
                try {
                    KeyHook.note(app, "Claude: " + talk(mine), null);
                } catch (Throwable t) {
                    Log.w(TAG, "không chạm được nút nói chuyện", t);
                    KeyHook.note(app, "Claude: không chạm được nút nói chuyện: " + t, null);
                }
            }
        });
    }

    /** @return dòng ghi vào nhật ký */
    private static String talk(int mine) throws Exception {
        long deadline = SystemClock.uptimeMillis() + WAIT_MS;
        String result;
        do result = connectAndLook(mine, deadline); while (result == null);
        return result;
    }

    /** @return null là không nhìn thấy gì, phải nối lại */
    private static String connectAndLook(int mine, long deadline) throws Exception {
        HandlerThread thread = new HandlerThread("autokey-noi-chuyen");
        thread.start();
        UiAutomation ui = null;
        try {
            Class<?> connection = Class.forName("android.app.UiAutomationConnection");
            ui = UiAutomation.class.getConstructor(Looper.class, Class.forName("android.app.IUiAutomationConnection"))
                    .newInstance(thread.getLooper(), connection.getConstructor().newInstance());
            UiAutomation.class.getMethod("connect", int.class).invoke(ui, FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            AccessibilityServiceInfo info = ui.getServiceInfo();
            info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                    | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            ui.setServiceInfo(info);
            return look(ui, mine, deadline);
        } finally {
            if (ui != null) UiAutomation.class.getMethod("disconnect").invoke(ui);
            thread.quitSafely();
        }
    }

    private static String look(UiAutomation ui, int mine, long deadline) {
        long seen = 0, sighted = SystemClock.uptimeMillis();
        Set<String> names = new LinkedHashSet<>();
        while (SystemClock.uptimeMillis() < deadline) {
            if (mine != turn) return "bỏ dở, đã bấm việc khác";
            AccessibilityNodeInfo root = top(ui);
            long now = SystemClock.uptimeMillis();
            if (root != null) sighted = now;
            else if (now - sighted > BLIND_MS) return null;
            if (root != null && CLAUDE.contentEquals(root.getPackageName())) {
                seen = now;
                names.clear();
                Found found = find(root, names);
                if (found.talking) return "đang nói chuyện sẵn";
                if (found.button != null && mine == turn && found.button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return "đã chạm nút “" + found.name + "”";
                }
            } else if (seen != 0 && now - seen > AWAY_MS) {
                return "bỏ dở, đã rời Claude";
            }
            SystemClock.sleep(LOOK_EVERY_MS);
        }
        return seen == 0 ? "chờ mãi không thấy Claude hiện lên"
                : "không thấy nút nói chuyện. Các nút đang có: " + (names.isEmpty() ? "không có tên" : String.join(" | ", names));
    }

    /** Màn hình đang ở trên cùng, null nếu Android chưa đưa ra. */
    private static AccessibilityNodeInfo top(UiAutomation ui) {
        ui.setServiceInfo(ui.getServiceInfo()); // quên những gì đã nhớ, kẻo đọc trúng màn hình cũ
        for (AccessibilityWindowInfo window : ui.getWindows()) {
            AccessibilityNodeInfo root = window.isFocused() ? window.getRoot() : null;
            if (root != null) return root;
        }
        return ui.getRootInActiveWindow();
    }

    private static final class Found {
        AccessibilityNodeInfo button;
        String name;
        boolean talking;
    }

    /** Có nhiều nút hợp tên thì lấy nút thấp nhất: ô gõ chữ nằm dưới cùng. */
    private static Found find(AccessibilityNodeInfo root, Set<String> names) {
        Found found = new Found();
        Rect screen = new Rect(), place = new Rect();
        root.getBoundsInScreen(screen);
        int lowest = -1;
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        for (int i = 0; i < MAX_NODES && !queue.isEmpty(); i++) {
            AccessibilityNodeInfo node = queue.poll();
            for (int c = 0; c < node.getChildCount(); c++) {
                AccessibilityNodeInfo child = node.getChild(c);
                if (child != null) queue.add(child);
            }
            CharSequence said = node.getContentDescription();
            if (said == null || !node.isVisibleToUser()) continue;
            AccessibilityNodeInfo button = clickable(node);
            if (button == null) continue;
            String name = said.toString().trim().replace('\n', ' ');
            button.getBoundsInScreen(place);
            // Nhật ký chỉ ghi tên các nút nhỏ: dòng dài có thể là tên cuộc trò chuyện.
            if (place.width() < screen.width() / 6 && name.length() <= MAX_NAME && names.size() < 15) names.add(name);
            if (endsTalking(name)) found.talking = true;
            if (startsTalking(name) && button.isEnabled() && place.bottom > lowest) {
                lowest = place.bottom;
                found.button = button;
                found.name = name;
            }
        }
        return found;
    }

    /** Chính nó hoặc khung gần nhất bao nó mà chạm được. */
    private static AccessibilityNodeInfo clickable(AccessibilityNodeInfo node) {
        for (int up = 0; node != null && up < 3; up++, node = node.getParent()) if (node.isClickable()) return node;
        return null;
    }
}
