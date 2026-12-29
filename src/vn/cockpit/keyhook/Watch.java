package vn.cockpit.keyhook;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Ghi lại xe báo gì trong lúc người lái tự tay mở kính, cửa sổ trời, điều hòa. Mã của mấy thứ này mỗi hãng một kiểu:
 * thấy mã nào đổi đúng lúc bấm thì biết là nó.
 *
 * Chỉ nghe, lớp này không có lệnh nào làm đổi gì trên xe. Sống ngoài màn hình cài đặt vì điều hòa phải chỉnh ở app khác.
 */
final class Watch {
    static final String FILE = "AutoKey-ghi-xe.txt";
    private static final long MAX_MS = 5 * 60_000;
    /** Mã nào đổi quá chừng này lần là đồng hồ, tốc độ, nhiệt độ... không phải thứ mình bấm. */
    private static final int NOISY = 40;
    private static final int MAX_LINES = 2_000;

    private static Watch running;
    private static String last = "";

    private final long begun = SystemClock.elapsedRealtime();
    private final StringBuilder lines = new StringBuilder();
    private final Map<String, String> values = new HashMap<>();
    private final Map<Integer, Integer> changes = new HashMap<>();
    private final Set<Integer> noisy = new HashSet<>();
    private int count;
    private Object manager, callback;
    private Class<?> callbackType;

    private Watch() {
    }

    static synchronized boolean on() {
        if (running != null && SystemClock.elapsedRealtime() - running.begun > MAX_MS) stop();
        return running != null;
    }

    /** Những gì đã ghi, mới nhất ở cuối. */
    static synchronized String text() {
        return running == null ? last : running.lines.toString();
    }

    /** Chậm, gọi ở luồng phụ. @return lỗi, null là đang ghi */
    static String start(Context c) {
        Watch w = new Watch();
        synchronized (Watch.class) {
            if (on()) return null;
            running = w;
        }
        try {
            int n = w.listen(c);
            Log.i("AutoKey", "đang ghi " + n + " mục của xe");
            if (n == 0) throw new IllegalStateException("xe không cho nghe mục nào");
            return null;
        } catch (Throwable t) {
            stop();
            return Probe.why(t);
        }
    }

    /** @return chỗ đã lưu, null nếu không lưu được */
    static synchronized String stop() {
        Watch w = running;
        if (w == null) return null;
        running = null;
        try {
            if (w.manager != null) w.manager.getClass().getMethod("unregisterCallback", w.callbackType).invoke(w.manager, w.callback);
        } catch (Exception e) {
            Log.w("AutoKey", "không gỡ được phần nghe xe", e);
        }
        last = w.lines.toString();
        return Probe.save(FILE, last);
    }

    private int listen(Context c) throws Exception {
        final Object m = Probe.properties(c);
        callbackType = Class.forName("android.car.hardware.property.CarPropertyManager$CarPropertyEventCallback");
        callback = Proxy.newProxyInstance(callbackType.getClassLoader(), new Class<?>[]{callbackType}, new InvocationHandler() {
            @Override public Object invoke(Object self, Method method, Object[] args) {
                switch (method.getName()) {
                    case "hashCode": return System.identityHashCode(self);
                    case "equals": return self == args[0];
                    case "toString": return "AutoKey Watch";
                    case "onChangeEvent": changed(args[0]); return null;
                    default: return null;
                }
            }
        });
        synchronized (Watch.class) {
            if (running != this) return 0;
            manager = m;
        }
        Method register = m.getClass().getMethod("registerCallback", callbackType, int.class, float.class);
        int n = 0;
        for (Object config : (List<?>) m.getClass().getMethod("getPropertyList").invoke(m)) {
            int id = (Integer) Probe.call(config, "getPropertyId");
            try {
                if (((Integer) Probe.call(config, "getAccess") & 1) == 0) continue; // không đọc được
                if ((Integer) Probe.call(config, "getChangeMode") != 1) continue; // chỉ nghe thứ báo khi đổi
                if (Boolean.TRUE.equals(register.invoke(m, callback, id, 0f))) n++;
            } catch (Exception e) {
                Log.w("AutoKey", "không nghe được " + Probe.hex(id) + ": " + Probe.why(e));
            }
        }
        return n;
    }

    private void changed(Object event) {
        try {
            int id = (Integer) Probe.call(event, "getPropertyId"), area = (Integer) Probe.call(event, "getAreaId");
            note(id, area, show(Probe.call(event, "getValue")));
        } catch (Exception e) {
            Log.w("AutoKey", "không đọc được tin của xe", e);
        }
    }

    private void note(int id, int area, String value) {
        synchronized (Watch.class) {
            if (running != this || noisy.contains(id)) return;
            String key = id + "/" + area;
            boolean first = !values.containsKey(key); // lúc mới nghe xe báo giá trị đang có, không phải là đổi
            String old = values.put(key, value);
            if (first || Objects.equals(old, value)) return;
            Integer times = changes.get(id);
            changes.put(id, times == null ? 1 : times + 1);
            if (changes.get(id) > NOISY) {
                noisy.add(id);
                add(Probe.hex(id) + " đổi liên tục, bỏ qua");
                return;
            }
            String name = Probe.nameOf(id);
            add(Probe.hex(id) + (name.isEmpty() ? "" : " " + name) + "  vùng " + area + "  " + old + " → " + value);
        }
    }

    private void add(String line) {
        if (++count > MAX_LINES) return;
        long s = (SystemClock.elapsedRealtime() - begun) / 1000;
        lines.append(String.format("%d:%02d  ", s / 60, s % 60)).append(line).append('\n');
    }

    private static String show(Object value) {
        if (value instanceof Object[]) return Arrays.toString((Object[]) value);
        if (value instanceof byte[]) return Arrays.toString((byte[]) value);
        return String.valueOf(value);
    }
}
