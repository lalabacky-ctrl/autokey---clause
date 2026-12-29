package vn.cockpit.keyhook;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Hỏi xe có những chức năng nào mà app điều khiển được: điều hòa, quạt, kính, cửa sổ trời.
 *
 * Chỉ hỏi "có hay không" và đọc giá trị. Lớp này không có lệnh nào làm đổi gì trên xe.
 */
final class Probe {
    /** Các mã chuẩn của Android ô tô mà mình quan tâm. */
    private static final TreeMap<Integer, String> KNOWN = new TreeMap<>();

    static {
        KNOWN.put(0x15400500, "quạt: mức gió");
        KNOWN.put(0x15400501, "quạt: hướng gió");
        KNOWN.put(0x15600502, "nhiệt độ đang có");
        KNOWN.put(0x15600503, "nhiệt độ đặt");
        KNOWN.put(0x15200505, "máy lạnh A/C");
        KNOWN.put(0x15200508, "lấy gió trong");
        KNOWN.put(0x15200510, "điều hòa bật / tắt");
        KNOWN.put(0x1520050A, "điều hòa tự động");
        KNOWN.put(0x1540050B, "sưởi ghế");
        KNOWN.put(0x13400BC0, "kính: vị trí");
        KNOWN.put(0x13400BC1, "kính: di chuyển");
        KNOWN.put(0x13200BC4, "kính: khóa");
        KNOWN.put(0x16400B00, "cửa: vị trí");
        KNOWN.put(0x16200B02, "cửa: khóa");
        KNOWN.put(0x11400400, "cần số");
    }

    /** Các lớp của hãng có danh sách mã chức năng, đọc tên ra từ chính lớp đó. */
    private static final String ECARX = "com.ecarx.xui.adaptapi.car.";
    private static final String[] LISTS = {"hvac.IHvac", "vehicle.IBcm", "vehicle.IVehicle", "vehicle.ISeat",
            "vehicle.IDriveMode", "vehicle.ILamp", "vehicle.IAmbienceLight"};

    static final class Report {
        String summary, full, file;
    }

    private final StringBuilder all = new StringBuilder();
    private final List<String> brief = new ArrayList<>();

    private Probe() {
    }

    /** Chậm, gọi ở luồng phụ. */
    static Report run(Context c) {
        Probe p = new Probe();
        p.line("AutoKey " + Config.version(c) + "  ·  " + Build.MANUFACTURER + " " + Build.MODEL + "  ·  Android "
                + Build.VERSION.RELEASE + "  ·  " + (Process.is64Bit() ? "64" : "32") + " bit");
        p.line(Build.DISPLAY);
        p.standard(c);
        p.ecarx(c);
        p.microphone();
        Report r = new Report();
        StringBuilder s = new StringBuilder();
        for (String line : p.brief) s.append(line).append('\n');
        r.summary = s.toString().trim();
        r.full = p.all.toString();
        r.file = save("AutoKey-do-xe.txt", r.full);
        return r;
    }

    private void line(String s) {
        all.append(s).append('\n');
    }

    private void brief(String s) {
        brief.add(s);
        line(s);
    }

    // ---------------- đường chuẩn của Android ----------------

    private void standard(Context c) {
        line("\n== Đường chuẩn của Android");
        try {
            Object manager = properties(c);
            List<?> list = (List<?>) manager.getClass().getMethod("getPropertyList").invoke(manager);
            TreeMap<Integer, Object> found = new TreeMap<>();
            for (Object config : list) found.put((Integer) call(config, "getPropertyId"), config);
            StringBuilder have = new StringBuilder();
            for (int id : found.keySet()) {
                Object config = found.get(id);
                String name = KNOWN.get(id);
                String more = "";
                try {
                    more = "  quyền " + call(config, "getAccess");
                    int[] areas = (int[]) call(config, "getAreaIds");
                    more += "  vùng " + Arrays.toString(areas);
                    if (name != null) {
                        for (int area : areas.length == 0 ? new int[]{0} : areas) {
                            Object value = manager.getClass().getMethod("getProperty", Class.class, int.class, int.class)
                                    .invoke(manager, type(id), id, area);
                            more += "  =" + (value == null ? null : call(value, "getValue"));
                        }
                    }
                } catch (Exception e) {
                    more += "  (" + why(e) + ")";
                }
                line(hex(id) + (name == null ? "" : "  " + name) + more);
                if (name != null) have.append(have.length() == 0 ? "" : ", ").append(name);
            }
            brief("Android: " + found.size() + " mục. " + (have.length() == 0 ? "Không có mục điều hòa, kính." : "Có " + have + "."));
        } catch (Throwable t) {
            brief("Android: không hỏi được (" + why(t) + ")");
        }
    }

