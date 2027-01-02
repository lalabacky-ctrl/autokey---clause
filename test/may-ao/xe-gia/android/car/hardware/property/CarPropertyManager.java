package android.car.hardware.property;

import android.car.hardware.CarPropertyConfig;
import android.car.hardware.CarPropertyValue;
import android.util.Log;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public class CarPropertyManager {
    public interface CarPropertyEventCallback {
        void onChangeEvent(CarPropertyValue value);
        void onErrorEvent(int property, int area);
        default void onErrorEvent(int property, int area, int code) { onErrorEvent(property, area); }
    }

    private final Map<CarPropertyEventCallback, Set<Integer>> callbacks = new LinkedHashMap<>();

    public synchronized boolean registerCallback(CarPropertyEventCallback cb, int property, float rate) {
        Set<Integer> all = callbacks.get(cb);
        if (all == null) callbacks.put(cb, all = new HashSet<>());
        all.add(property);
        if (car().containsKey(property)) { // như xe thật: báo giá trị đang có
            for (Map.Entry<Integer, Object> e : car().get(property).entrySet()) cb.onChangeEvent(new CarPropertyValue<>(property, e.getKey(), e.getValue()));
        }
        return true;
    }

    public synchronized void unregisterCallback(CarPropertyEventCallback cb) { callbacks.remove(cb); }

    /** Kính, cửa sổ trời, rèm, điều hòa, chìa khóa, nhiệt độ ngoài trời: mã, vùng, giá trị lúc đầu, mức thấp nhất, cao nhất. */
    private static final Map<Integer, Map<Integer, Object>> CAR = new LinkedHashMap<>(), OTHER = new LinkedHashMap<>();
    private static final Map<Integer, Object[]> RANGES = new LinkedHashMap<>(), OTHER_RANGES = new LinkedHashMap<>();

    private static void item(boolean other, int id, Object first, Object least, Object most, int... areas) {
        Map<Integer, Object> all = new LinkedHashMap<>();
        for (int area : areas) all.put(area, first);
        (other ? OTHER : CAR).put(id, all);
        (other ? OTHER_RANGES : RANGES).put(id, new Object[]{least, most});
    }

    static {
        item(false, 0x13400BC0, 0, 0, 100, 16, 64, 256, 1024, 0x10000, 0x20000);
        item(false, 0x21030400, false, null, null, 0x10000);
        item(false, 0x15200510, false, null, null, 5);
        item(false, 0x15200505, false, null, null, 117);
        item(false, 0x15200508, false, null, null, 117);
        item(false, 0x1520050A, false, null, null, 1);
        item(false, 0x15400500, 2, 1, 9, 5);
        item(false, 0x15600503, 25f, 16f, 32f, 1);
        item(false, 0x1540050B, 0, 0, 3, 1, 4);
        item(false, 0x15400513, 0, 0, 3, 1, 4);
        item(false, 0x11400409, 4, null, null, 0);
        item(false, 0x11600703, 31.4f, null, null, 0);
        // Xe đời khác: không cửa sổ trời, không ghế mát, không báo lúc tắt máy, không cho biết nhiệt độ ngoài trời, chia vùng điều hòa kiểu khác, gió có 5 mức, nhiệt độ từ 18 tới 28.
        item(true, 0x13400BC0, 0, 0, 100, 16, 64, 256, 1024);
        item(true, 0x15200510, false, null, null, 117);
        item(true, 0x15200505, false, null, null, 117);
        item(true, 0x15200508, false, null, null, 0);
        item(true, 0x15400500, 2, 1, 5, 117);
        item(true, 0x15600503, 25f, 18f, 28f, 49, 68);
        item(true, 0x1540050B, 0, 0, 3, 1, 4);
    }

    private static Map<Integer, Map<Integer, Object>> car() { return mood().equals("khac") ? OTHER : CAR; }

    private static CarPropertyConfig config(int id) {
        int[] areas = new int[car().get(id).size()];
        int n = 0;
        for (int area : car().get(id).keySet()) areas[n++] = area;
        return new CarPropertyConfig<>(id, (mood().equals("khac") ? OTHER_RANGES : RANGES).get(id), areas);
    }

    public void fire(int property, int value) {
        fire(property, car().containsKey(property) ? car().get(property).keySet().iterator().next() : 0, value);
    }

    /** Đổi trạng thái của xe: vặn chìa khóa, hạ kính bằng tay, trời nóng lên. */
    public void put(int property, int area, Object value) {
        if (car().containsKey(property)) car().get(property).put(area, value);
        fire(property, area, value);
    }

    private synchronized void fire(int property, int area, Object value) {
        int n = 0;
        for (Map.Entry<CarPropertyEventCallback, Set<Integer>> e : callbacks.entrySet()) {
            if (e.getValue().contains(property)) {
                e.getKey().onChangeEvent(new CarPropertyValue<>(property, area, value));
                n++;
            }
        }
        Log.i("FakeCar", "tin hieu 0x" + Integer.toHexString(property) + " = " + value + " -> " + n + " noi nhan");
    }

    public boolean getBooleanProperty(int p, int a) { return Boolean.TRUE.equals(getProperty(p, a).getValue()); }
    public int getIntProperty(int p, int a) { return ((Number) getProperty(p, a).getValue()).intValue(); }
    public CarPropertyValue getProperty(int p, int a) {
        if (!car().containsKey(p)) return new CarPropertyValue<>(p, a, 0);
        Object value = car().get(p).get(a);
        if (value == null) throw new IllegalArgumentException("vùng " + a); // xe thật cũng vậy
        if (p == 0x15600503 && mood().equals("rac")) value = 4f; // xe thật từng trả vậy trong khi đang để 26 độ
        return new CarPropertyValue<>(p, a, value);
    }
    public CarPropertyValue getProperty(Class c, int p, int a) { return getProperty(p, a); }
    public boolean isPropertyAvailable(int p, int a) { return false; }
    private static boolean cut;

    /** Xe trở chứng, theo cài đặt test_xe: dut (đứt đường nối đang có), tuchoi (không cho), im (nhận mà không làm), khongco (không có mục đó), rac (báo nhiệt độ bậy), treo (30 giây mới trả lời), khac (xe đời khác). */
    private static String mood() {
        try {
            android.app.Application app = (android.app.Application) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            String mood = android.provider.Settings.Global.getString(app.getContentResolver(), "test_xe");
            return mood == null ? "" : mood;
        } catch (ReflectiveOperationException e) {
            return "";
        }
    }

    public CarPropertyConfig getCarPropertyConfig(int p) {
        if (car().containsKey(p) && !mood().equals("khongco")) return config(p);
        return mood().isEmpty() ? new CarPropertyConfig() : null;
    }
    public void setBooleanProperty(int p, int a, boolean v) { set(p, a, v); }
    public void setIntProperty(int p, int a, int v) { set(p, a, v); }
    public void setFloatProperty(int p, int a, float v) { set(p, a, v); }
    public void setProperty(Class c, int p, int a, Object v) { set(p, a, v); }

    private void set(int p, int a, Object v) {
        Log.i("FakeCar", "app ghi 0x" + Integer.toHexString(p) + " = " + v + (car().containsKey(p) ? " vùng " + a : ""));
        if (!car().containsKey(p)) return;
        String mood = mood();
        if (!mood.equals("dut")) cut = false;
        else if (!cut) { // hỏng đúng một lần, nối lại thì được
            cut = true;
            throw new IllegalStateException("CarNotConnectedException");
        }
        if (mood.equals("tuchoi")) throw new SecurityException("khong co quyen");
        if (mood.equals("treo")) android.os.SystemClock.sleep(30_000);
        if (mood.equals("im")) return;
        if (!car().get(p).containsKey(a)) throw new IllegalArgumentException("vùng " + a);
        car().get(p).put(a, v);
        fire(p, a, v);
    }
}
