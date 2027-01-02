package vn.cockpit.keyhook;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Kính, cửa sổ trời, rèm, điều hòa. Đi qua dịch vụ xe chuẩn của Android ô tô, đúng dịch vụ AutoKeyServer đang dùng.
 *
 * Chỉ làm được đúng những việc liệt kê ở đây, không nhận mã lạ từ ngoài. Không có khóa cửa, số, phanh, lái.
 */
final class Vehicle {
    static final String PREFIX = "xe:";
    private static final String GLASS = PREFIX + "kinh:", TILT = PREFIX + "he_noc", POWER = PREFIX + "dieu_hoa:",
            TEMPERATURE = PREFIX + "nhiet:", FAN = PREFIX + "gio:", INSIDE_AIR = PREFIX + "gio_trong:", SEAT = PREFIX + "ghe:", AUTO = PREFIX + "tu_dong";

    /** Vùng của từng tấm kính, theo bảng vùng chuẩn của Android ô tô. */
    static final int DRIVER = 16, PASSENGER = 64, REAR_LEFT = 256, REAR_RIGHT = 1024, ROOF = 0x10000, SHADE = 0x20000;
    static final int WINDOWS = DRIVER | PASSENGER | REAR_LEFT | REAR_RIGHT;

    /** 0 là đóng kín, 100 là mở hết. */
    private static final int WINDOW_POS = 0x13400BC0;
    private static final int ROOF_TILT = 0x21030400;
    private static final int HVAC_POWER = 0x15200510, HVAC_AC = 0x15200505, HVAC_RECIRC = 0x15200508, HVAC_AUTO = 0x1520050A,
            HVAC_FAN = 0x15400500, HVAC_TEMP = 0x15600503, SEAT_HEAT = 0x1540050B, SEAT_COOL = 0x15400513;
    /** Vùng của Coolray. Xe chia vùng kiểu khác thì hỏi xe, xem {@link #area}. */
    private static final int BOTH_FRONT = 5, LEFT_FRONT = 1, ALL_SEATS = 117;
    static final int COOLEST = 16, WARMEST = 30, MAX_FAN = 9;

    /** Xe cần một lúc mới làm xong, chờ rồi hãy hỏi lại xem có làm thật không. */
    private static final long GLASS_MS = 5_000, CLIMATE_MS = 1_200;

    /** Chờ tới lượt lâu hơn chừng này thì bỏ. */
    private static final long STALE_MS = 10_000;

    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    /** Chỉ dùng ở luồng WORK. */
    private static Object manager;
    /** Đường nối đang dùng, phải tháo ra trước khi nối đường khác. Chỉ dùng ở luồng WORK. */
    private static Object line;

    private Vehicle() {
    }

    static String glass(int areas, int percent) {
        return GLASS + areas + ":" + percent;
    }

    static String tilt() {
        return TILT;
    }

    static String power(boolean on) {
        return POWER + (on ? 1 : 0);
    }

    static String temperature(int degrees) {
        return TEMPERATURE + "=" + degrees;
    }

    static String warmer(int by) {
        return TEMPERATURE + by;
    }

    static String fan(int level) {
        return FAN + "=" + level;
    }

    static String stronger(int by) {
        return FAN + by;
    }

    static String insideAir(boolean on) {
        return INSIDE_AIR + (on ? 1 : 0);
    }

    static final int DRIVER_SEAT = 1, PASSENGER_SEAT = 4;
    /** Ghế có 3 mức, bật là lấy mức giữa. */
    private static final int SEAT_LEVEL = 2;

    /** Ghế mát (thổi gió) hoặc sưởi ghế. */
    static String seat(boolean cool, int area, boolean on) {
        return SEAT + (cool ? "mat:" : "suoi:") + area + ":" + (on ? SEAT_LEVEL : 0);
    }

    private static final String AND = "+";

    /** Nhiều việc trong một câu, làm lần lượt. */
    static String together(List<String> actions) {
        return String.join(AND, actions);
    }

    static List<String> parts(String action) {
        return Arrays.asList(action.split("\\" + AND));
    }

    static String auto() {
        return AUTO;
    }

    /** Kính chạy có thể kẹp tay, mà máy có thể nghe nhầm: phải hỏi lại người lái. Rèm và điều hòa thì làm luôn. */
    static boolean needsConfirm(String action) {
        for (String one : parts(action)) {
            if (TILT.equals(one) || one.startsWith(GLASS) && !one.startsWith(GLASS + SHADE + ":")) return true;
        }
        return false;
    }