    /** Nối vào dịch vụ xe đúng cách AutoKeyServer gốc đang làm trên xe này. Chậm, gọi ở luồng phụ. */
    static Object properties(Context c) throws ReflectiveOperationException, InterruptedException {
        final CountDownLatch ready = new CountDownLatch(1);
        Class<?> carClass = Class.forName("android.car.Car");
        Object car = carClass.getMethod("createCar", Context.class, ServiceConnection.class, Handler.class)
                .invoke(null, c.getApplicationContext(), new ServiceConnection() {
                    @Override public void onServiceConnected(ComponentName name, IBinder service) { ready.countDown(); }
                    @Override public void onServiceDisconnected(ComponentName name) { }
                }, new Handler(Looper.getMainLooper()));
        carClass.getMethod("connect").invoke(car);
        if (!ready.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("dịch vụ xe không trả lời");
        Object manager = carClass.getMethod("getCarManager", String.class).invoke(car, "property");
        if (manager == null) throw new IllegalStateException("không có dịch vụ property");
        return manager;
    }

    /** Tên của mã, rỗng nếu là mã riêng của hãng. */
    static String nameOf(int id) {
        String name = KNOWN.get(id);
        return name == null ? "" : name;
    }

    private static Class<?> type(int id) {
        switch (id & 0x00FF0000) {
            case 0x00200000: return Boolean.class;
            case 0x00600000: return Float.class;
            default: return Integer.class;
        }
    }

    // ---------------- đường riêng của hãng ----------------

    private void ecarx(Context c) {
        line("\n== Đường riêng của hãng");
        try {
            Class<?> carClass = Class.forName(ECARX + "Car");
            Object car = carClass.getMethod("create", Context.class).invoke(null, c);
            if (car == null) throw new IllegalStateException("Car.create trả về rỗng");
            StringBuilder doors = new StringBuilder();
            for (Method m : car.getClass().getMethods()) {
                if (m.getName().startsWith("get") && m.getParameterTypes().length == 0
                        && m.getReturnType().getName().startsWith("com.ecarx")) doors.append(' ').append(m.getName());
            }
            line("Cửa vào:" + doors);
            Object functions = call(car, "getICarFunction");
            if (functions == null) throw new IllegalStateException("không có getICarFunction");
            line("Hàm có sẵn:");
            for (Method m : functions.getClass().getMethods()) {
                if (m.getDeclaringClass() != Object.class) line("  " + m.toString());
            }
            Method supported = open(functions.getClass(), "isFunctionSupported", int.class);
            for (String list : LISTS) list(functions, supported, list);
        } catch (Throwable t) {
            brief("Hãng: không hỏi được (" + why(t) + ")");
        }
    }

    /** Lấy mọi hằng số tên ..._FUNC_... trong lớp, hỏi từng cái xe có không. */
    private void list(Object functions, Method supported, String name) {
        Class<?> type;
        try {
            type = Class.forName(ECARX + name);
        } catch (ClassNotFoundException e) {
            line(name + ": không có lớp này");
            return;
        }
        int asked = 0, yes = 0;
        for (Field f : type.getFields()) {
            if (f.getType() != int.class || !Modifier.isStatic(f.getModifiers()) || !f.getName().contains("FUNC")) continue;
            asked++;
            try {
                int id = f.getInt(null);
                String answer = String.valueOf(supported.invoke(functions, id));
                boolean has = answer.toLowerCase(Locale.ROOT).startsWith("active");
                if (has) yes++;
                line("  " + (has ? "+ " : "- ") + f.getName() + " " + hex(id) + " " + answer);
            } catch (Exception e) {
                line("  ? " + f.getName() + " (" + why(e) + ")");
            }
        }
        brief("Hãng, " + name.substring(name.indexOf('.') + 2) + ": dùng được " + yes + " / " + asked + " chức năng");
    }

    // ---------------- micro ----------------

    private void microphone() {
        line("\n== Micro");
        try (Sound sound = new Sound()) {
            sound.open();
            short[] buffer = new short[Sound.RATE / 10];
            double loudest = 0;
            boolean any = false;
            for (int i = 0; i < 10; i++) {
                int n = sound.read(buffer);
                if (n <= 0) throw new IOException("micro báo lỗi " + n);
                double power = 0;
                for (int k = 0; k < n; k++) {
                    any |= buffer[k] != 0;
                    power += (double) buffer[k] * buffer[k];
                }
                loudest = Math.max(loudest, Math.sqrt(power / n));
            }
            brief("Micro: " + (any ? "thu được, to nhất " + Math.round(loudest) : "mở được mà không có tiếng, app khác đang giữ"));
        } catch (Throwable t) {
            brief("Micro: " + why(t));
        }
    }

    // ---------------- lặt vặt ----------------

    static Object call(Object on, String name) throws ReflectiveOperationException {
        return open(on.getClass(), name).invoke(on);
    }

    private static Method open(Class<?> type, String name, Class<?>... args) throws NoSuchMethodException {
        Method m = type.getMethod(name, args);
        m.setAccessible(true); // lớp cài đặt của hãng thường không công khai
        return m;
    }

    static String hex(int id) {
        return String.format("0x%08x", id);
    }

    static String why(Throwable t) {
        if (t instanceof InvocationTargetException && t.getCause() != null) t = t.getCause();
        String message = t.getMessage();
        return t.getClass().getSimpleName() + (message == null ? "" : ": " + message.split("\n")[0]);
    }

    /** @return chỗ đã ghi, null nếu không ghi được */
    static String save(String name, String text) {
        File folder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File file = new File(folder, name);
        try {
            if (!folder.isDirectory() && !folder.mkdirs()) return null;
            Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
            return file.getPath();
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
