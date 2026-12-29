package android.car.hardware.property;

import android.car.hardware.CarPropertyConfig;
import android.car.hardware.CarPropertyValue;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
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
        if (CAR.containsKey(property)) { // như xe thật: báo giá trị đang có
            for (Map.Entry<Integer, Object> e : CAR.get(property).entrySet()) cb.onChangeEvent(new CarPropertyValue<>(property, e.getKey(), e.getValue()));
        }
        return true;
    }

    public synchronized void unregisterCallback(CarPropertyEventCallback cb) { callbacks.remove(cb); }

    /** Kính, cửa sổ trời, rèm, điều hòa: mã, vùng, giá trị lúc đầu. Mã cuối là mã riêng của hãng, để thử phần dò. */
    private static final Object[][] ITEMS = {{0x13400BC0, 16, 0}, {0x13400BC0, 64, 0}, {0x13400BC0, 256, 0}, {0x13400BC0, 1024, 0},
            {0x13400BC0, 0x10000, 0}, {0x13400BC0, 0x20000, 0}, {0x21030400, 0x10000, false}, {0x15200510, 5, false}, {0x15200505, 117, false},
            {0x15200508, 117, false}, {0x1520050A, 1, false}, {0x15400500, 5, 2}, {0x15600503, 1, 25f}, {0x1540050B, 1, 0}, {0x1540050B, 4, 0}, {0x15400513, 1, 0}, {0x15400513, 4, 0}, {0x21400001, 0, 0}};
    private static final Map<Integer, Map<Integer, Object>> CAR = new LinkedHashMap<>();

    static {
        for (Object[] item : ITEMS) {
            Map<Integer, Object> areas = CAR.get(item[0]);
            if (areas == null) CAR.put((Integer) item[0], areas = new LinkedHashMap<>());
            areas.put((Integer) item[1], item[2]);
        }
    }

    private static CarPropertyConfig config(int id) {
        int[] areas = new int[CAR.get(id).size()];
        int n = 0;
        for (int area : CAR.get(id).keySet()) areas[n++] = area;
        return new CarPropertyConfig(id, 1, areas);
    }

    public List<CarPropertyConfig> getPropertyList() {
        List<CarPropertyConfig> all = new ArrayList<>();
        for (int id : CAR.keySet()) all.add(config(id));
        return all;
    }

    public void fire(int property, int value) {
        fire(property, CAR.containsKey(property) ? CAR.get(property).keySet().iterator().next() : 0, value);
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
        Object value = CAR.containsKey(p) ? CAR.get(p).get(a) : null;
        return new CarPropertyValue<>(p, a, value == null ? 0 : value);
    }
    public CarPropertyValue getProperty(Class c, int p, int a) { return getProperty(p, a); }
    public boolean isPropertyAvailable(int p, int a) { return false; }
    private static boolean cut;

    /** Xe trở chứng, theo cài đặt test_xe: dut (đứt đường nối đang có), tuchoi (không cho), im (nhận mà không làm), khongco (không có mục đó), treo (30 giây mới trả lời). */
    private static String mood() {
        try {
            android.app.Application app = (android.app.Application) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
            String mood = android.provider.Settings.Global.getString(app.getContentResolver(), "test_xe");
            return mood == null ? "" : mood;
        } catch (ReflectiveOperationException e) {
            return "";
        }
    }

    public CarPropertyConfig getCarPropertyConfig(int p) { if (mood().equals("khongco")) return null; return CAR.containsKey(p) ? config(p) : new CarPropertyConfig(); }
    public void setBooleanProperty(int p, int a, boolean v) { set(p, a, v); }
    public void setIntProperty(int p, int a, int v) { set(p, a, v); }
    public void setFloatProperty(int p, int a, float v) { set(p, a, v); }
    public void setProperty(Class c, int p, int a, Object v) { set(p, a, v); }

    private void set(int p, int a, Object v) {
        Log.i("FakeCar", "app ghi 0x" + Integer.toHexString(p) + " = " + v + (CAR.containsKey(p) ? " vùng " + a : ""));
        if (!CAR.containsKey(p)) return;
        String mood = mood();
        if (!mood.equals("dut")) cut = false;
        else if (!cut) { // hỏng đúng một lần, nối lại thì được
            cut = true;
            throw new IllegalStateException("CarNotConnectedException");
        }
        if (mood.equals("tuchoi")) throw new SecurityException("khong co quyen");
        if (mood.equals("treo")) android.os.SystemClock.sleep(30_000);
        if (mood.equals("im")) return;
        if (!CAR.get(p).containsKey(a)) throw new IllegalArgumentException("vùng " + a);
        CAR.get(p).put(a, v);
        fire(p, a, v);
    }
}
