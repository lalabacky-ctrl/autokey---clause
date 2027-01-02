package vn.cockpit.keyhook;

import static org.junit.Assert.*;

import android.content.Context;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Nhiệt độ: kêu tăng thì không bao giờ được gửi số thấp hơn. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class VehicleTest {
    private static final int TEMP = 0x15600503, FAN = 0x15400500;

    public static final class Value {
        final Object value;
        final int status;
        Value(Object value, int status) { this.value = value; this.status = status; }
        public Object getValue() { return value; }
        public int getStatus() { return status; }
    }

    public static final class Shape {
        final int[] areas;
        Shape(int... areas) { this.areas = areas; }
        public int[] getAreaIds() { return areas; }
        public Object getMinValue(int area) { return null; }
        public Object getMaxValue(int area) { return null; }
    }

    /** Xe giả: màn hình ghi số thật, còn app hỏi thì trả số nào là chuyện khác. */
    public static final class Car {
        final Map<String, Value> says = new HashMap<>();
        final List<String> sent = new ArrayList<>();
        int[] areas = {1};
        boolean deaf, honest = true;
        float most = 99;
        public Object getCarPropertyConfig(int id) { return new Shape(areas); }
        public Object getProperty(int id, int area) {
            Value v = says.get(id + ":" + area);
            if (v == null) throw new IllegalArgumentException("vùng " + area);
            return v;
        }
        public void setFloatProperty(int id, int area, float v) { set(id, area, Math.min(v, most)); sent.add(String.valueOf(v)); }
        public void setIntProperty(int id, int area, int v) { set(id, area, v); sent.add(String.valueOf(v)); }
        public void setBooleanProperty(int id, int area, boolean v) { }
        private void set(int id, int area, Object v) { if (!deaf && honest) says.put(id + ":" + area, new Value(v, 0)); }
        Car at(int id, int area, Object v, int status) { says.put(id + ":" + area, new Value(v, status)); return this; }
    }

    private Car car;

    @Before public void setUp() throws Exception { put("manager", car = new Car()); put("lastDegrees", null); }
    @After public void tearDown() throws Exception { put("manager", null); put("lastDegrees", null); }

    private static void put(String name, Object value) throws Exception {
        Field f = Vehicle.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(null, value);
    }

    private static String run(String action) throws Exception {
        Method m = Vehicle.class.getDeclaredMethod("perform", Context.class, String.class);
        m.setAccessible(true);
        try {
            return (String) m.invoke(null, RuntimeEnvironment.getApplication(), action);
        } catch (InvocationTargetException e) {
            return "TỪ CHỐI " + e.getCause().getMessage();
        }
    }

    @Test public void raisesAndLowersFromTheTrueNumber() throws Exception {
        car.at(TEMP, 1, 26f, 0);
        assertEquals("nhiệt độ 27°", run(Vehicle.warmer(1)));
        assertEquals("nhiệt độ 26°", run(Vehicle.warmer(-1)));
        assertEquals("[27.0, 26.0]", car.sent.toString());
    }

    @Test public void junkIsNeverTrusted() throws Exception { // xe thật, 2/1/2027: màn hình 26°, hỏi thì trả 4
        car.honest = false;
        car.at(TEMP, 1, 4f, 0);
        assertTrue(run(Vehicle.warmer(1)).startsWith("TỪ CHỐI Xe không báo đang mấy độ"));
        assertTrue(run(Vehicle.warmer(-1)).startsWith("TỪ CHỐI Xe không báo đang mấy độ"));
        assertEquals("[]", car.sent.toString());
        assertTrue(run(Vehicle.temperature(24)).startsWith("nhiệt độ chỉnh 24°, xe không báo lại"));
        assertTrue(run(Vehicle.warmer(1)).startsWith("nhiệt độ chỉnh 25°"));
        assertEquals("[24.0, 25.0]", car.sent.toString());
    }

    @Test public void unavailableIsNotANumber() throws Exception {
        car.honest = false;
        car.at(TEMP, 1, 22f, 1);
        assertTrue(run(Vehicle.warmer(1)).startsWith("TỪ CHỐI Xe không báo"));
    }

    @Test public void looksInTheOtherDriverAreas() throws Exception {
        car.areas = new int[]{1, 49, 68};
        car.at(TEMP, 1, 4f, 0).at(TEMP, 49, 25f, 0).at(TEMP, 68, 18f, 0);
        run(Vehicle.warmer(1));
        assertEquals("[26.0]", car.sent.toString());
    }

    @Test public void neverGoesTheWrongWayAtTheEnds() throws Exception {
        car.at(TEMP, 1, 32f, 0); // trên mức 30 app cho chỉnh
        assertEquals("TỪ CHỐI Nhiệt độ đang cao nhất rồi, 32°", run(Vehicle.warmer(1)));
        car.at(TEMP, 1, 15.5f, 0);
        assertEquals("TỪ CHỐI Nhiệt độ đang thấp nhất rồi, 15,5°", run(Vehicle.warmer(-1)));
        assertEquals("[]", car.sent.toString());
    }

    @Test public void tellsWhatTheCarReallyDid() throws Exception {
        car.most = 28.5f;
        car.at(TEMP, 1, 25f, 0);
        assertEquals("nhiệt độ 28,5°", run(Vehicle.temperature(30)));
        car.deaf = true;
        assertEquals("TỪ CHỐI Xe chưa làm, vẫn đang 28,5°", run(Vehicle.temperature(20)));
    }

    @Test public void severalDegreesAtOnce() {
        String[][] all = {{"tăng lên hai độ nữa", "Tăng 2 độ"}, {"tăng nhiệt độ lên hai độ", "Tăng 2 độ"}, {"giảm nhiệt độ xuống ba độ", "Giảm 3 độ"}, {"hạ hai độ", "Giảm 2 độ"},
                {"tăng nhiệt độ", "Tăng 1 độ"}, {"nóng quá", "Giảm 1 độ"}, {"tăng nhiệt độ lên hai mươi sáu độ", "Nhiệt độ 26°"}, {"tăng nhiệt độ lên hai sáu độ", "Nhiệt độ 26°"}};
        for (String[] one : all) {
            Phrases.Command c = Phrases.match(one[0], Phrases.builtIn());
            assertEquals(one[0], one[1], c == null ? null : c.title);
        }
        Phrases.Command mixed = Phrases.match("tăng xuống hai độ", Phrases.builtIn());
        assertTrue(mixed == null || !mixed.action.equals(Vehicle.warmer(2)));
    }

    @Test public void fanToo() throws Exception {
        car.at(FAN, 5, 2, 0);
        assertEquals("gió mức 3", run(Vehicle.stronger(1)));
        car.at(FAN, 5, 9, 0);
        assertEquals("TỪ CHỐI Gió đang cao nhất rồi, 9", run(Vehicle.stronger(1)));
        car.at(FAN, 5, 255, 0);
        assertTrue(run(Vehicle.stronger(1)).startsWith("TỪ CHỐI Xe không báo đang gió mức mấy"));
        assertEquals("[3]", car.sent.toString());
    }
}