    /** Việc này của tấm kính, nói cho người lái nghe rồi hỏi: "Mở kính bên lái". Mỗi câu có một bản đọc sẵn, xem Clips. @return null nếu không có câu nào nói đúng */
    static String asked(String action) {
        if (TILT.equals(action)) return "Hé cửa sổ trời";
        String[] parts = action.substring(GLASS.length()).split(":");
        String what = said(Integer.parseInt(parts[0]));
        return what == null ? null : (parts[1].equals("0") ? "Đóng " : parts[1].equals("100") ? "Mở " : "Mở một phần ") + what;
    }

    private static String said(int areas) {
        switch (areas) {
            case ROOF: return "cửa sổ trời";
            case DRIVER: return "kính bên lái";
            case PASSENGER: return "kính bên phụ";
            case REAR_LEFT: return "kính sau bên trái";
            case REAR_RIGHT: return "kính sau bên phải";
            case WINDOWS: return "hết kính";
            default: return null;
        }
    }

    static boolean raises(String action) {
        return action.equals(warmer(1)) || action.equals(stronger(1));
    }

    static boolean lowers(String action) {
        return action.equals(warmer(-1)) || action.equals(stronger(-1));
    }

    static boolean movesGlass(String action) {
        return TILT.equals(action) || action.startsWith(GLASS);
    }

    static boolean opensGlass(String action) {
        return action.startsWith(GLASS) && action.endsWith(":100");
    }

    /** Cũng mấy tấm kính đó nhưng chỉ mở chừng này phần trăm. */
    static String partly(String action, int percent) {
        return action.substring(0, action.lastIndexOf(':') + 1) + percent;
    }

    // ---------------- lên xe, xuống xe ----------------

    interface Parked {
        /** Vừa tắt máy mà mấy tấm này còn mở. */
        void leftOpen(int glass);
    }

    interface Weather {
        /** @param degrees null là xe không cho biết */
        void at(Integer degrees);
    }

    /** Khóa điện: 1 là khóa, 2 tắt, 3 chỉ có điện, 4 mở, 5 đang đề. 0 là xe không biết. */
    private static final int IGNITION = 0x11400409, IGNITION_ON = 4;
    private static final int OUTSIDE = 0x11600703;
    /** Mở hơn chừng này phần trăm mới tính là quên: có xe đóng kín vẫn báo 1, 2. */
    private static final int AJAR = 3;
    /** Tắt máy rồi thì chừng này sau mới nhìn kính: có người giữ nút cho kính chạy lên nốt, có xe tự đóng. */
    private static final long SETTLE_MS = 2_500;
    /** Dịch vụ xe chết, hay lúc mới nổ máy còn chưa lên, thì chừng này sau nối lại. Lần sau chờ lâu gấp ba lần trước. */
    private static final long BACK_MS = 5_000;
    private static final int TRIES = 6;
    private static volatile Parked parked;
    private static volatile int ignition;

    /** Canh lúc tắt máy. Gọi một lần, lúc phần phím bắt đầu chạy. */
    static void watch(final Context c, Parked listener) {
        parked = listener;
        connectLater(c, 0, TRIES);
    }

