package vn.cockpit.keyhook;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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
    private static final int POWER_AREA = 5, FAN_AREA = 5, TEMP_AREA = 1, AUTO_AREA = 1, AIR_AREA = 117;
    static final int COOLEST = 16, WARMEST = 30, MAX_FAN = 9;

    /** Xe cần một lúc mới làm xong, chờ rồi hãy hỏi lại xem có làm thật không. */
    private static final long GLASS_MS = 5_000, CLIMATE_MS = 1_200;

    /** Chờ tới lượt lâu hơn chừng này thì bỏ. */
    private static final long STALE_MS = 10_000;

    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    /** Chỉ dùng ở luồng WORK. */
    private static Object manager;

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

    static String auto() {
        return AUTO;
    }

    /** Kính chạy có thể kẹp tay, mà máy có thể nghe nhầm: phải hỏi lại người lái. Rèm và điều hòa thì làm luôn. */
    static boolean needsConfirm(String action) {
        for (String one : action.split("\\" + AND)) {
            if (TILT.equals(one) || one.startsWith(GLASS) && !one.startsWith(GLASS + SHADE + ":")) return true;
        }
        return false;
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
                    for (String one : action.split("\\" + AND)) all.add(performSurely(c, one));
                    done = "Xe: " + String.join("; ", all);
                    Voice.report(c, null);
                } catch (Throwable t) {
                    manager = null; // lần sau nối lại
                    Throwable why = t instanceof InvocationTargetException && t.getCause() != null ? t.getCause() : t;
                    Log.w("AutoKey", "xe không làm " + action, why);
                    done = why instanceof Refused ? why.getMessage() : "Xe không làm: " + Probe.why(why);
                    Voice.report(c, why instanceof Refused ? done : "Xe không cho làm việc này");
                }
                KeyHook.note(c, done, null);
            }
        });
    }

    /** Xe không có, hay chưa làm được. Lời để hiện cho người lái. */
    private static final class Refused extends Exception {
        Refused(String message) {
            super(message);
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
            manager = null;
            return perform(c, action);
        }
    }

    /** @return xe báo gì sau khi làm */
    private static String perform(Context c, String action) throws Exception {
        if (manager == null) manager = Probe.properties(c);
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
            if (on && Boolean.FALSE.equals(read(HVAC_AC, AIR_AREA))) write("setBooleanProperty", boolean.class, HVAC_AC, AIR_AREA, true);
            Thread.sleep(CLIMATE_MS);
            return "điều hòa " + onOff(did(on, read(HVAC_POWER, POWER_AREA)));
        }
        if (action.startsWith(TEMPERATURE)) {
            need(HVAC_TEMP, "Xe này không chỉnh được nhiệt độ bằng lệnh");
            float to = target(action.substring(TEMPERATURE.length()), read(HVAC_TEMP, TEMP_AREA), "Xe không cho biết nhiệt độ đang đặt");
            if (Boolean.FALSE.equals(read(HVAC_POWER, POWER_AREA))) setPower(true);
            to = Math.max(COOLEST, Math.min(WARMEST, to));
            write("setFloatProperty", float.class, HVAC_TEMP, TEMP_AREA, to);
            Thread.sleep(CLIMATE_MS);
            return "nhiệt độ " + shown(did(to, read(HVAC_TEMP, TEMP_AREA)), "°");
        }
        if (action.startsWith(FAN)) {
            need(HVAC_FAN, "Xe này không chỉnh được gió bằng lệnh");
            float to = target(action.substring(FAN.length()), read(HVAC_FAN, FAN_AREA), "Xe không cho biết mức gió đang đặt");
            if (Boolean.FALSE.equals(read(HVAC_POWER, POWER_AREA))) setPower(true);
            int level = Math.max(1, Math.min(maxFan(), (int) to));
            write("setIntProperty", int.class, HVAC_FAN, FAN_AREA, level);
            Thread.sleep(CLIMATE_MS);
            return "gió mức " + shown(did(level, read(HVAC_FAN, FAN_AREA)), "");
        }
        if (action.startsWith(INSIDE_AIR)) {
            need(HVAC_RECIRC, "Xe này không đổi được gió trong / ngoài bằng lệnh");
            write("setBooleanProperty", boolean.class, HVAC_RECIRC, AIR_AREA, action.endsWith("1"));
            Thread.sleep(CLIMATE_MS);
            return "lấy gió trong " + onOff(did(action.endsWith("1"), read(HVAC_RECIRC, AIR_AREA)));
        }
        if (action.startsWith(SEAT)) {
            String[] parts = action.substring(SEAT.length()).split(":");
            boolean cool = "mat".equals(parts[0]);
            int id = cool ? SEAT_COOL : SEAT_HEAT, area = Integer.parseInt(parts[1]), level = Integer.parseInt(parts[2]);
            String name = (cool ? "ghế mát" : "sưởi ghế") + (area == PASSENGER_SEAT ? " bên phụ" : "");
            need(id, "Xe này không có " + name + ", hoặc không chỉnh được bằng lệnh");
            // Đang sưởi mà bật mát (hay ngược lại) thì tắt cái kia, kẻo hai cái chạy cùng lúc.
            int other = cool ? SEAT_HEAT : SEAT_COOL;
            Object now = level > 0 ? read(other, area) : null;
            if (now instanceof Integer && (Integer) now > 0) write("setIntProperty", int.class, other, area, 0);
            write("setIntProperty", int.class, id, area, level);
            Thread.sleep(CLIMATE_MS);
            return name + " mức " + shown(did(level, read(id, area)), "");
        }
        if (AUTO.equals(action)) {
            need(HVAC_AUTO, "Xe này không có điều hòa tự động");
            write("setBooleanProperty", boolean.class, HVAC_AUTO, AUTO_AREA, true);
            Thread.sleep(CLIMATE_MS);
            return "điều hòa tự động " + onOff(did(true, read(HVAC_AUTO, AUTO_AREA)));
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
        for (int area = 1; area <= SHADE; area <<= 1) if ((areas & area) != 0) before.add(read(WINDOW_POS, area));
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

    /** "=24" là đúng 24, "1" là tăng 1, "-1" là giảm 1. */
    private static float target(String order, Object now, String unknown) throws Refused {
        if (order.startsWith("=")) return Float.parseFloat(order.substring(1));
        if (!(now instanceof Number)) throw new Refused(unknown);
        return ((Number) now).floatValue() + Float.parseFloat(order);
    }

    private static void setPower(boolean on) throws Exception {
        write("setBooleanProperty", boolean.class, HVAC_POWER, POWER_AREA, on);
        if (on) Thread.sleep(400); // vừa bật mà chỉnh liền thì xe hay bỏ qua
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

    private static void need(int id, String refusal) throws Exception {
        if (manager.getClass().getMethod("getCarPropertyConfig", int.class).invoke(manager, id) == null) throw new Refused(refusal);
    }

    private static int maxFan() {
        try {
            Object config = manager.getClass().getMethod("getCarPropertyConfig", int.class).invoke(manager, HVAC_FAN);
            Object max = config.getClass().getMethod("getMaxValue", int.class).invoke(config, FAN_AREA);
            if (max instanceof Integer && (Integer) max > 1) return (Integer) max;
        } catch (Exception e) {
            Log.w("AutoKey", "không hỏi được mức gió lớn nhất", e);
        }
        return MAX_FAN;
    }

    /** @return null nếu xe không trả lời */
    private static Object read(int id, int area) {
        try {
            Object value = manager.getClass().getMethod("getProperty", int.class, int.class).invoke(manager, id, area);
            return value == null ? null : Probe.call(value, "getValue");
        } catch (Exception e) {
            Log.w("AutoKey", "không đọc được " + Probe.hex(id) + " vùng " + area + ": " + Probe.why(e));
            return null;
        }
    }

    private static void write(String how, Class<?> type, int id, int area, Object value) throws Exception {
        manager.getClass().getMethod(how, int.class, int.class, type).invoke(manager, id, area, value);
        Log.i("AutoKey", "gửi xe " + Probe.hex(id) + " vùng " + area + " = " + value);
    }
}