    private static void connectLater(final Context c, final long delay, final int tries) {
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override public void run() {
                WORK.execute(new Runnable() {
                    @Override public void run() {
                        try {
                            if (manager == null) manager = connect(c);
                        } catch (Throwable t) {
                            Log.w("AutoKey", "chưa nối được vào xe: " + raw(t));
                            if (tries > 1 && !(t instanceof ClassNotFoundException)) connectLater(c, Math.max(BACK_MS, delay * 3), tries - 1);
                        }
                    }
                });
            }
        }, delay);
    }

    /** Đang nổ máy hay không, null là xe không cho biết. */
    static Boolean running() {
        return ignition == 0 ? null : ignition >= IGNITION_ON;
    }

    /** Xe tự báo mỗi khi khóa điện đổi. Tên hàm mỗi đời thư viện một khác nên dò theo hình dáng. */
    private static void subscribe(final Context c, final Object manager) throws ReflectiveOperationException {
        boolean can = config(IGNITION) != null && config(WINDOW_POS) != null, warms = config(HVAC_TEMP) != null;
        Config.setTellsParked(c, can);
        if (!can && !warms) return;
        for (Method m : manager.getClass().getMethods()) {
            Class<?>[] takes = m.getParameterTypes();
            if (!m.getName().equals("registerCallback") && !m.getName().equals("registerListener") || takes.length != 3 || !takes[0].isInterface() || takes[1] != int.class) continue;
            Object listener = Proxy.newProxyInstance(takes[0].getClassLoader(), new Class<?>[]{takes[0]}, new InvocationHandler() {
                @Override public Object invoke(Object me, Method called, Object[] args) {
                    switch (called.getName()) {
                        case "hashCode": return System.identityHashCode(me);
                        case "equals": return me == args[0];
                        case "toString": return "AutoKey";
                        case "onChangeEvent": changed(c, args[0]); return null;
                        default: return null;
                    }
                }
            });
            if (can) m.invoke(manager, listener, IGNITION, 0f);
            if (warms) m.invoke(manager, listener, HVAC_TEMP, 0f);
            return;
        }
        Log.w("AutoKey", "thư viện xe này không có hàm báo thay đổi");
    }

    private static void changed(final Context c, Object event) {
        try {
            Object id = call(event, "getPropertyId"), value = call(event, "getValue");
            if (Integer.valueOf(HVAC_TEMP).equals(id)) {
                if (((Integer) call(event, "getAreaId") & LEFT_FRONT) == 0) return;
                if (sane(event, SANE_LOW, SANE_HIGH)) remember(((Number) value).floatValue());
                else if (SystemClock.elapsedRealtime() - lastAt > ECHO_MS) lastDegrees = null; // vừa có ai chỉnh mà không biết thành mấy
                return;
            }
            if (!Integer.valueOf(IGNITION).equals(id) || !(value instanceof Integer) || (Integer) value == ignition) return;
            boolean ran = ignition >= IGNITION_ON;
            ignition = (Integer) value;
            Log.i("AutoKey", "khóa điện: " + ignition);
            if (!ran || ignition == 0 || ignition >= IGNITION_ON) return;
        } catch (ReflectiveOperationException e) {
            Log.w("AutoKey", "không hiểu tin của xe", e);
            return;
        }
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override public void run() {
                WORK.execute(new Runnable() {
                    @Override public void run() {
                        if (!Boolean.FALSE.equals(running())) return; // nổ máy lại rồi
                        try {
                            if (manager == null) manager = connect(c);
                        } catch (Throwable t) {
                            Log.w("AutoKey", "tắt máy mà không hỏi được kính: " + raw(t));
                            return;
                        }
                        int open = 0;
                        for (int area = DRIVER; area <= ROOF; area <<= 1) {
                            Object at = ((WINDOWS | ROOF) & area) == 0 ? null : read(WINDOW_POS, area);
                            if (at instanceof Integer && (Integer) at > AJAR) open |= area;
                        }
                        if (open != 0) parked.leftOpen(open);
                    }
                });
            }
        }, SETTLE_MS);
    }

    /** "Kính sau bên trái còn mở". */
    static String left(int glass) {
        String one = said(glass);
        boolean roof = (glass & ROOF) != 0, windows = (glass & WINDOWS) != 0;
        return (one != null && glass != WINDOWS ? one.substring(0, 1).toUpperCase() + one.substring(1) : roof && windows ? "Kính với cửa sổ trời" : Integer.bitCount(glass) + " cửa kính") + " còn mở";
    }

    /** "Đóng kính sau bên trái". */
    static String closing(int glass) {
        String one = said(glass);
        return "Đóng " + (one != null ? one : (glass & ROOF) != 0 ? "kính với cửa sổ trời" : Integer.bitCount(glass) + " cửa kính");
    }

    /** Ngoài trời bao nhiêu độ. */
    static void outside(final Context c, final Weather then) {
        WORK.execute(new Runnable() {
            @Override public void run() {
                Object now = null;
                try {
                    if (manager == null) manager = connect(c);
                    if (config(OUTSIDE) != null) now = read(OUTSIDE, 0);
                } catch (Throwable t) {
                    Log.w("AutoKey", "không hỏi được nhiệt độ ngoài trời: " + raw(t));
                }
                float degrees = now instanceof Number ? ((Number) now).floatValue() : 0;
                then.at(degrees == 0 || degrees < -10 || degrees > 55 ? null : Integer.valueOf(Math.round(degrees))); // cảm biến hư hay báo 0, -40, 85
            }
        });
    }

    /** "Tăng 1 độ" làm xong thì thẻ hiện "Nhiệt độ 25°": người lái biết xe đang ở đâu. @return null là để nguyên tên lệnh */
    private static String told(String action, String done) {
        if (!action.startsWith(TEMPERATURE) && !action.startsWith(FAN)) return null;
        String now = done.split(Config.WHY)[0];
        return now.substring(0, 1).toUpperCase() + now.substring(1);
    }

    /** Làm ở luồng phụ, kẻo dịch vụ xe chậm thì nút bấm phải chờ. */
    static void run(final Context c, final String action) {
        final long asked = SystemClock.elapsedRealtime();
        WORK.execute(new Runnable() {
            @Override public void run() {
                String done;
                try {
                    // Lệnh trước bị xe ngâm lâu. Người lái tưởng là không ăn rồi, để một lúc sau kính tự chạy thì nguy hiểm.
                    if (SystemClock.elapsedRealtime() - asked > STALE_MS) throw new Refused("Xe trả lời chậm quá, đã bỏ lệnh vừa rồi");
                    List<String> all = new ArrayList<>();
                    Refused refused = null;
                    for (String one : parts(action)) {
                        try {
                            all.add(performSurely(c, one));
                        } catch (Refused e) { // một việc xe không làm được thì vẫn làm mấy việc sau
                            if (refused == null) refused = e;
                            Log.i("AutoKey", "xe không làm " + one + ": " + e.getMessage());
                        }
                    }
                    if (refused != null && all.isEmpty()) throw refused;
                    done = "Xe: " + String.join("; ", all) + (refused == null ? "" : ". " + refused.getMessage());
                    Voice.report(c, refused == null ? null : refused.getMessage(), refused == null && all.size() == 1 ? told(action, all.get(0)) : null);
                } catch (Throwable t) {
                    Throwable why = t instanceof InvocationTargetException && t.getCause() != null ? t.getCause() : t;
                    // Xe từ chối thì đường nối vẫn tốt. Hỏng thật mới bỏ, rồi tự nối lại để còn canh lúc tắt máy.
                    if (!(why instanceof Refused)) {
                        drop();
                        if (parked != null) connectLater(c, BACK_MS, TRIES);
                    }
                    Log.w("AutoKey", "xe không làm " + action, why);
                    done = why instanceof Refused ? why.getMessage() : why instanceof Plain.Told ? "Xe không trả lời" : "Xe không cho làm việc này";
                    Voice.report(c, done, null);
                    if (!(why instanceof Refused)) done += Config.WHY + raw(why);
                    else if (((Refused) why).raws != null) done += Config.WHY + ((Refused) why).raws;
                }
                KeyHook.note(c, done, null);
            }
        });
    }

    /** Xe không có, hay chưa làm được. Lời để hiện cho người lái. */
    private static final class Refused extends Exception {
        /** Số liệu gốc, chỉ ghi nhật ký. */
        final String raws;

        Refused(String message) {
            this(message, null);
        }

        Refused(String message, String raws) {
            super(message);
            this.raws = raws;
        }
    }

    /** Dịch vụ xe mới chết rồi sống lại thì đường nối cũ hỏng: nối lại, làm lại một lần. */
    private static String performSurely(Context c, String action) throws Exception {
        try {
            return perform(c, action);
        } catch (InvocationTargetException e) {
            String why = String.valueOf(e.getCause());
            if (!why.contains("NotConnected") && !why.contains("DeadObject")) throw e;
            Log.w("AutoKey", "đường nối vào xe đã đứt, nối lại", e);
            drop();
            return perform(c, action);
        }
    }

    /** @return xe báo gì sau khi làm */
    private static String perform(Context c, String action) throws Exception {
        if (manager == null) manager = connect(c);
        if (action.startsWith(GLASS)) return moveGlass(action.substring(GLASS.length()).split(":"));
        if (TILT.equals(action)) {
            need(ROOF_TILT, "Xe này không hé được cửa sổ trời bằng lệnh");
            write("setBooleanProperty", boolean.class, ROOF_TILT, ROOF, true);
            Thread.sleep(GLASS_MS);
            return "hé cửa sổ trời, đang ở " + shown(read(WINDOW_POS, ROOF), "%");
        }
        if (action.startsWith(POWER)) {
            need(HVAC_POWER, "Xe này không bật tắt được điều hòa bằng lệnh");
            boolean on = action.endsWith("1");
            setPower(on);
            // Nói "bật máy lạnh" là muốn có hơi lạnh. Mục này phải xem trước rồi mới gửi, gửi thừa là nó đảo ngược lại.
            int air = area(HVAC_AC, ALL_SEATS);
            if (on && Boolean.FALSE.equals(read(HVAC_AC, air))) write("setBooleanProperty", boolean.class, HVAC_AC, air, true);
            Thread.sleep(CLIMATE_MS);
            return "điều hòa " + onOff(did(on, read(HVAC_POWER, area(HVAC_POWER, BOTH_FRONT))));
        }
        if (action.startsWith(TEMPERATURE)) {
            need(HVAC_TEMP, "Xe này không chỉnh được nhiệt độ bằng lệnh");
            int area = area(HVAC_TEMP, LEFT_FRONT);
            String order = action.substring(TEMPERATURE.length());
            Float now = setpoint();
            turnOn();
            if (now == null) now = setpoint(); // điều hòa đang tắt thì xe chưa báo, bật lên rồi hỏi lại
            if (now == null && !order.startsWith("=")) now = recent();
            float to = target(order, now, "Xe không báo đang mấy độ. Nói luôn số, ví dụ “hai mươi bốn độ”", raws(HVAC_TEMP));
            to = onward(order, now, within(HVAC_TEMP, area, COOLEST, WARMEST, to), "Nhiệt độ");
            write("setFloatProperty", float.class, HVAC_TEMP, area, to);
            remember(to);
            Thread.sleep(CLIMATE_MS);
            Float after = setpoint();
            if (after == null) return "nhiệt độ chỉnh " + shown(to, "°") + ", xe không báo lại" + Config.WHY + raws(HVAC_TEMP);
            remember(after);
            // Xe chỉ nhích tới được mức của nó thì báo đúng mức đó. Đứng yên mới là không làm.
            if (Math.abs(after - to) >= 0.3f && (now == null || Math.abs(after - now) < 0.3f)) throw new Refused("Xe chưa làm, vẫn đang " + shown(after, "°"));
            return "nhiệt độ " + shown(after, "°");
        }
        if (action.startsWith(FAN)) {
            need(HVAC_FAN, "Xe này không chỉnh được gió bằng lệnh");
            int area = area(HVAC_FAN, BOTH_FRONT);
            String order = action.substring(FAN.length());
            Object now = sound(HVAC_FAN, area, 0, MAX_FAN + 1);
            turnOn();
            if (now == null) now = sound(HVAC_FAN, area, 0, MAX_FAN + 1);
            float to = target(order, now, "Xe không báo đang gió mức mấy. Nói luôn số, ví dụ “gió mức ba”", raws(HVAC_FAN));
            int level = (int) onward(order, now, within(HVAC_FAN, area, 1, MAX_FAN, to), "Gió");
            write("setIntProperty", int.class, HVAC_FAN, area, level);
            Thread.sleep(CLIMATE_MS);
            return "gió mức " + shown(did(level, read(HVAC_FAN, area)), "");
        }
        if (action.startsWith(INSIDE_AIR)) {
            need(HVAC_RECIRC, "Xe này không đổi được gió trong / ngoài bằng lệnh");
            int area = area(HVAC_RECIRC, ALL_SEATS);
            write("setBooleanProperty", boolean.class, HVAC_RECIRC, area, action.endsWith("1"));
            Thread.sleep(CLIMATE_MS);
            return "lấy gió trong " + onOff(did(action.endsWith("1"), read(HVAC_RECIRC, area)));
        }
        if (action.startsWith(SEAT)) {
            String[] parts = action.substring(SEAT.length()).split(":");
            boolean cool = "mat".equals(parts[0]);
            int id = cool ? SEAT_COOL : SEAT_HEAT, seat = Integer.parseInt(parts[1]);
            String name = (cool ? "ghế mát" : "sưởi ghế") + (seat == PASSENGER_SEAT ? " bên phụ" : "");
            need(id, "Xe này không có " + name + ", hoặc không chỉnh được bằng lệnh");
            int area = area(id, seat), level = (int) within(id, area, 0, SEAT_LEVEL, Integer.parseInt(parts[2]));
            // Đang sưởi mà bật mát (hay ngược lại) thì tắt cái kia, kẻo hai cái chạy cùng lúc.
            int other = cool ? SEAT_HEAT : SEAT_COOL;
            Object now = level > 0 ? read(other, area(other, seat)) : null;
            if (now instanceof Integer && (Integer) now > 0) write("setIntProperty", int.class, other, area(other, seat), 0);
            write("setIntProperty", int.class, id, area, level);
            Thread.sleep(CLIMATE_MS);
            return name + " mức " + shown(did(level, read(id, area)), "");
        }
        if (AUTO.equals(action)) {
            need(HVAC_AUTO, "Xe này không có điều hòa tự động");
            int area = area(HVAC_AUTO, LEFT_FRONT);
            write("setBooleanProperty", boolean.class, HVAC_AUTO, area, true);
            Thread.sleep(CLIMATE_MS);
            return "điều hòa tự động " + onOff(did(true, read(HVAC_AUTO, area)));
        }
        throw new Refused("Lệnh lạ: " + action);
    }

    private static String moveGlass(String[] parts) throws Exception {
        int areas = Integer.parseInt(parts[0]), percent = Math.max(0, Math.min(100, Integer.parseInt(parts[1])));
        if ((areas & ~(WINDOWS | ROOF | SHADE)) != 0) throw new Refused("Lệnh lạ");
        need(WINDOW_POS, "Xe này không chỉnh được kính bằng lệnh");
        if (areas == SHADE && percent == 0) {
            Object roof = read(WINDOW_POS, ROOF);
            if (roof instanceof Integer && (Integer) roof > 0) throw new Refused("Đóng cửa sổ trời trước rồi mới đóng rèm");
        }
        Exception failed = null;
        int moved = 0;
        List<Object> before = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (int area = 1; area <= SHADE; area <<= 1) {
            if ((areas & area) == 0) continue;
            Object at = read(WINDOW_POS, area);
            if (at == null && lacks(WINDOW_POS, area)) { // bản xe này không có tấm đó
                areas &= ~area;
                missing.add(name(area));
            } else before.add(at);
        }
        if (areas == 0) throw new Refused("Xe này không có " + String.join(", ", missing) + ", hoặc không chỉnh được bằng lệnh");
        for (int area = 1; area <= SHADE; area <<= 1) {
            if ((areas & area) == 0) continue;
            try { // một tấm không được thì vẫn làm mấy tấm kia
                write("setIntProperty", int.class, WINDOW_POS, area, percent);
                moved++;
            } catch (Exception e) {
                Log.w("AutoKey", "không chỉnh được kính vùng " + area, e);
                failed = e;
            }
        }
        if (moved == 0 && failed != null) throw failed;
        Thread.sleep(GLASS_MS);
        StringBuilder now = new StringBuilder();
        boolean stuck = true;
        int i = 0;
        for (int area = 1; area <= SHADE; area <<= 1) {
            if ((areas & area) == 0) continue;
            Object at = read(WINDOW_POS, area), was = before.get(i++);
            // Kính chạy lâu, chưa tới nơi cũng được. Không nhúc nhích mới là xe không làm.
            if (!(at instanceof Integer) || (Integer) at == percent || !at.equals(was)) stuck = false;
            now.append(now.length() == 0 ? "" : ", ").append(name(area)).append(' ').append(shown(at, "%"));
        }
        if (stuck) throw new Refused("Xe chưa làm: " + now);
        return now.toString();
    }

    private static String name(int area) {
        switch (area) {
            case DRIVER: return "kính lái";
            case PASSENGER: return "kính phụ";
            case REAR_LEFT: return "kính sau trái";
            case REAR_RIGHT: return "kính sau phải";
            case ROOF: return "cửa sổ trời";
            default: return "rèm";
        }
    }

    // ---------------- đang mấy độ ----------------

    /** Xe thật từng trả 4 trong khi màn hình ghi 26°. Ngoài khoảng này là số rác, tin vào thì kêu tăng lại tụt xuống 16°. */
    private static final float SANE_LOW = 15, SANE_HIGH = 33;
    /** Xe không báo thì dùng lại số vừa biết, trong chừng này thôi: để lâu thì người ta đã chỉnh tay trên màn hình rồi. */
    private static final long RECENT_MS = 120_000, ECHO_MS = 3_000;
    private static volatile Float lastDegrees;
    private static volatile long lastAt;

    private static void remember(Float degrees) {
        lastAt = SystemClock.elapsedRealtime();
        lastDegrees = degrees;
    }

    private static Float recent() {
        return SystemClock.elapsedRealtime() - lastAt > RECENT_MS ? null : lastDegrees;
    }

    /** Độ C đang đặt bên lái, null là xe không báo số nào tin được. */
    private static Float setpoint() {
        List<Integer> all = new ArrayList<>(Arrays.asList(LEFT_FRONT));
        for (int one : areas(HVAC_TEMP)) if ((one & LEFT_FRONT) != 0 || one == 0) all.add(one);
        int usual = area(HVAC_TEMP, LEFT_FRONT);
        if (!all.contains(usual)) all.add(usual);
        for (int one : all) {
            Object now = sound(HVAC_TEMP, one, SANE_LOW, SANE_HIGH);
            if (now != null) return ((Number) now).floatValue();
        }
        return null;
    }

    /** Số xe báo, chỉ nhận khi xe nói là dùng được và nằm trong khoảng có lý. */
    private static Object sound(int id, int area, float low, float high) {
        try {
            Object value = manager.getClass().getMethod("getProperty", int.class, int.class).invoke(manager, id, area);
            return value != null && sane(value, low, high) ? call(value, "getValue") : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean sane(Object value, float low, float high) throws ReflectiveOperationException {
        Object n = call(value, "getValue");
        return n instanceof Number && ((Number) n).floatValue() >= low && ((Number) n).floatValue() <= high && Integer.valueOf(0).equals(call(value, "getStatus"));
    }

    /** Xe trả gì cho từng vùng, ghi vào nhật ký để biết đường mà sửa. */
    private static String raws(int id) {
        StringBuilder all = new StringBuilder(hex(id));
        List<Integer> places = new ArrayList<>(Arrays.asList(LEFT_FRONT, 0));
        for (int one : areas(id)) if (!places.contains(one)) places.add(one);
        for (int one : places) {
            try {
                Object value = manager.getClass().getMethod("getProperty", int.class, int.class).invoke(manager, id, one);
                all.append(" v").append(one).append('=').append(value == null ? "-" : call(value, "getValue") + "/" + call(value, "getStatus"));
            } catch (Exception e) {
                all.append(" v").append(one).append("=lỗi");
            }
        }
        return all.toString();
    }

    /** Kêu tăng thì không bao giờ được gửi số thấp hơn đang có, kêu giảm cũng vậy. */
    private static float onward(String order, Object now, float to, String what) throws Refused {
        if (order.startsWith("=") || !(now instanceof Number)) return to;
        float from = ((Number) now).floatValue();
        boolean up = !order.startsWith("-");
        if (up ? to <= from : to >= from) throw new Refused(what + " đang " + (up ? "cao" : "thấp") + " nhất rồi, " + shown(now, "Gió".equals(what) ? "" : "°"));
        return to;
    }

    /** "=24" là đúng 24, "1" là tăng 1, "-1" là giảm 1. */
    private static float target(String order, Object now, String unknown, String raws) throws Refused {
        if (order.startsWith("=")) return Float.parseFloat(order.substring(1));
        if (!(now instanceof Number)) throw new Refused(unknown, raws);
        return ((Number) now).floatValue() + Float.parseFloat(order);
    }

    private static void setPower(boolean on) throws Exception {
        write("setBooleanProperty", boolean.class, HVAC_POWER, area(HVAC_POWER, BOTH_FRONT), on);
        if (on) Thread.sleep(400); // vừa bật mà chỉnh liền thì xe hay bỏ qua
    }

    /** Điều hòa đang tắt mà đòi chỉnh thì bật lên trước. */
    private static void turnOn() throws Exception {
        if (Boolean.FALSE.equals(read(HVAC_POWER, area(HVAC_POWER, BOTH_FRONT)))) setPower(true);
    }

    /** Xe nhận lệnh mà không làm thì phải nói cho người lái biết. Xe không trả lời thì thôi, không đoán. */
    private static Object did(Object wanted, Object now) throws Refused {
        boolean same = now == null || (now instanceof Number && wanted instanceof Number
                ? Math.abs(((Number) now).floatValue() - ((Number) wanted).floatValue()) < 0.3f : now.equals(wanted));
        if (!same) throw new Refused("Xe chưa làm, đang là " + (now instanceof Boolean ? onOff(now) : shown(now, "")));
        return now;
    }

    /** 24.0 thì ghi 24, 24.5 thì ghi 24,5. Xe không trả lời thì nói là không rõ. */
    private static String shown(Object value, String unit) {
        if (!(value instanceof Number)) return "không rõ";
        float n = ((Number) value).floatValue();
        return (n == Math.round(n) ? String.valueOf(Math.round(n)) : String.valueOf(n).replace('.', ',')) + unit;
    }

    private static String onOff(Object value) {
        return value instanceof Boolean ? (Boolean) value ? "bật" : "tắt" : "không rõ";
    }

    // ---------------- nói chuyện với dịch vụ xe ----------------

    /** Bỏ đường nối cũ. Không tháo ra thì mỗi lần nối lại là thêm một đường nằm đó hoài. */
    private static void drop() {
        Object old = line;
        line = manager = null;
        if (old != null) try {
            old.getClass().getMethod("disconnect").invoke(old);
        } catch (Exception e) {
            Log.w("AutoKey", "không tháo được đường nối cũ: " + raw(e));
        }
    }

    /** Nối vào dịch vụ xe đúng cách AutoKeyServer gốc đang làm trên xe này. */
    private static Object connect(final Context c) throws ReflectiveOperationException, InterruptedException, Plain.Told {
        final CountDownLatch ready = new CountDownLatch(1);
        final Object[] mine = new Object[1];
        Class<?> carClass = Class.forName("android.car.Car");
        Object car = carClass.getMethod("createCar", Context.class, ServiceConnection.class, Handler.class)
                .invoke(null, c.getApplicationContext(), new ServiceConnection() {
                    @Override public void onServiceConnected(ComponentName name, IBinder service) { ready.countDown(); }
                    @Override public void onServiceDisconnected(ComponentName name) {
                        if (parked == null) return;
                        WORK.execute(new Runnable() {
                            @Override public void run() {
                                if (line != mine[0]) return; // đường cũ, đã thay rồi
                                drop();
                                connectLater(c, BACK_MS, TRIES);
                            }
                        });
                    }
                }, new Handler(Looper.getMainLooper()));
        mine[0] = car;
        carClass.getMethod("connect").invoke(car);
        if (!ready.await(5, TimeUnit.SECONDS)) {
            carClass.getMethod("disconnect").invoke(car); // kẻo lát nữa nó nối được, thành hai đường
            throw new Plain.Told("xe không trả lời");
        }
        Object manager = carClass.getMethod("getCarManager", String.class).invoke(car, "property");
        if (manager == null) {
            carClass.getMethod("disconnect").invoke(car);
            throw new Plain.Told("xe không cho hỏi");
        }
        line = car;
        Vehicle.manager = manager;
        if (parked != null) try {
            subscribe(c, manager);
        } catch (Exception e) {
            Log.w("AutoKey", "không canh được lúc tắt máy: " + raw(e));
        }
        return manager;
    }

    /** Xe tả mục này ra sao, null là xe không có mục này. */
    private static Object config(int id) throws ReflectiveOperationException {
        return manager.getClass().getMethod("getCarPropertyConfig", int.class).invoke(manager, id);
    }

    private static void need(int id, String refusal) throws Exception {
        if (config(id) == null) throw new Refused(refusal);
    }

    /** Các vùng xe khai cho mục này, rỗng là xe không nói. */
    private static int[] areas(int id) {
        try {
            Object config = config(id), areas = config == null ? null : call(config, "getAreaIds");
            if (areas instanceof int[]) return (int[]) areas;
        } catch (ReflectiveOperationException e) {
            Log.w("AutoKey", "không hỏi được vùng của " + hex(id) + ": " + raw(e));
        }
        return new int[0];
    }

    /** Vùng thường dùng mà xe không trả lời thì lấy vùng xe khai có chứa chỗ đó: mỗi đời xe chia vùng một kiểu. */
    private static int area(int id, int usual) {
        if (read(id, usual) != null) return usual;
        int[] all = areas(id);
        for (int one : all) if ((one & usual) != 0) return one;
        return all.length == 1 ? all[0] : usual;
    }

    /** Xe có khai các vùng của mục này mà không có vùng đó. */
    private static boolean lacks(int id, int area) {
        int[] all = areas(id);
        for (int one : all) if (one == area) return false;
        return all.length > 0;
    }

    /** Giữ trong khoảng chỉnh được: khoảng thường gặp, xe khai hẹp hơn thì theo xe. */
    private static float within(int id, int area, float low, float high, float wanted) {
        try {
            Object config = config(id), least = config.getClass().getMethod("getMinValue", int.class).invoke(config, area),
                    most = config.getClass().getMethod("getMaxValue", int.class).invoke(config, area);
            if (least instanceof Number && most instanceof Number) {
                float from = Math.max(low, ((Number) least).floatValue()), to = Math.min(high, ((Number) most).floatValue());
                if (from < to) { // khai ngược hay khai 0 hết thì coi như không khai
                    low = from;
                    high = to;
                }
            }
        } catch (Exception e) {
            Log.w("AutoKey", "không hỏi được giới hạn của " + hex(id) + ": " + raw(e));
        }
        return Math.max(low, Math.min(high, wanted));
    }

    /** @return null nếu xe không trả lời */
    private static Object read(int id, int area) {
        try {
            Object value = manager.getClass().getMethod("getProperty", int.class, int.class).invoke(manager, id, area);
            return value == null ? null : call(value, "getValue");
        } catch (Exception e) {
            Log.w("AutoKey", "không đọc được " + hex(id) + " vùng " + area + ": " + raw(e));
            return null;
        }
    }

    private static void write(String how, Class<?> type, int id, int area, Object value) throws Exception {
        manager.getClass().getMethod(how, int.class, int.class, type).invoke(manager, id, area, value);
        Log.i("AutoKey", "gửi xe " + hex(id) + " vùng " + area + " = " + value);
    }

    private static Object call(Object on, String name) throws ReflectiveOperationException {
        Method m = on.getClass().getMethod(name);
        m.setAccessible(true); // lớp cài đặt của hãng thường không công khai
        return m.invoke(on);
    }

    private static String hex(int id) {
        return String.format("0x%08x", id);
    }

    /** Lời gốc của máy, chỉ để ghi nhật ký. */
    private static String raw(Throwable t) {
        if (t instanceof InvocationTargetException && t.getCause() != null) t = t.getCause();
        String message = t.getMessage();
        return t.getClass().getSimpleName() + (message == null ? "" : ": " + message.split("\n")[0]);
    }
}
