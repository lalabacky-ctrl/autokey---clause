package vn.cockpit.keyhook;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;

import com.flyme.auto.keyserver.handler.Calls;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowApplication;
import org.robolectric.shadows.ShadowToast;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28, shadows = {FlowTest.Recorder.class, FlowTest.FakeManager.class})
public class FlowTest {
    Application app;
    final List<Boolean> claims = new ArrayList<>();

    /** Màn hình của bài này còn mở mà bài sau đã dọn máy thì tin báo tới trễ làm hỏng bài sau. */
    @After public void letGoOfTheScreen() {
        Update.watcher = null;
    }

    @Before public void setUp() throws Exception {
        java.lang.reflect.Field f = KeyHook.class.getDeclaredField("COUNTERS");
        f.setAccessible(true);
        ((java.util.Map<?, ?>) f.get(null)).clear();
        app = RuntimeEnvironment.getApplication();
        // Android giả cho mỗi khung hình tự đẩy đồng hồ đi: nút trên hình vừa chớp sáng là 0,7 giây trôi mất, bấm hóa ra giữ.
        android.animation.ValueAnimator.class.getMethod("setDurationScale", float.class).invoke(null, 0f);
        java.lang.reflect.Field notes = KeyHook.class.getDeclaredField("NOTES"); // dòng còn dở của test trước
        notes.setAccessible(true);
        ((List<?>) notes.get(null)).clear();
        java.lang.reflect.Field watched = KeyHook.class.getDeclaredField("watchedUntil");
        watched.setAccessible(true);
        watched.set(null, 0L);
        writerDone();
        Config.log(app, "\n");
        android.provider.Settings.Global.putString(app.getContentResolver(), "autokey_nhat_ky", null);
        Calls.LOG.clear();
        Calls.canStart = true;
        com.flyme.auto.keyserver.manager.AVMManager.shown = false;
        com.flyme.auto.keyserver.manager.AVMManager.sdk = 0;
        reset(KeyHook.class, "lastApp", null);
        reset(KeyHook.class, "lastBack", null);
        reset(KeyHook.class, "settledAt", 0L);
        reset(Startup.class, "turn", null);
        Update.release = null; // UpdateTest chạy trước để lại
        unlocked(true);
        stacks = new ArrayList<>();
        moved.clear();
        shadowOf(app).grantPermissions("android.permission.INTERACT_ACROSS_USERS_FULL",
                "android.permission.WRITE_SECURE_SETTINGS");
        for (String name : new String[]{"com.example.maps/com.example.maps.Main", "phim/phim.A", "mot/mot.A", "hai/hai.A", "ba/ba.A", "giu/giu.A"}) {
            install(name);
        }
    }

    /** Có app này trong máy, nhưng không có icon ngoài màn hình chính. */
    android.content.pm.ActivityInfo install(String component) {
        android.content.ComponentName name = android.content.ComponentName.unflattenFromString(component);
        android.content.pm.ActivityInfo a = new android.content.pm.ActivityInfo();
        a.packageName = name.getPackageName();
        a.name = name.getClassName();
        a.exported = true;
        a.applicationInfo = new android.content.pm.ApplicationInfo();
        a.applicationInfo.packageName = a.packageName;
        a.applicationInfo.sourceDir = "/data/app/" + a.packageName;
        shadowOf(app.getPackageManager()).addOrUpdateActivity(a);
        return a;
    }

    void unlocked(boolean yes) {
        shadowOf(app.getSystemService(android.os.UserManager.class)).setUserState(android.os.Process.myUserHandle(), yes
                ? org.robolectric.shadows.ShadowUserManager.UserState.STATE_RUNNING_UNLOCKED
                : org.robolectric.shadows.ShadowUserManager.UserState.STATE_RUNNING_LOCKED);
    }

    static void reset(Class<?> type, String field, Object value) throws Exception {
        java.lang.reflect.Field f = type.getDeclaredField(field);
        f.setAccessible(true);
        f.set(null, value);
    }

    void idle(long ms) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }
    void event(String key, int state) { claims.add(KeyHook.claim(app, key, state)); idle(0); }
    void click(String key) { event(key, 1); idle(80); event(key, 2); idle(100); }

    @Test public void unmappedKeyIsLeftToTheCar() {
        click("mode"); click("home"); idle(2000);
        assertEquals(Arrays.asList(false, false, false, false), claims);
        assertTrue(Calls.LOG.isEmpty());
    }

    /** Máy khựng đúng lúc chờ lần bấm thứ hai: lần đó tới rồi mà còn xếp hàng, vẫn phải tính là bấm 2 lần. */
    @Test public void secondClickDuringAStallStillCounts() {
        set("mode", 1, MAPS); set("mode", 2, "cam360");
        android.os.Handler main = new android.os.Handler(Looper.getMainLooper());
        click("mode");
        main.postDelayed(() -> android.os.SystemClock.sleep(600), 20);
        main.postDelayed(() -> KeyHook.claim(app, "mode", 1), 60);
        main.postDelayed(() -> KeyHook.claim(app, "mode", 2), 120);
        idle(3000);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
    }

    @Test public void voiceKeyIsLeftToTheCarUntilAssigned() {
        click("voice"); idle(2000);
        assertEquals(Arrays.asList(false, false), claims);
        set("mode", 1, MAPS); set("home", 2, "cam360"); // gán nút khác không đụng tới nút trò chuyện
        click("voice"); idle(2000);
        assertEquals(Arrays.asList(false, false, false, false), claims);
        assertTrue(Calls.LOG.isEmpty());
    }

    @Test public void voiceKeyOpensItsAppAtOnce() {
        set("voice", 1, MAPS);
        event("voice", 1);
        assertEquals("com.example.maps", shadowOf(app).getNextStartedActivity().getComponent().getPackageName());
        event("voice", 2); idle(3000);
        assertNull(shadowOf(app).getNextStartedActivity());
        assertTrue(Calls.LOG.isEmpty());
        assertTrue(Config.apps(app).contains(MAPS)); // được nạp sẵn như app của nút khác
    }

    @Test public void voiceKeyStillCallsTheCarAssistant() {
        set("voice", 2, MAPS);
        click("voice"); idle(2000);
        assertEquals("bấm ngắn", Arrays.asList("voice:1", "voice:2"), Calls.LOG);
        Calls.LOG.clear();
        event("voice", 1); idle(1500); event("voice", 2); idle(2000);
        assertEquals("giữ lâu", Arrays.asList("voice:giu"), Calls.LOG);
        assertNull(shadowOf(app).getNextStartedActivity());
        click("voice"); click("voice"); idle(2000);
        assertNotNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void voiceKeyHoldCanBeAssignedAlone() {
        set("voice", 0, MAPS);
        click("voice"); idle(2000);
        assertEquals(Arrays.asList("voice:1", "voice:2"), Calls.LOG);
        event("voice", 1); idle(700);
        assertNotNull(shadowOf(app).getNextStartedActivity());
        idle(1000); event("voice", 2); idle(2000);
        assertEquals(2, Calls.LOG.size());
    }

    @Test public void holdCanKeepTheCarAssistant() {
        set("voice", 1, MAPS); set("voice", 0, "mac_dinh");
        event("voice", 1); idle(1500); event("voice", 2); idle(2000);
        assertEquals(Arrays.asList("voice:1", "voice:2"), Calls.LOG);
        assertNull(shadowOf(app).getNextStartedActivity());
        click("voice"); idle(1000);
        assertNotNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void voiceKeyIsLeftToTheCarDuringACall() throws Exception {
        set("voice", 1, MAPS); set("mode", 1, "cam360"); watched();
        org.robolectric.shadows.ShadowTelecomManager phone = shadowOf(app.getSystemService(android.telecom.TelecomManager.class));
        phone.setIsInCall(true);
        event("voice", 1);
        phone.setIsInCall(false); // cúp máy lúc còn giữ nút: nhả cũng phải về xe
        event("voice", 2);
        assertEquals(Arrays.asList(false, false), claims);
        flushLog();
        assertTrue(Config.readLog(app), Config.readLog(app).contains("Nút trò chuyện nhấn — để xe xử lý (đang gọi điện)"));
        assertNull(shadowOf(app).getNextStartedActivity());
        event("voice", 1);
        phone.setIsInCall(true); // có cuộc gọi lúc còn giữ nút: nhả vẫn về mình
        event("voice", 2);
        click("mode"); // nút khác không bị cuộc gọi chặn
        idle(1500); // màn hình AutoKey đang mở: chờ xem bấm mấy lần
        assertEquals(Arrays.asList(false, false, true, true, true, true), claims);
        assertNotNull(shadowOf(app).getNextStartedActivity());
        assertEquals(Arrays.asList("avm"), Calls.LOG);
    }

    @Test public void voiceKeyDoesNotOpenAppsWhileReversing() {
        Calls.canStart = false;
        set("voice", 1, MAPS);
        click("voice"); idle(2000);
        assertNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void doublePressOpensCameraOnlyOnce() {
        Config.set(app, "mode", 2, "cam360");
        click("mode"); click("mode"); idle(2000);
        assertEquals(Arrays.asList(true, true, true, true), claims);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
    }

    @Test public void singlePressKeepsFactoryBehaviourAfterWaiting() {
        Config.set(app, "mode", 2, "cam360");
        click("mode");
        assertTrue(Calls.LOG.isEmpty());
        idle(2000);
        assertEquals(Arrays.asList("mode:1", "mode:2"), Calls.LOG);
    }

    @Test public void slowSecondPressCountsAsTwoSingles() {
        Config.set(app, "home", 2, "cam360");
        click("home"); idle(900); click("home"); idle(900);
        assertEquals(Arrays.asList("home:1", "home:1"), Calls.LOG);
    }

    @Test public void triplePressOpensApp() {
        Config.set(app, "home", 2, "cam360");
        Config.set(app, "home", 3, "app:com.example.maps/com.example.maps.Main");
        click("home"); click("home"); click("home"); idle(2000);
        Intent started = shadowOf(app).getNextStartedActivity();
        assertNotNull(started);
        assertEquals("com.example.maps", started.getComponent().getPackageName());
        assertNull(shadowOf(app).getNextStartedActivity());
        assertTrue(Calls.LOG.isEmpty());
    }

    @Test public void extraPressesInTheSameBurstDoNothing() {
        set("mode", 1, MAPS); set("mode", 2, "cam360");
        for (int presses = 3; presses <= 5; presses++) {
            Calls.LOG.clear();
            for (int i = 0; i < presses; i++) click("mode");
            idle(2000);
            assertEquals(presses + " cái", Arrays.asList("avm"), Calls.LOG);
            assertNull(presses + " cái", shadowOf(app).getNextStartedActivity());
        }
        set("home", 2, "man_hinh_chinh"); set("home", 3, "cam360"); Calls.LOG.clear();
        for (int i = 0; i < 5; i++) click("home");
        idle(2000);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
    }

    @Test public void afterARestTheNextBurstCounts() {
        set("mode", 1, MAPS); set("mode", 2, "cam360");
        for (int i = 0; i < 2; i++) { event("mode", 1); idle(80); event("mode", 2); idle(100); }
        idle(199);
        event("mode", 1); event("mode", 2); // mới ngơi 0,299 giây: vẫn là bấm dư
        idle(300);
        assertNull(shadowOf(app).getNextStartedActivity());
        click("mode"); idle(1000); // ngơi đủ rồi
        assertNotNull(shadowOf(app).getNextStartedActivity());
        click("mode"); click("mode"); idle(300); click("mode"); click("mode"); idle(1000);
        assertEquals(Arrays.asList("avm", "avm", "avm"), Calls.LOG);
    }

    @Test public void burstOnACarThatNeverSaysReleaseDoesNotJamTheKey() {
        set("mode", 1, MAPS); set("mode", 2, "cam360");
        event("mode", 1); idle(150); event("mode", 1); idle(150); event("mode", 1); // cái thứ ba là bấm dư
        assertEquals(Arrays.asList("avm"), Calls.LOG);
        idle(1200);
        assertNull(shadowOf(app).getNextStartedActivity());
        event("mode", 1); idle(3000);
        assertNotNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void onlyOnePressAssignedNeverSkipsAPress() {
        set("mode", 1, "cam360");
        for (int i = 0; i < 4; i++) click("mode");
        assertEquals(4, Calls.LOG.size());
    }

    @Test public void appIsNotOpenedOverReverseCamera() {
        Calls.canStart = false;
        Config.set(app, "mode", 1, "app:com.example.maps/com.example.maps.Main");
        click("mode"); idle(2000);
        assertNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void onlySinglePressMappedActsImmediately() {
        Config.set(app, "mode", 1, "cam360");
        event("mode", 1);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
        event("mode", 2); idle(2000);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
    }

    @Test public void longHoldOfModeDoesNothingLikeTheCar() {
        Config.set(app, "mode", 2, "cam360");
        event("mode", 1); idle(700); event("mode", 4); idle(900); event("mode", 2); idle(2000);
        assertTrue(Calls.LOG.isEmpty());
        click("mode"); idle(2000);
        assertEquals(Arrays.asList("mode:1", "mode:2"), Calls.LOG);
    }

    @Test public void slowishSingleClickStillCountsOnce() {
        Config.set(app, "mode", 2, "cam360");
        event("mode", 1); idle(900); event("mode", 2); idle(2000);
        assertEquals(Arrays.asList("mode:1", "mode:2"), Calls.LOG);
    }

    @Test public void longHoldOfGeelyStillGoesHome() {
        Config.set(app, "home", 2, "cam360");
        event("home", 1); idle(2000); event("home", 2); idle(2000);
        assertEquals(Arrays.asList("home:1"), Calls.LOG);
    }

    @Test public void missingReleaseDoesNotPoisonTheNextPress() {
        Config.set(app, "mode", 2, "cam360");
        event("mode", 1); idle(3000);
        click("mode"); idle(2000);
        assertEquals(Arrays.asList("mode:1", "mode:2"), Calls.LOG);
    }

    /** Chờ tới lúc nhật ký được ghi xong, kể cả dòng đang hoãn. */
    void flushLog() throws Exception {
        idle(1000);
        writerDone();
    }

    /** Chờ luồng ghi nhật ký làm xong việc đã giao, không cho giờ trôi. */
    void writerDone() throws Exception {
        java.lang.reflect.Field f = KeyHook.class.getDeclaredField("LOG_WRITER");
        f.setAccessible(true);
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        ((java.util.concurrent.Executor) f.get(null)).execute(done::countDown);
        assertTrue(done.await(10, java.util.concurrent.TimeUnit.SECONDS));
    }

    /** Như lúc màn hình AutoKey đang mở. */
    void watched() throws Exception { reset(KeyHook.class, "watchedUntil", Long.MAX_VALUE); }

    @Test public void logKeepsOrderAndNamesTheAction() throws Exception {
        Config.set(app, "mode", 2, "cam360");
        watched();
        click("mode"); click("mode"); idle(2000); flushLog();
        String[] lines = Config.readLog(app).split("\n");
        assertEquals(String.join("|", lines), 5, lines.length);
        assertTrue(lines[0].endsWith("Nút MODE nhấn"));
        assertTrue(lines[3].endsWith("Nút MODE nhấn") || lines[2].endsWith("Nút MODE nhấn"));
        assertTrue(lines[4], lines[4].endsWith("Nút MODE bấm 2 lần → Mở / tắt camera 360")
                || lines[3].endsWith("Nút MODE bấm 2 lần → Mở / tắt camera 360"));
    }

    @Test public void onlyResultsAreLoggedWhenNobodyWatches() throws Exception {
        android.net.Uri log = Config.logUri();
        int[] writes = {0};
        app.getContentResolver().registerContentObserver(log, false, new android.database.ContentObserver(new android.os.Handler()) {
            @Override public void onChange(boolean self) { writes[0]++; }
        });
        click("home"); click("mode"); idle(2000); flushLog(); idle(10); // để xe xử lý hết
        assertEquals("", Config.readLog(app).trim());
        assertEquals(0, writes[0]);
        Config.set(app, "mode", 2, "cam360");
        click("mode"); click("mode"); idle(2000); flushLog(); idle(10);
        assertTrue(Config.readLog(app), Config.readLog(app).trim().matches("\\S+ Nút MODE bấm 2 lần → Mở / tắt camera 360"));
        assertEquals("một lần bấm, một lần ghi", 1, writes[0]);
    }

    @Test public void missingAppIsLoggedNotCrashing() throws Exception {
        Config.set(app, "mode", 1, "app:com.gone/com.gone.Main");
        click("mode"); idle(2000); flushLog();
        String log = Config.readLog(app);
        assertTrue(log, log.trim().endsWith("Nút MODE bấm 1 lần → App đã gỡ (com.gone)"));
        assertEquals("App gán cho Nút MODE đã gỡ. Mở AutoKey chọn app khác.", ShadowToast.getTextOfLatestToast());
        click("home"); idle(2000);
        assertEquals(false, claims.get(claims.size() - 1));
    }

    @Test public void otherTroubleIsLoggedAndSaid() throws Exception {
        set("mode", 1, MAPS);
        Context broken = new android.content.ContextWrapper(app) {
            @Override public Context getApplicationContext() { return this; }
            public void startActivityAsUser(Intent i, android.os.UserHandle user) { throw new SecurityException("không cho mở"); }
        };
        assertTrue(KeyHook.claim(broken, "mode", 1)); flushLog();
        assertTrue(Config.readLog(app), Config.readLog(app).trim().endsWith("Không làm được  ·  máy báo java.lang.SecurityException: không cho mở"));
        assertTrue("màn hình chính chỉ hiện lời dễ hiểu", Config.lastResult(Config.readLog(app)).endsWith(" Không làm được"));
        assertEquals("Nút MODE bị lỗi, xem Nhật ký trong AutoKey.", ShadowToast.getTextOfLatestToast());
    }

    @Test public void messageThatCannotBeShownDoesNotCrash() {
        KeyHook.say(null, "không có app nào để báo");
        assertNull(ShadowToast.getLatestToast());
    }

    @Test public void messageIsShownToWhoeverSitsAtTheScreen() throws Exception {
        KeyHook.say(app, "thử");
        Object window = android.widget.Toast.class.getMethod("getWindowParams").invoke(ShadowToast.getLatestToast());
        int flags = android.view.WindowManager.LayoutParams.class.getField("privateFlags").getInt(window);
        assertEquals("PRIVATE_FLAG_SHOW_FOR_ALL_USERS", 0x10, flags & 0x10);
    }

    static final String TUBE = "app.tube";

    /** Cài app giả có hai icon, như YouTube ReVanced: icon 1 đang dùng, icon 2 để dành. */
    void installTwoIconApp() {
        org.robolectric.shadows.ShadowPackageManager pm = shadowOf(app.getPackageManager());
        for (String icon : new String[]{"Icon1", "Icon2"}) {
            android.content.pm.ActivityInfo a = new android.content.pm.ActivityInfo();
            a.packageName = TUBE;
            a.name = TUBE + "." + icon;
            a.nonLocalizedLabel = "Tube " + icon;
            a.exported = true;
            pm.addOrUpdateActivity(a);
            android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_MAIN);
            f.addCategory(Intent.CATEGORY_LAUNCHER);
            pm.addIntentFilterForActivity(new android.content.ComponentName(TUBE, a.name), f);
        }
        useIcon(1);
    }

    /** Đổi icon: bật cửa vào này, tắt cửa vào kia (0 = tắt hết). */
    void useIcon(int n) {
        for (int i = 1; i <= 2; i++)
            app.getPackageManager().setComponentEnabledSetting(new android.content.ComponentName(TUBE, TUBE + ".Icon" + i),
                    i == n ? android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                            : android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    android.content.pm.PackageManager.DONT_KILL_APP);
    }

    String openedByDoublePress() throws Exception {
        click("home"); click("home"); idle(2000); flushLog();
        Intent started = shadowOf(app).getNextStartedActivity();
        assertNull(shadowOf(app).getNextStartedActivity());
        return started == null ? null : started.getComponent().getShortClassName();
    }

    @Test public void changedIconStillOpensTheApp() throws Exception {
        installTwoIconApp();
        Config.set(app, "home", 2, "app:" + TUBE + "/" + TUBE + ".Icon1");
        assertEquals(".Icon1", openedByDoublePress());
        useIcon(2);
        assertEquals(".Icon2", openedByDoublePress());
        String log = Config.readLog(app);
        assertTrue(log, log.trim().contains("Nút GEELY bấm 2 lần → Mở Tube Icon2"));
        assertFalse(log, log.contains("App đã gỡ") || log.contains("lỗi"));
        useIcon(1); // đổi lại icon cũ
        assertEquals(".Icon1", openedByDoublePress());
    }

    @Test public void updatedAppWithoutTheOldEntryStillOpens() throws Exception {
        installTwoIconApp();
        Config.set(app, "home", 2, "app:" + TUBE + "/" + TUBE + ".OldMain"); // bản cũ có, bản mới bỏ
        assertEquals(".Icon1", openedByDoublePress());
        assertEquals("Mở Tube Icon1", Config.label(app, "app:" + TUBE + "/" + TUBE + ".OldMain"));
    }

    @Test public void savedIconIsKeptWhileItWorks() throws Exception {
        installTwoIconApp();
        app.getPackageManager().setComponentEnabledSetting(new android.content.ComponentName(TUBE, TUBE + ".Icon2"),
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, android.content.pm.PackageManager.DONT_KILL_APP);
        Config.set(app, "home", 2, "app:" + TUBE + "/" + TUBE + ".Icon2"); // app có hai icon cùng bật
        assertEquals(".Icon2", openedByDoublePress());
        assertEquals("Mở Tube Icon2", Config.label(app, "app:" + TUBE + "/" + TUBE + ".Icon2"));
        assertEquals("Mở Tube Icon1", Config.label(app, "app:" + TUBE + "/" + TUBE + ".Icon1"));
    }

    @Test public void appWithoutAnyIconLeftSaysSo() {
        installTwoIconApp();
        useIcon(0);
        assertEquals("App đã gỡ (" + TUBE + ")", Config.label(app, "app:" + TUBE + "/" + TUBE + ".Icon1"));
        assertEquals("App đã gỡ (hong)", Config.label(app, "app:hong"));
    }

    @Test public void lastLineIsSafeOnOddLogs() {
        assertEquals("", Config.lastLine("\n"));
        assertEquals("", Config.lastLine(""));
        assertEquals("b", Config.lastLine("a\nb\n"));
        assertEquals("", Config.lastResult("\n"));
        assertEquals("", Config.lastResult(""));
    }

    @Test public void rawLinesAreToldApartFromResults() {
        for (String raw : new String[]{"11:20:59 Nút MODE nhấn", "11:20:59 Nút MODE nhả", "11:20:59 Nút MODE (4)",
                "1 Nút GEELY nhả — để xe xử lý", "1 Nút GEELY (4) — để xe xử lý"})
            assertTrue(raw, Config.isRaw(raw));
        for (String result : new String[]{"1 Nút GEELY nhấn — để xe xử lý", "1 Nút MODE bấm 1 lần → Mở App (2)",
                "1 Nút MODE giữ lâu → không làm gì (như xe)", "1 Nút bài kế → YouTube ReVanced",
                "1 Nút bài kế → để xe xử lý (app khác nhấn)", "1 Không làm được  ·  máy báo java.lang.X: nhả rồi", ""})
            assertFalse(result, Config.isRaw(result));
        assertEquals("2 Nút MODE bấm 1 lần → Như xe",
                Config.lastResult("1 Nút MODE nhấn\n2 Nút MODE bấm 1 lần → Như xe\n3 Nút MODE nhả\n"));
    }

    @Test public void everyRhythmHasItsName() {
        List<String> names = new ArrayList<>();
        for (int ms : new int[]{100, 200, 299, 300, 399, 400, 450, 500, 700, 900}) names.add(Config.windowName(ms));
        assertEquals(Arrays.asList("Rất nhanh", "Rất nhanh", "Rất nhanh", "Nhanh", "Nhanh", "Vừa", "Vừa", "Chậm", "Rất chậm", "Rất chậm"), names);
        assertEquals(300, Config.window(app));
        Config.setWindow(app, 700);
        assertEquals(700, Config.window(app));
    }

    @Test public void logKeepsOnlyRecentLines() throws Exception {
        Config.set(app, "mode", 1, "cam360");
        for (int i = 0; i < 60; i++) click("mode");
        flushLog();
        assertEquals(40, Config.readLog(app).split("\n").length);
    }

    /** Phần giọng nói nghe xong thì gửi lệnh về đây. */
    private void said(String action) {
        app.sendBroadcast(KeyHook.command(app, "noi").putExtra("nghe", "thử").putExtra("viec", action));
        idle(3000);
    }

    @Test public void spokenOrdersPressTheCarsOwnButtons() {
        KeyHook.init(app);
        idle(3000);
        said(Config.SAY_NEXT); said(Config.SAY_PREVIOUS); said(Config.GO_HOME);
        assertEquals(Arrays.asList("ke:1", "ke:2", "truoc:1", "truoc:2", "home:1"), Calls.LOG);
        Calls.LOG.clear();
        said(Config.SAY_LOUDER);
        assertEquals(Arrays.asList("to:1", "to:2", "to:1", "to:2", "to:1", "to:2"), Calls.LOG);
        Calls.LOG.clear();
        said(Config.SAY_QUIETER);
        assertEquals(6, java.util.Collections.frequency(Calls.LOG, "nho:1") * 2);
        Calls.LOG.clear();
        said(Config.SAY_PAUSE); // không có gì đang phát: bấm là thành bật nhạc
        assertTrue(Calls.LOG.isEmpty());
        said(Config.SAY_PLAY);
        assertEquals(Arrays.asList("phat:1", "phat:2"), Calls.LOG);
    }

    @Test public void spokenCameraOrdersLookFirst() {
        KeyHook.init(app);
        idle(3000);
        try {
            said(Config.SAY_CAMERA_OFF);
            assertTrue("đang tắt sẵn", Calls.LOG.isEmpty());
            said(Config.SAY_CAMERA_ON);
            assertEquals(Arrays.asList("avm"), Calls.LOG);
            com.flyme.auto.keyserver.manager.AVMManager.shown = true; Calls.LOG.clear();
            said(Config.SAY_CAMERA_ON);
            assertTrue("đang mở sẵn", Calls.LOG.isEmpty());
            Calls.canStart = false;
            said(Config.SAY_CAMERA_OFF);
            assertTrue("đang lùi", Calls.LOG.isEmpty());
            Calls.canStart = true;
            said(Config.SAY_CAMERA_OFF);
            assertEquals(Arrays.asList("avm"), Calls.LOG);
        } finally {
            com.flyme.auto.keyserver.manager.AVMManager.shown = false;
            Calls.canStart = true;
        }
    }

    @Test public void spokenAppOpensUnlessReversing() {
        KeyHook.init(app);
        idle(3000);
        Calls.canStart = false;
        said(MAPS);
        assertNull(shadowOf(app).getNextStartedActivity());
        Calls.canStart = true;
        said(MAPS);
        assertEquals("com.example.maps", shadowOf(app).getNextStartedActivity().getComponent().getPackageName());
        said(null); // nghe mà không hiểu
        assertNull(shadowOf(app).getNextStartedActivity());
        assertTrue(Calls.LOG.isEmpty());
    }

    final List<String> started = new ArrayList<>();
    /** Nhấn hay nhả nút trò chuyện, ghi lại dịch vụ được gọi. */
    void talkEvent(int state) {
        KeyHook.claim(new android.content.ContextWrapper(app) {
            @Override public Context getApplicationContext() { return this; }
            public android.content.ComponentName startServiceAsUser(Intent i, android.os.UserHandle user) {
                started.add(i.getAction() + " " + i.getComponent().getClassName() + " u" + user.hashCode());
                return null;
            }
        }, "voice", state);
        idle(0);
    }
    static final List<String> LISTENS = Arrays.asList("nghe vn.cockpit.keyhook.VoiceService u0");

    /** Chưa tải bộ nghe thì cũng giao việc: bên đó tự tải, không bắt ai vào cài đặt. */
    @Test public void listenButtonNeverSendsAnyoneToTheSettings() {
        set("voice", 1, Config.LISTEN);
        ShadowToast.reset();
        talkEvent(1);
        assertEquals(LISTENS, started);
        talkEvent(2); idle(1000);
        assertNull(ShadowToast.getLatestToast());
        assertTrue(Calls.LOG.isEmpty());
    }

    /** Nút trò chuyện đã thành ra lệnh giọng nói mà điện thoại đang nối CarPlay: giữ nút vẫn gọi trợ lý của điện thoại. */
    @Test public void heldTalkButtonStillCallsThePhoneAssistant() {
        set("voice", 1, Config.LISTEN);
        android.provider.Settings.Global.putInt(app.getContentResolver(), "connect_brand", 3);
        talkEvent(1); idle(699);
        assertTrue("còn chờ xem bấm hay giữ", started.isEmpty() && Calls.LOG.isEmpty());
        idle(1); talkEvent(2); idle(2000);
        assertEquals(Arrays.asList("voice:giu"), Calls.LOG);
        assertTrue(started.isEmpty());
        talkEvent(1); idle(80); talkEvent(2);
        assertEquals("bấm thì vẫn là ra lệnh", LISTENS, started);
        set("voice", Config.HOLD, "cam360");
        Calls.LOG.clear(); started.clear(); idle(2000);
        talkEvent(1); idle(700); talkEvent(2); idle(2000);
        assertEquals("ô giữ có gán việc khác thì làm việc đó", Arrays.asList("avm"), Calls.LOG);
        Calls.LOG.clear();
        set("voice", Config.HOLD, Config.NONE); android.provider.Settings.Global.putInt(app.getContentResolver(), "connect_brand", 0);
        talkEvent(1);
        assertEquals("không nối điện thoại thì vừa nhấn là nghe", LISTENS, started);
        idle(2000); talkEvent(2); idle(2000);
        assertEquals(LISTENS, started);
        assertTrue(Calls.LOG.isEmpty());
    }

    private String talk(int n) { return android.provider.Settings.Global.getString(app.getContentResolver(), "autokey_voice_" + (n == Config.HOLD ? "giu" : n)); }

    @Test public void talkButtonIsGivenOnlyWhenNobodyHasTouchedIt() {
        assertNull(Config.howToTalk(app));
        Config.giveTalkButton(app);
        assertEquals("Bấm nút trò chuyện", Config.howToTalk(app));
        for (int n : Config.SLOTS) assertEquals(n == 1 ? Config.LISTEN : null, talk(n));
        for (int touched : Config.SLOTS) for (String kept : new String[]{Config.DEFAULT, Config.NONE, "cam360", MAPS}) {
            for (int n : Config.SLOTS) Config.set(app, Config.VOICE, n, null);
            Config.set(app, Config.VOICE, touched, kept);
            Config.giveTalkButton(app);
            for (int n : Config.SLOTS) assertEquals(n == touched ? kept : null, talk(n));
        }
        Config.set(app, Config.VOICE, 2, Config.LISTEN);
        assertEquals("Bấm nút trò chuyện 2 lần", Config.howToTalk(app));
        for (int n : Config.SLOTS) Config.set(app, Config.VOICE, n, null);
        Config.set(app, Config.MODE, Config.HOLD, Config.LISTEN); // đã có nút khác gọi được
        Config.giveTalkButton(app);
        assertNull(talk(1));
        assertEquals("Giữ nút MODE", Config.howToTalk(app));
    }

    /** Bấm y như lúc gọi ra câu hỏi thì mới là gật: gán "MODE 2 lần" mà thẻ chỉ ghi "Bấm nút" thì người ta bấm một cái, không ăn. */
    @Test public void theCardSaysExactlyHowToAgree() {
        assertEquals("Chạm vào đây, hay nói “đồng ý”", VoiceService.how(null, true, ""));
        assertEquals("Chạm vào đây để đồng ý", VoiceService.how(null, false, ""));
        Config.set(app, Config.VOICE, 1, Config.LISTEN);
        assertEquals("vừa bấm một cái xong thì khỏi nói nút nào", "Bấm nút, hay nói “đồng ý”", VoiceService.how(Config.howToTalk(app), true, ""));
        assertEquals("Bấm nút để đồng ý", VoiceService.how(Config.howToTalk(app), false, ""));
        assertEquals("máy tự nhắc thì phải nói", "Bấm nút trò chuyện hay nói “đồng ý” là đóng", VoiceService.how(Config.howToTalk(app), true, " là đóng"));
        assertEquals("Bấm nút trò chuyện là đóng", VoiceService.how(Config.howToTalk(app), false, " là đóng"));
        assertEquals("Chạm vào đây hay nói “đồng ý” là đóng", VoiceService.how(null, true, " là đóng"));
        Config.set(app, Config.VOICE, 1, null);
        Config.set(app, Config.MODE, 3, Config.LISTEN);
        assertEquals("Bấm nút MODE 3 lần, hay nói “đồng ý”", VoiceService.how(Config.howToTalk(app), true, ""));
        Config.set(app, Config.MODE, 3, null);
        Config.set(app, Config.HOME, Config.HOLD, Config.LISTEN);
        assertEquals("Giữ nút GEELY, hay nói “đồng ý”", VoiceService.how(Config.howToTalk(app), true, ""));
    }

    @Test public void keyProcessAnswersPing() {
        idle(35_000);
        long now = android.os.SystemClock.elapsedRealtime();
        assertFalse(KeyHook.init(app));
        idle(3_000);
        final int[] code = {0};
        final String[] data = {null};
        app.sendOrderedBroadcast(new Intent(KeyHook.COMMAND).setPackage(app.getPackageName()).putExtra("cmd", "ping"),
                null, new BroadcastReceiver() {
                    @Override public void onReceive(Context c, Intent i) { code[0] = getResultCode(); data[0] = getResultData(); }
                }, null, 0, null, null);
        idle(10);
        assertEquals(1, code[0]);
        assertEquals("" + now, data[0]); // chạy từ lúc nào
    }

    @Test public void settingsProcessDoesNotStartKeys() {
        ShadowApplication.setProcessName("com.flyme.auto.keyserver:autokey");
        assertTrue(KeyHook.init(app));
    }

    static final List<String> SCREEN_STARTED = new ArrayList<>();

    /** Màn hình thật, chỉ ghi lại lệnh khởi động dịch vụ (hàm ẩn của Android nên không ghi @Override được). */
    public static class Probe extends SettingsActivity {
        public android.content.ComponentName startServiceAsUser(Intent i, android.os.UserHandle user) {
            SCREEN_STARTED.add(i.getAction() + " " + i.getComponent().getClassName() + " u" + user.hashCode());
            return null;
        }

        @Override boolean canListen() { return true; } // máy thử không có thư viện nghe giọng
    }

    /** Mở màn hình, chờ luồng phụ đọc xong cho tới khi thấy chữ cần tìm. */
    SettingsActivity open(String waitFor) {
        SCREEN_STARTED.clear();
        SettingsActivity a = org.robolectric.Robolectric.buildActivity(Probe.class).setup().get();
        waitFor(a.getWindow().getDecorView(), waitFor);
        return a;
    }

    void waitFor(android.view.View root, String text) {
        for (int i = 0; i < 200 && !texts(root).contains(text); i++) {
            try { Thread.sleep(20); } catch (InterruptedException e) { throw new AssertionError(e); }
            idle(20);
        }
        assertTrue(texts(root).toString(), texts(root).contains(text));
    }

    static android.view.View find(android.view.View v, String text) {
        if (v.getVisibility() != android.view.View.VISIBLE) return null;
        if (v instanceof android.widget.TextView && ((android.widget.TextView) v).getText().toString().equals(text)) return v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                android.view.View f = find(g.getChildAt(i), text);
                if (f != null) return f;
            }
        }
        return null;
    }

    /** Bấm vào chữ: chạy việc của ô bấm được gần nhất bao quanh nó. */
    static void tap(android.view.View root, String text) {
        android.view.View v = find(root, text);
        assertTrue("không thấy " + text + " trong " + texts(root), v != null);
        while (!v.hasOnClickListeners()) v = (android.view.View) v.getParent();
        v.performClick();
    }

    static android.view.View dialog() {
        return org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView();
    }

    @Test public void screenOpensAndShowsSlots() {
        Config.set(app, "mode", 2, "cam360");
        List<String> shown = texts(open("Mở / tắt camera 360").getWindow().getDecorView());
        assertEquals(shown.toString(), 1, java.util.Collections.frequency(shown, "Đổi nguồn nhạc"));
        assertEquals(shown.toString(), 1, java.util.Collections.frequency(shown, "Về màn hình chính"));
        assertEquals(shown.toString(), 2, java.util.Collections.frequency(shown, "Bấm 1 lần  ·  như xe"));
        assertEquals(shown.toString(), 5, java.util.Collections.frequency(shown, "Chưa gán"));
        assertEquals(shown.toString(), 2, java.util.Collections.frequency(shown, "Giữ nút"));
        assertEquals(shown.toString(), 1, java.util.Collections.frequency(shown, "Không mở gì"));
        assertTrue(shown.toString(), shown.contains("Cài đặt"));
        assertFalse("chưa có bản mới thì không hiện", shown.contains("Có bản mới"));
    }

    @Test public void removedAppStandsOut() {
        set("mode", 1, "app:com.gone/com.gone.Main"); set("home", 2, "cam360");
        android.view.View root = open("App đã gỡ (com.gone)").getWindow().getDecorView();
        int gone = ((android.widget.TextView) find(root, "App đã gỡ (com.gone)")).getCurrentTextColor();
        int fine = ((android.widget.TextView) find(root, "Mở / tắt camera 360")).getCurrentTextColor();
        assertNotEquals(fine, gone);
    }

    @Test public void screenWakesTheKeyPartWhenItIsNotRunning() {
        SettingsActivity a = open("●  Đang khởi động…");
        List<String> once = Arrays.asList("com.geely.action.BOOT_KET_SERVICE_APP com.flyme.auto.keyserver.service.AutoKeyService u0");
        assertEquals(once, SCREEN_STARTED);
        idle(15_000); // không dậy nổi thì mới bảo khởi động lại, và không gọi thêm lần nào
        assertTrue(texts(a.getWindow().getDecorView()).contains("●  Chưa chạy, khởi động lại đầu máy"));
        assertEquals(once, SCREEN_STARTED);
        assertFalse(KeyHook.init(app)); // phần phím chạy rồi
        idle(3_000);
        assertTrue(texts(a.getWindow().getDecorView()).toString().matches("(?s).*●  Đang chạy từ \\d\\d:\\d\\d,.*"));
    }

    @Test public void statusSaysSinceWhenItRuns() {
        assertFalse(KeyHook.init(app));
        long now = System.currentTimeMillis();
        long ago = 5 * 3600_000L + now % 60_000 - 30_000; // giữa phút, khỏi lệch khi test chạy qua phút mới
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(ago));
        open("●  Đang chạy từ " + new java.text.SimpleDateFormat("HH:mm").format(new java.util.Date(now - ago)));
    }

    @Test public void statusSaysTheDayAfterALongSleep() { // xe ngủ chứ không tắt hẳn
        assertFalse(KeyHook.init(app));
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofHours(77));
        String day = new java.text.SimpleDateFormat("dd/MM").format(new java.util.Date(System.currentTimeMillis() - 77 * 3600_000L));
        open("●  Đang chạy từ " + day);
    }

    @Test public void startIsLoggedButIsNotAResult() throws Exception {
        assertEquals("Bắt đầu chạy bản 7, 0 giây sau khi bật máy", Config.started(7, 999));
        assertEquals("Bắt đầu chạy bản 7, 35 giây sau khi bật máy", Config.started(7, 35_400));
        assertEquals("Bắt đầu chạy bản 7, 119 giây sau khi bật máy", Config.started(7, 119_999));
        assertEquals("Bắt đầu chạy bản 7, 2 phút sau khi bật máy", Config.started(7, 120_000));
        assertFalse(KeyHook.init(app));
        flushLog();
        String log = Config.readLog(app);
        assertTrue(log, log.trim().matches("\\d\\d:\\d\\d:\\d\\d Bắt đầu chạy bản \\d+, \\d+ (giây|phút) sau khi bật máy"));
        assertTrue(Config.isRaw(log.trim()));
        open("Bấm thử nút trên vô lăng để kiểm tra"); // lời nhắc vẫn còn, không bị dòng này che
        Config.set(app, "mode", 1, "cam360");
        click("mode"); flushLog();
        KeyHook.init(app); flushLog(); // sập rồi tự chạy lại: vẫn hiện lần bấm gần nhất
        String last = Config.lastResult(Config.readLog(app));
        assertTrue(last, last.endsWith("Nút MODE bấm 1 lần → Mở / tắt camera 360"));
    }

    @Test public void bootWakesTheKeyPart() { receiverWakes(Intent.ACTION_BOOT_COMPLETED); }

    @Test public void updateWakesTheKeyPart() { receiverWakes(Intent.ACTION_MY_PACKAGE_REPLACED); }

    void receiverWakes(String action) {
        SCREEN_STARTED.clear();
        Context c = new android.content.ContextWrapper(app) {
            public android.content.ComponentName startServiceAsUser(Intent i, android.os.UserHandle user) {
                SCREEN_STARTED.add(i.getAction() + " " + i.getComponent().flattenToString() + " u" + user.hashCode());
                return null;
            }
        };
        new WakeReceiver().onReceive(c, new Intent(action));
        assertEquals(Arrays.asList("com.geely.action.BOOT_KET_SERVICE_APP " + app.getPackageName()
                + "/com.flyme.auto.keyserver.service.AutoKeyService u0"), SCREEN_STARTED);
    }

    @Test public void wakingThatFailsDoesNotCrash() {
        new WakeReceiver().onReceive(new android.content.ContextWrapper(app) {
            public android.content.ComponentName startServiceAsUser(Intent i, android.os.UserHandle user) {
                throw new SecurityException("không cho");
            }
        }, new Intent(Intent.ACTION_BOOT_COMPLETED));
    }

    @Test public void screenLeavesARunningKeyPartAlone() {
        assertFalse(KeyHook.init(app));
        SettingsActivity a = open("Cài đặt");
        idle(20_000);
        assertTrue(texts(a.getWindow().getDecorView()).toString().matches("(?s).*●  Đang chạy từ \\d\\d:\\d\\d,.*"));
        assertTrue(SCREEN_STARTED.isEmpty());
    }

    @Test public void choicesSayWhatTheButtonDoes() throws Exception {
        android.view.View root = open("Đổi nguồn nhạc").getWindow().getDecorView();
        tap(root, "Đổi nguồn nhạc");
        List<String> mode = texts(dialog());
        assertEquals(Arrays.asList("Nút MODE  ·  bấm 1 lần", "Về app trước", "", "Mở / tắt camera 360", "", "Ra lệnh giọng nói", "",
                "Về màn hình chính", "", "Đổi nguồn nhạc (như xe)", "✓", "Không làm gì", ""), mode.subList(0, 13));
        tap(dialog(), "Mở / tắt camera 360");
        assertEquals("cam360", Config.get(app, "mode", 1));
        waitFor(root, "Mở / tắt camera 360");

        tap(root, "Về màn hình chính"); // thẻ GEELY bấm 1 lần
        List<String> geely = texts(dialog());
        assertTrue(geely.toString(), geely.containsAll(Arrays.asList("Về màn hình chính (như xe)", "Về app trước")));
        assertFalse(geely.toString(), geely.contains("Về màn hình chính"));

        tap(root, "Chưa gán"); // thẻ GEELY bấm 2 lần
        List<String> twice = texts(dialog());
        assertTrue(twice.toString(), twice.contains("Không gán") && !twice.contains("Không làm gì"));
        assertFalse(twice.toString(), twice.toString().contains("như xe")); // xe không có việc riêng cho bấm 2 lần
        tap(dialog(), "Về màn hình chính");
        assertEquals("mac_dinh", Config.get(app, "home", 2));
        for (int i = 0; i < 100 && java.util.Collections.frequency(texts(root), "Về màn hình chính") < 2; i++) { Thread.sleep(20); idle(20); }
        assertEquals(2, java.util.Collections.frequency(texts(root), "Về màn hình chính"));
    }

    @Test public void oldGoHomeSettingOnGeelyShowsAsTheCarsOwnJob() {
        Config.set(app, "home", 1, "man_hinh_chinh");
        android.view.View root = open("Về màn hình chính").getWindow().getDecorView();
        tap(root, "Về màn hình chính");
        assertEquals(1, java.util.Collections.frequency(texts(dialog()), "✓"));
    }

    /** Lưới chọn app trong hộp đang mở. */
    static android.widget.GridView grid(android.view.View v) {
        if (v instanceof android.widget.GridView) return (android.widget.GridView) v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                android.widget.GridView found = grid(g.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Các app trong lưới. App đang gán (có nền màu) thì có dấu * ở cuối. */
    static List<String> cells() {
        android.widget.GridView grid = grid(dialog());
        List<String> out = new ArrayList<>();
        for (int i = 0; i < grid.getCount(); i++) {
            android.widget.TextView cell = (android.widget.TextView) grid.getAdapter().getView(i, null, grid);
            out.add(cell.getText() + (cell.getBackground() == null ? "" : "*"));
        }
        return out;
    }

    void installLauncherApp(String name, String label) {
        android.content.pm.ActivityInfo a = install(name + "/" + name + ".Main");
        a.nonLocalizedLabel = label;
        shadowOf(app.getPackageManager()).addOrUpdateActivity(a);
        android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_MAIN);
        f.addCategory(Intent.CATEGORY_LAUNCHER);
        shadowOf(app.getPackageManager()).addIntentFilterForActivity(new android.content.ComponentName(name, a.name), f);
    }

    @Test public void appIsAssignedWithTwoTaps() throws Exception {
        installLauncherApp("ban.do", "Bản đồ"); installLauncherApp("am.nhac", "Âm nhạc"); installLauncherApp("zalo", "Zalo");
        SettingsActivity a = open("Chưa gán");
        a.onWindowFocusChanged(true); // màn hình hiện ra là đọc sẵn danh sách app
        for (int i = 0; i < 200 && ((List<?>) field(a, "apps")).isEmpty(); i++) { Thread.sleep(20); idle(20); }
        android.view.View root = a.getWindow().getDecorView();
        tap(root, "Chưa gán"); // GEELY bấm 2 lần
        assertEquals(Arrays.asList("Âm nhạc", "Bản đồ", "Zalo"), cells());
        assertFalse(texts(dialog()).toString(), texts(dialog()).contains("Đang đọc danh sách ứng dụng…"));
        grid(dialog()).performItemClick(null, 1, 1);
        assertEquals("app:ban.do/ban.do.Main", Config.get(app, "home", 2));
        assertFalse(org.robolectric.shadows.ShadowDialog.getLatestDialog().isShowing());
        waitFor(root, "Mở Bản đồ");
        tap(root, "Mở Bản đồ"); // mở lại thì thấy app đang gán
        assertEquals(Arrays.asList("Âm nhạc", "Bản đồ*", "Zalo"), cells());
        assertFalse(texts(dialog()).contains("✓"));
        tap(dialog(), "Không gán");
        assertEquals("khong", Config.get(app, "home", 2));
        tap(root, "Giữ nút");
        assertEquals("ô khác thì không tô", Arrays.asList("Âm nhạc", "Bản đồ", "Zalo"), cells());
    }

    static Object field(Object of, String name) throws Exception {
        java.lang.reflect.Field f = SettingsActivity.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(of);
    }

    /** Ngón tay chạm vào giữa một chữ trên cửa sổ này. */
    void touch(android.view.Window.Callback window, android.view.View root, String text) {
        android.view.View v = find(root, text);
        assertNotNull("không thấy " + text + " trong " + texts(root), v);
        int[] at = new int[2];
        v.getLocationInWindow(at);
        long now = android.os.SystemClock.uptimeMillis();
        for (int action : new int[]{android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP}) {
            window.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now + 40, action,
                    at[0] + v.getWidth() / 2f, at[1] + v.getHeight() / 2f, 0));
        }
        idle(0);
    }

    static android.app.Dialog box() { return org.robolectric.shadows.ShadowDialog.getLatestDialog(); }

    @Test public void secondTapOfADoubleTapIsIgnored() {
        SettingsActivity a = open("Chưa gán");
        android.view.View root = a.getWindow().getDecorView();
        idle(500);
        touch(a, root, "Chưa gán");
        android.app.Dialog first = box();
        assertTrue(first.isShowing());
        touch(a, root, "Chưa gán"); // hộp chưa kịp hiện: rơi trúng ô cũ
        idle(1000);
        touch(a, root, "Chưa gán"); // máy chậm, lâu rồi mà hộp vẫn chưa hiện
        assertSame("không mở chồng hai hộp", first, box());
        tap(dialog(), "Đóng"); idle(1000);

        touch(a, root, "Chưa gán");
        touch(box(), dialog(), "Về app trước"); // hộp hiện rồi: rơi trúng một việc
        assertEquals("khong", Config.get(app, "home", 2));
        assertTrue(box().isShowing());
        idle(400);
        touch(box(), dialog(), "Về app trước");
        assertEquals(PREV, Config.get(app, "home", 2));
        android.app.Dialog closed = box();
        assertFalse(closed.isShowing());
        touch(a, root, "Đổi nguồn nhạc"); // hộp vừa đóng: rơi trúng ô nằm dưới nó
        assertSame(closed, box());
        idle(400);
        touch(a, root, "Đổi nguồn nhạc");
        assertNotSame(closed, box());
        tap(dialog(), "Đóng"); idle(400);

        touch(a, root, "Cài đặt"); idle(400);
        touch(box(), dialog(), "Cập nhật");
        touch(box(), dialog(), "Cập nhật"); // cái thứ hai rơi trúng lại mục đó: không sao
        touch(box(), dialog(), "Tự tải bản mới");
        assertFalse("chạm bên trái rồi chạm liền bên phải là cố ý, không được bỏ qua", Config.autoUpdate(app));
        touch(box(), dialog(), "Tự tải bản mới");
        assertFalse("chạm đúp nút gạt thì chỉ gạt một lần", Config.autoUpdate(app));
        idle(400);
        touch(box(), dialog(), "Tự tải bản mới");
        assertTrue(Config.autoUpdate(app));

        Config.setGeminiState(app, Config.GEMINI_ON);
        touch(box(), dialog(), "Gemini"); idle(400);
        touch(box(), dialog(), "Tên, vai, văn phong");
        touch(box(), dialog(), "Lịch sự"); // trang vừa đổi ngay dưới ngón tay
        assertFalse(find(dialog(), "Lịch sự").isSelected());
        idle(400);
        touch(box(), dialog(), "Lịch sự");
        assertTrue(find(dialog(), "Lịch sự").isSelected());
    }

    @Test public void tappingBeforeTheAppsAreReadStillWorks() throws Exception {
        installLauncherApp("ban.do", "Bản đồ");
        SettingsActivity a = open("Chưa gán");
        tap(a.getWindow().getDecorView(), "Chưa gán");
        assertTrue(texts(dialog()).toString(), texts(dialog()).contains("Đang đọc danh sách ứng dụng…"));
        a.onWindowFocusChanged(true);
        for (int i = 0; i < 200 && grid(dialog()).getCount() == 0; i++) { Thread.sleep(20); idle(20); }
        assertEquals(Arrays.asList("Bản đồ"), cells());
        assertFalse(texts(dialog()).contains("Đang đọc danh sách ứng dụng…"));
    }

    /** Nút gạt của dòng này: "Đang bật", "Đang tắt", hay chữ thay cho nút gạt. */
    static String state(String name) {
        android.view.ViewGroup row = row(name);
        android.view.View knob = row.getChildAt(2);
        return knob.getVisibility() == android.view.View.VISIBLE ? knob.getContentDescription().toString() : texts(row).get(2);
    }

    static android.view.ViewGroup row(String name) {
        android.view.View v = find(dialog(), name);
        assertNotNull("không thấy " + name + " trong " + texts(dialog()), v);
        while (!v.hasOnClickListeners()) v = (android.view.View) v.getParent();
        return (android.view.ViewGroup) v;
    }

    /** Mở Cài đặt, chọn một mục. */
    void settings(String section) {
        tap(open("Cài đặt").getWindow().getDecorView(), "Cài đặt");
        if (section != null) tap(dialog(), section);
    }

    /** Cột bên trái: lúc nào cũng đủ bảy mục, mục nào có chuyện để nói thì ghi dưới tên. */
    static List<String> sections(String voice, String gemini, String rhythm, String update) {
        return Arrays.asList("Cài đặt", "Giọng nói", voice, "Gemini", gemini, "Kính, lời chào", "Nhịp bấm", rhythm, "Cập nhật", update, "Nhật ký", "Thông tin");
    }

    @Test public void settingsHoldTheRareThingsOnOneScreen() throws Exception {
        settings(null);
        List<String> left = sections("Chưa tải", "Đang tắt", "Nhanh", "Bản " + Config.version(app));
        assertEquals(left, texts(dialog()).subList(0, left.size()));
        assertEquals("mở ra là thấy mục đầu", "Chưa tải giọng nói", texts(dialog()).get(left.size()));
        android.app.Dialog box = box();
        android.view.View frame = find(dialog(), "Cài đặt");
        tap(dialog(), "Kính, lời chào");
        List<String> all = texts(dialog());
        assertEquals(Arrays.asList("Nhắc khi quên đóng kính", "Hỏi lại trước khi mở, đóng kính", "Chào lúc lên xe", "Đóng"),
                Arrays.asList(all.get(left.size()), all.get(left.size() + 2), all.get(left.size() + 4), all.get(all.size() - 1)));
        assertEquals("Đang bật Đang bật Đang tắt", state("Nhắc khi quên đóng kính") + " " + state("Hỏi lại trước khi mở, đóng kính") + " " + state("Chào lúc lên xe"));
        android.view.View row = row("Nhắc khi quên đóng kính");
        tap(dialog(), "Nhắc khi quên đóng kính");
        assertFalse(Config.reminds(app));
        tap(dialog(), "Chào lúc lên xe");
        assertTrue(Config.greets(app));
        tap(dialog(), "Hỏi lại trước khi mở, đóng kính");
        assertEquals("nút gạt phải đổi theo ngay", "Đang tắt Đang tắt Đang bật", state("Nhắc khi quên đóng kính") + " " + state("Hỏi lại trước khi mở, đóng kính") + " " + state("Chào lúc lên xe"));
        assertFalse(Config.asksGlass(app));
        assertSame("gạt một nút thì không dựng lại trang", row, row("Nhắc khi quên đóng kính"));
        idle(400);
        tap(dialog(), "Hỏi lại trước khi mở, đóng kính");
        assertTrue(Config.asksGlass(app));
        tap(dialog(), "Nhắc khi quên đóng kính"); tap(dialog(), "Chào lúc lên xe");
        assertTrue(Config.reminds(app) && !Config.greets(app));
        for (String section : new String[]{"Nhật ký", "Thông tin", "Giọng nói"}) tap(dialog(), section);
        assertSame("đổi mục thì vẫn hộp đó", box, box());
        assertSame("...và khung đứng yên", frame, find(dialog(), "Cài đặt"));
    }

    /** Hiệu ứng đang bật như trên xe: trang cũ mờ đi rồi biến mất, chạm liền mấy mục thì ra đúng mục sau cùng. */
    @Test public void sectionsSlideAndLeaveNothingBehind() throws Exception {
        settings(null);
        android.animation.ValueAnimator.class.getMethod("setDurationScale", float.class).invoke(null, 1f);
        tap(dialog(), "Nhật ký"); tap(dialog(), "Nhịp bấm"); tap(dialog(), "Thông tin");
        idle(1000);
        List<String> all = texts(dialog());
        assertFalse(all.toString(), all.contains("Chưa có gì.") || all.contains("Nhịp bấm 2–3 lần") || all.contains("Chưa tải giọng nói"));
        android.view.View v = find(dialog(), "Nhóm Zalo");
        assertNotNull(all.toString(), v);
        for (; v != dialog(); v = (android.view.View) v.getParent()) assertEquals("trang mới phải hiện rõ hẳn, đúng chỗ", "1.0 0.0 0.0", v.getAlpha() + " " + v.getTranslationX() + " " + v.getTranslationY());
        tap(dialog(), "Kính, lời chào"); idle(1000);
        tap(dialog(), "Chào lúc lên xe"); idle(1000);
        assertEquals("Đang bật", state("Chào lúc lên xe"));
    }

    /** Có Gemini thì lên xe là chào, người ta khỏi phải đi bật. Tắt rồi thì thôi. */
    @Test public void greetingComesWithGemini() {
        assertFalse(Config.greets(app));
        Config.setGeminiState(app, Config.GEMINI_ON);
        assertTrue(Config.greets(app));
        Config.setGreets(app, false);
        assertFalse(Config.greets(app));
        Config.setGeminiState(app, ""); Config.setGreets(app, true);
        assertTrue("không có Gemini vẫn chào được bằng câu đọc sẵn", Config.greets(app));
    }

    /** Xe không báo lúc tắt máy thì phải nói, kẻo người ta trông vào đó mà bỏ quên kính. */
    @Test public void aCarThatNeverTellsWhenItParksSaysSo() {
        Config.setTellsParked(app, false);
        settings("Kính, lời chào");
        assertEquals("Xe không báo", state("Nhắc khi quên đóng kính"));
        ShadowToast.reset();
        tap(dialog(), "Nhắc khi quên đóng kính");
        assertEquals("Xe này không cho app biết lúc tắt máy, nên chưa nhắc được", ShadowToast.getTextOfLatestToast());
        assertEquals("Xe không báo", state("Nhắc khi quên đóng kính"));
        assertTrue("không bật tắt gì", Config.reminds(app));
        Config.setTellsParked(app, true);
    }

    @Test public void aboutBoxNamesTheOwnersAndTheirGroup() {
        settings("Thông tin");
        List<String> all = texts(dialog());
        assertEquals(Arrays.asList("Chủ sở hữu và phát triển", "Tống Thanh Tâm + Lê Trung Lực",
                "Nhóm Zalo", "Hội chủ xe Coolray Geely Culy hội", "Phiên bản", "" + Config.version(app),
                "Phần nghe giọng nói", "sherpa-onnx (Apache 2.0)  ·  mô hình Zipformer-30M-RNNT-6000h của hynt (CC BY-NC-ND 4.0)",
                "Giọng đọc", "Piper vais1000 (CC BY 4.0)  ·  espeak-ng (GPL 3.0)", "Đóng"), all.subList(all.indexOf("Thông tin") + 1, all.size()));
    }

    private static List<android.widget.EditText> fields(android.view.View v) {
        List<android.widget.EditText> all = new java.util.ArrayList<>();
        if (v instanceof android.widget.EditText) all.add((android.widget.EditText) v);
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) all.addAll(fields(((android.view.ViewGroup) v).getChildAt(i)));
        return all;
    }

    @Test public void backGoesUpOneScreenAndClosesOnlyFromTheFirst() {
        Config.setGeminiState(app, Config.GEMINI_ON);
        android.view.View root = open("Cài đặt").getWindow().getDecorView();
        tap(root, "Cài đặt");
        android.app.Dialog box = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertFalse("màn đầu thì không có đường lùi", texts(dialog()).contains("‹"));
        tap(dialog(), "Gemini"); tap(dialog(), "Tên, vai, văn phong");
        List<String> all = texts(dialog());
        assertEquals("Tên, vai, văn phong", all.get(all.indexOf("‹") + 1));
        tap(dialog(), "‹");
        assertTrue(texts(dialog()).toString(), texts(dialog()).contains("●  Đang bật") && !texts(dialog()).contains("‹"));
        tap(dialog(), "Tên, vai, văn phong"); box.onBackPressed(); // phím quay lại cũng vậy
        assertTrue(texts(dialog()).toString(), texts(dialog()).contains("●  Đang bật") && !texts(dialog()).contains("‹"));
        tap(dialog(), "Tên, vai, văn phong"); tap(dialog(), "Gemini"); // chạm lại mục đang chọn cũng là về đầu mục
        assertTrue(texts(dialog()).toString(), texts(dialog()).contains("●  Đang bật") && !texts(dialog()).contains("‹"));
        for (String[] page : new String[][]{{"Nhịp bấm", "Nhịp bấm 2–3 lần"}, {"Nhật ký", "Bấm nút trên vô lăng là hiện thêm ngay ở đây."}, {"Thông tin", "Nhóm Zalo"}, {"Cập nhật", "Tự tải bản mới"}}) {
            tap(dialog(), page[0]);
            assertTrue(texts(dialog()).toString(), texts(dialog()).contains(page[1]));
            box.onBackPressed(); // mục nào cũng nằm ngay trên màn đầu: lùi là đóng
            assertFalse(page[0], box.isShowing());
            tap(root, "Cài đặt");
            box = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        }
        tap(dialog(), "Gemini"); tap(dialog(), "Tên, vai, văn phong");
        List<android.widget.EditText> fields = fields(dialog());
        assertEquals(2, fields.size());
        for (android.widget.EditText f : fields) assertFalse("chạm vào chữ tiếng Việt thì bung bảng sửa chính tả tiếng Anh", f.isSuggestionsEnabled());
        box.onBackPressed();
        assertTrue(box.isShowing());
        assertEquals("chỉ một hộp, không chồng lên nhau", box, org.robolectric.shadows.ShadowDialog.getLatestDialog());
        box.onBackPressed();
        assertFalse(box.isShowing());
    }

    /** Chưa bật thì chỉ cách lấy mã khóa, bật rồi thì để chỉnh. Đang mở mà trạng thái đổi thì trang đổi theo. */
    @Test public void geminiPageFollowsItsState() {
        SettingsActivity a = open("Cài đặt");
        tap(a.getWindow().getDecorView(), "Cài đặt"); tap(dialog(), "Gemini");
        gemini(false, "Nói sao xe cũng hiểu, và trò chuyện được");
        assertTrue("người chưa bật phải biết là không bật cũng xài được", texts(dialog()).toString().contains("Không bật thì vẫn ra lệnh giọng nói bình thường."));
        assertFalse("chưa có mã nào để bỏ", texts(dialog()).contains("Bỏ mã này"));
        Config.setGeminiState(app, Config.GEMINI_TRYING); idle(10);
        gemini(false, "Đang thử mã khóa…");
        assertFalse(texts(dialog()).contains("Thử lại"));
        Config.setGeminiState(app, Config.GEMINI_UNTRIED + "không có mạng"); idle(10);
        gemini(false, "Chưa thử được mã khóa: không có mạng");
        assertTrue(texts(dialog()).toString(), texts(dialog()).containsAll(Arrays.asList("Mã khóa đã giữ lại rồi, có mạng là máy tự thử lại.", "Thử lại", "Bỏ mã này")));
        Config.setGeminiState(app, Config.GEMINI_ON); idle(10);
        gemini(true, "●  Đang bật");
        a.onPause(); Config.setGeminiState(app, ""); idle(10); a.onResume(); idle(10);
        gemini(false, "Nói sao xe cũng hiểu, và trò chuyện được"); // tắt lúc màn hình bị che, quay lại phải thấy đúng
    }

    void gemini(boolean on, String head) {
        List<String> seen = texts(dialog());
        assertTrue(seen.toString(), seen.contains(head));
        assertEquals(seen.toString(), on, seen.contains("Tên, vai, văn phong"));
        assertEquals(seen.toString(), !on, seen.contains("Mở máy ảnh trên điện thoại, quét hình này") && seen.contains("Lưu và thử"));
    }

    @Test public void typedKeyIsCheckedBeforeItIsSent() {
        settings("Gemini");
        android.widget.EditText field = fields(dialog()).get(0);
        android.view.inputmethod.InputMethodManager keyboard = (android.view.inputmethod.InputMethodManager) app.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
        keyboard.showSoftInput(field, 0);
        SCREEN_STARTED.clear();
        for (String wrong : new String[]{"", "ngắn quá", "có dấu tiếng Việt trong này nữa nè"}) {
            field.setText(wrong); tap(dialog(), "Lưu và thử");
            assertTrue("còn phải gõ tiếp", org.robolectric.Shadows.shadowOf(keyboard).isSoftInputVisible());
        }
        assertEquals("mã thiếu hay sai dạng thì đừng gửi", new ArrayList<String>(), SCREEN_STARTED);
        field.setText(" ma-khoa-gia_0123456789 ABCDEFGHIJKLMNOP "); tap(dialog(), "Lưu và thử");
        assertEquals(Arrays.asList("gemini vn.cockpit.keyhook.VoiceService u0"), SCREEN_STARTED);
        assertEquals("gửi rồi thì đừng để mã nằm trên màn hình", "", field.getText().toString());
        assertFalse("bàn phím mà còn thì che mất dòng đang thử", org.robolectric.Shadows.shadowOf(keyboard).isSoftInputVisible());
    }

    /**
     * Mở bộ nghe lần nào cũng sập: tiến trình chết lúc còn ghi "đang tải", phải có người ghi lại là không được.
     * Nhưng lần mở thứ tư có thể vẫn đang chạy: chỉ VoiceService mới được kết luận, lịch hẹn thì chỉ gọi nó dậy.
     */
    @Test public void aHeadUnitThatCannotRunTheVoiceIsNotLoadingForever() throws Exception {
        java.io.File folder = new java.io.File(app.getFilesDir(), "giong-noi");
        assertTrue(folder.isDirectory() || folder.mkdirs());
        java.nio.file.Files.write(new java.io.File(folder, "dang-mo").toPath(), new byte[4]);
        Config.setVoiceState(app, Config.VOICE_LOADING + 98);
        Voice.prepare(app);
        assertEquals("có thể còn đang mở", Config.VOICE_LOADING + 98, Config.voiceState(app));
        assertTrue(Voice.stuck(app, Voice.EAR)); // nên lịch hẹn gọi VoiceService dậy

        org.robolectric.Robolectric.buildService(VoiceService.class, new Intent(Voice.PREPARE)).create().startCommand(0, 1);
        assertEquals("loi:đầu máy này không chạy được", Config.voiceState(app));
        assertFalse("ghi rồi thì thôi hẹn", Voice.stuck(app, Voice.EAR) || Voice.wants(app, Voice.EAR));
        android.view.View root = open("Cài đặt").getWindow().getDecorView();
        tap(root, "Cài đặt"); tap(dialog(), "Giọng nói");
        assertTrue(texts(dialog()).toString(), texts(dialog()).containsAll(Arrays.asList("Chưa tải được", "Đầu máy này không chạy được.", "Tải lại")));
    }

    /** Tắt "Tự tải bản mới" thì máy không tự tải. Nhưng vừa bật Gemini, hay vừa hỏi chuyện nó, là có người đang cần giọng đọc. */
    @Test public void aNeededVoiceIsMissingEvenWithAutoUpdateOff() {
        Config.setAutoUpdate(app, false);
        assertFalse("chưa bật Gemini thì chưa cần", Voice.missing(app, Voice.READER));
        Config.setGeminiState(app, Config.GEMINI_ON);
        assertTrue(Voice.missing(app, Voice.READER));
        assertFalse("không ai đòi thì đừng tự tải", Voice.wants(app, Voice.READER));
        Config.setReaderState(app, Config.VOICE_LOADING + 40);
        assertTrue("đang tải dở thì tải cho xong", Voice.wants(app, Voice.READER));
        Config.setReaderState(app, Config.VOICE_READY);
        assertTrue("ghi là có mà file mất rồi", Voice.missing(app, Voice.READER));
        Config.setTalks(app, false);
        assertFalse("tắt trò chuyện thì hết cần", Voice.missing(app, Voice.READER));
        Config.setAutoUpdate(app, true);
    }

    @Test public void talkButtonIsOfferedOnceTheVoiceIsReady() {
        android.view.View root = open("Cài đặt").getWindow().getDecorView();
        tap(root, "Cài đặt"); tap(dialog(), "Giọng nói");
        assertTrue(texts(dialog()).toString(), texts(dialog()).contains("Tải về"));
        Config.setVoiceState(app, Config.VOICE_LOADING + 35); idle(10);
        assertTrue(texts(dialog()).toString(), texts(dialog()).contains("Đang tải  ·  35%"));
        assertFalse("đang tải thì không có gì phải bấm", texts(dialog()).contains("Tải lại"));
        waitFor(root, "Nút trò chuyện  ·  đang tải giọng nói 35%");
        Config.setVoiceState(app, Config.VOICE_FAILED + "không có mạng"); idle(10);
        assertTrue(texts(dialog()).toString(), texts(dialog()).containsAll(Arrays.asList("Chưa tải được", "Không có mạng. Lát nữa máy tự tải lại.", "Tải lại")));
        waitFor(root, "Nút trò chuyện  ·  chưa tải được giọng nói");
        Config.setAutoUpdate(app, false); Config.setVoiceState(app, Config.VOICE_FAILED + "mạng chậm quá"); idle(10);
        assertTrue("tắt tự cập nhật thì không hứa", texts(dialog()).contains("Mạng chậm quá."));
        Config.setAutoUpdate(app, true);
        Config.setVoiceState(app, Config.VOICE_READY); idle(10);
        tap(dialog(), "Gán cho nút trò chuyện");
        assertEquals(Config.LISTEN, Config.get(app, Config.VOICE, 1));
        assertTrue(texts(dialog()).toString(), texts(dialog()).containsAll(Arrays.asList("Bấm nút trò chuyện, chờ tiếng bíp rồi nói.", "Nghe thử")));
        waitFor(root, "Nút trò chuyện  ·  bấm 1 lần");
        assertTrue(texts(root).toString(), texts(root).toString().contains("Bấm nút trò chuyện rồi nói, ví dụ “bật điều hòa”"));
        Config.set(app, Config.VOICE, 1, "cam360"); Config.set(app, Config.MODE, Config.HOLD, Config.LISTEN);
        tap(dialog(), "Thông tin"); tap(dialog(), "Giọng nói");
        assertTrue(texts(dialog()).toString(), texts(dialog()).containsAll(Arrays.asList("Giữ nút MODE, chờ tiếng bíp rồi nói.", "Nghe thử")));
        Config.set(app, Config.MODE, Config.HOLD, Config.NONE); // nút trò chuyện đang làm việc khác: không giành
        tap(dialog(), "Thông tin"); tap(dialog(), "Giọng nói");
        assertTrue(texts(dialog()).toString(), texts(dialog()).containsAll(Arrays.asList("Gán “Ra lệnh giọng nói” cho một nút, bấm nút đó, chờ tiếng bíp rồi nói.", "Nghe thử")));
    }

    /** Chạm ô nút trò chuyện là có đường tới chỗ xem nói được những gì, rồi quay lại đúng chỗ cũ. */
    @Test public void talkBoxLeadsToWhatCanBeSaid() {
        Config.setVoiceState(app, Config.VOICE_READY); Config.set(app, Config.VOICE, 1, Config.LISTEN);
        SettingsActivity a = open("Ra lệnh giọng nói");
        tap(a.getWindow().getDecorView(), "Ra lệnh giọng nói");
        waitFor(dialog(), "Ra lệnh giọng nói");
        assertEquals("Nút trò chuyện", texts(dialog()).get(0));
        android.app.Dialog box = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        for (int i = 0; i < 2; i++) {
            tap(dialog(), "Nói được những gì");
            assertEquals(Arrays.asList("‹", "Cài đặt", "Giọng nói"), texts(dialog()).subList(0, 3));
            assertTrue(texts(dialog()).toString(), texts(dialog()).contains("mở cửa sổ trời"));
            tap(dialog(), "Gemini"); box.onBackPressed();
            waitFor(dialog(), "Ra lệnh giọng nói");
            assertEquals("Nút trò chuyện", texts(dialog()).get(0));
            assertEquals(texts(dialog()).toString(), 3, java.util.Collections.frequency(texts(dialog()), "Chưa gán"));
        }
        box.onBackPressed();
        assertFalse(box.isShowing());
    }

    /** Chọn "Ra lệnh giọng nói" cho một ô mà chưa có bộ nghe: tải luôn, khỏi bấm thêm. */
    @Test public void choosingVoiceStartsTheDownload() {
        SettingsActivity a = open("Đổi nguồn nhạc");
        tap(a.getWindow().getDecorView(), "Đổi nguồn nhạc");
        SCREEN_STARTED.clear();
        tap(dialog(), "Ra lệnh giọng nói");
        assertEquals(Config.LISTEN, Config.get(app, Config.MODE, 1));
        assertEquals(Arrays.asList("tai vn.cockpit.keyhook.VoiceService u0"), SCREEN_STARTED);
        assertEquals(Arrays.asList("Cài đặt", "Giọng nói"), texts(dialog()).subList(0, 2));
        assertTrue(texts(dialog()).toString(), texts(dialog()).contains("Chưa tải giọng nói"));
    }

    @Test public void marksInTheListsFollowWhatIsGoingOn() {
        android.view.View root = open("Cài đặt").getWindow().getDecorView();
        tap(root, "Cài đặt");
        assertEquals("Chưa tải", under("Giọng nói"));
        for (String[] one : new String[][]{{Config.VOICE_LOADING + 40, "Đang tải 40%"}, {Config.VOICE_FAILED + "không có mạng", "Chưa tải được"}, {Config.VOICE_READY, "Đã sẵn sàng"}}) {
            Config.setVoiceState(app, one[0]); idle(10);
            assertEquals(one[1], under("Giọng nói"));
        }
        assertEquals("Đang tắt", under("Gemini"));
        for (String[] one : new String[][]{{Config.GEMINI_TRYING, "Đang thử"}, {Config.GEMINI_FAILED + "Mã khóa sai", "Bị lỗi"}, {Config.GEMINI_ON, "Đang bật"}}) {
            Config.setGeminiState(app, one[0]); idle(10);
            assertEquals(one[1], under("Gemini"));
        }
        assertEquals("Bản " + Config.version(app), under("Cập nhật"));
    }

    /** Chữ nhỏ dưới tên một mục trong cột bên trái. */
    private static String under(String section) {
        List<String> all = texts(dialog());
        return all.get(all.indexOf(section) + 1);
    }

    @Test public void rhythmIsPickedFromAList() {
        android.view.View root = open("Cài đặt").getWindow().getDecorView();
        tap(root, "Cài đặt");
        tap(dialog(), "Nhịp bấm");
        assertEquals(1, java.util.Collections.frequency(texts(dialog()), "✓"));
        List<String> all = texts(dialog());
        assertTrue(all.toString(), all.containsAll(Arrays.asList("Rất nhanh  ·  chờ 0,2 giây", "Nhanh  ·  chờ 0,3 giây",
                "Vừa  ·  chờ 0,4 giây", "Chậm  ·  chờ 0,5 giây", "Rất chậm  ·  chờ 0,7 giây")));
        tap(dialog(), "Rất chậm  ·  chờ 0,7 giây");
        assertEquals(700, Config.window(app));
        assertEquals("cột bên trái đổi theo ngay", "Rất chậm", under("Nhịp bấm"));
        all = texts(dialog());
        assertEquals(1, java.util.Collections.frequency(all, "✓"));
        assertEquals("dấu chọn dời theo", "✓", all.get(all.indexOf("Rất chậm  ·  chờ 0,7 giây") + 1));
    }

    @Test public void logShowsNewestFirstAndFollowsNewPresses() throws Exception {
        StringBuilder old = new StringBuilder(); // đủ dài để cuộn được
        for (int i = 10; i < 60; i++) old.append("\n10:00:").append(i).append(" Dòng cũ ").append(i);
        Config.log(app, old.toString());
        Config.set(app, "mode", 1, "cam360");
        click("mode"); idle(1000); flushLog();
        android.view.View root = open("Cài đặt").getWindow().getDecorView();
        watched();
        tap(root, "Cài đặt");
        tap(dialog(), "Nhật ký");
        String before = String.join("|", texts(dialog()));
        assertTrue(before, before.contains("Nút MODE bấm 1 lần → Mở / tắt camera 360"));
        click("home"); idle(1000); flushLog(); idle(6000);
        String text = "";
        for (String t : texts(dialog())) if (t.contains("Nút MODE")) text = t;
        assertTrue(text, text.indexOf("Nút GEELY nhấn") >= 0 && text.indexOf("Nút GEELY nhấn") < text.indexOf("Nút MODE"));
        android.widget.TextView log = null;
        java.util.ArrayDeque<android.view.View> all = new java.util.ArrayDeque<>(Arrays.asList(dialog()));
        for (android.view.View v; (v = all.poll()) != null; ) {
            if (v instanceof android.widget.TextView && ((android.widget.TextView) v).getText().toString().contains("Nút GEELY nhấn")) log = (android.widget.TextView) v;
            if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) all.add(((android.view.ViewGroup) v).getChildAt(i));
        }
        android.view.View page = (android.view.View) log.getParent();
        page.setScrollY(40);
        assertEquals(40, page.getScrollY());
        String reading = log.getText().toString();
        click("home"); idle(1000); flushLog(); idle(6000);
        assertEquals("đang cuộn xem dòng cũ thì chữ đứng yên", reading, log.getText().toString());
        page.setScrollY(0);
        click("home"); idle(1000); flushLog(); idle(6000);
        assertNotEquals("cuộn về đầu thì lại chạy theo", reading, log.getText().toString());
        org.robolectric.shadows.ShadowDialog.getLatestDialog().dismiss(); idle(100);
        click("mode"); idle(1000); flushLog(); idle(6000); // hộp đã đóng: không được sập
        boolean found = false;
        for (String t : texts(root)) found |= t.startsWith("Gần nhất") && t.endsWith("Nút MODE bấm 1 lần → Mở / tắt camera 360");
        assertTrue(texts(root).toString(), found);
    }

    static final String MAPS = "app:com.example.maps/com.example.maps.Main";

    @Test public void appOpensWithoutTheSlide() {
        Config.set(app, "mode", 1, MAPS);
        event("mode", 1); // chưa nhả nút đã mở
        int flags = shadowOf(app).getNextStartedActivity().getFlags();
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                | Intent.FLAG_ACTIVITY_NO_ANIMATION, flags);
    }

    @Test public void singlePressWaitsOnlyThreeTenths() {
        Config.set(app, "mode", 1, MAPS);
        Config.set(app, "mode", 2, "cam360");
        event("mode", 1); idle(80); event("mode", 2);
        idle(299);
        assertNull(shadowOf(app).getNextStartedActivity());
        idle(1);
        assertNotNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void logWaitsUntilTheAppIsUp() throws Exception {
        Config.set(app, "mode", 1, MAPS);
        event("mode", 1); idle(80); event("mode", 2);
        assertNotNull(shadowOf(app).getNextStartedActivity());
        idle(900); writerDone();
        assertEquals("", Config.readLog(app).trim());
        idle(100); writerDone();
        String log = Config.readLog(app).trim();
        assertTrue(log, log.matches("\\S+ Nút MODE bấm 1 lần → .*"));
    }

    @Test public void logIsWrittenAtOnceWhenNoAppOpens() throws Exception {
        Config.set(app, "mode", 1, "cam360");
        event("mode", 1); writerDone();
        String log = Config.readLog(app).trim();
        assertTrue(log, log.matches("\\S+ Nút MODE bấm 1 lần → Mở / tắt camera 360"));
    }

    @Test public void wheelPictureFollowsTheFingerWhileTheScreenIsOpen() throws Exception {
        assertFalse(KeyHook.init(app));
        writerDone();
        Config.set(app, "mode", 1, MAPS);
        Config.set(app, "mode", 2, "cam360");
        app.sendBroadcast(new Intent(KeyHook.COMMAND).setPackage(app.getPackageName()).putExtra("cmd", "ping"));
        idle(1);
        event("mode", 1); writerDone();
        assertTrue(Config.readLog(app).trim().endsWith("Nút MODE nhấn"));
        idle(20_000); // đóng màn hình AutoKey lâu rồi
        writerDone();
        String before = Config.readLog(app);
        event("mode", 1); idle(100); event("mode", 2); writerDone();
        assertEquals(before, Config.readLog(app));
        idle(3_000); flushLog();
        assertFalse(Config.readLog(app).substring(before.length()).contains("nhấn"));
    }

    @Test public void failedLogWriteIsNotTheEndOfTheLog() throws Exception {
        java.lang.reflect.Field f = KeyHook.class.getDeclaredField("NOTES");
        f.setAccessible(true);
        KeyHook.note(null, "dòng này không có app để ghi", null); // ghi hỏng
        idle(0); writerDone();
        assertTrue(((List<?>) f.get(null)).isEmpty());
        Config.set(app, "mode", 1, "cam360");
        event("mode", 1); writerDone();
        assertTrue(Config.readLog(app).contains("Nút MODE bấm 1 lần"));
    }

    // ---------------- nạp sẵn app ----------------

    /** Cài app giả có một màn hình và các ContentProvider: "địa chỉ" hoặc "địa chỉ@tiến trình". */
    void installWithProviders(String name, int flags, String... providers) {
        android.content.pm.PackageInfo p = new android.content.pm.PackageInfo();
        p.packageName = name;
        p.applicationInfo = new android.content.pm.ApplicationInfo();
        p.applicationInfo.packageName = p.applicationInfo.processName = name;
        p.applicationInfo.flags = flags;
        android.content.pm.ActivityInfo a = new android.content.pm.ActivityInfo();
        a.packageName = name;
        a.name = name + ".Main";
        a.processName = name;
        a.applicationInfo = p.applicationInfo;
        p.activities = new android.content.pm.ActivityInfo[]{a};
        p.providers = new android.content.pm.ProviderInfo[providers.length];
        for (int i = 0; i < providers.length; i++) {
            String[] at = providers[i].split("@");
            android.content.pm.ProviderInfo info = p.providers[i] = new android.content.pm.ProviderInfo();
            info.packageName = name;
            info.name = name + ".P" + i;
            info.authority = at[0];
            info.processName = at.length > 1 ? at[1] : name;
            info.applicationInfo = p.applicationInfo;
            info.multiprocess = at[0].startsWith("multi");
        }
        shadowOf(app.getPackageManager()).installPackage(p);
    }

    /** Ghi lại các địa chỉ được hỏi tới. */
    static final List<String> ASKED = java.util.Collections.synchronizedList(new ArrayList<>());

    /** Ghi lại lời hỏi thay vì đi hỏi thật. Hỏi kiểu thường là sai: app kia sập thì kéo phần phím sập theo. */
    @org.robolectric.annotation.Implements(android.content.ContentResolver.class)
    public static class Recorder extends org.robolectric.shadows.ShadowContentResolver {
        @org.robolectric.annotation.Implementation
        protected android.content.ContentProviderClient acquireUnstableContentProviderClient(String name) {
            ASKED.add(name);
            if (name.startsWith("sap")) throw new IllegalStateException("app sập lúc nạp");
            return null;
        }

        @org.robolectric.annotation.Implementation
        protected android.content.ContentProviderClient acquireContentProviderClient(String name) {
            ASKED.add("KIỂU THƯỜNG " + name);
            return null;
        }
    }

    List<String> preload(String... names) throws Exception {
        ASKED.clear();
        List<String> actions = new ArrayList<>();
        for (String n : names) actions.add("app:" + n + "/" + n + ".Main");
        Preloader.start(app, actions);
        joinPreloader();
        return new ArrayList<>(ASKED);
    }

    @Test public void preloadAsksOneProviderInTheScreensOwnProcess() throws Exception {
        installWithProviders("com.a", 0, "khac@com.a:push", "multi.a", "dung.a;dung.b", "thua.a");
        installWithProviders("com.b", 0, "b.kho");
        assertEquals(Arrays.asList("dung.a", "b.kho"), preload("com.a", "com.b"));
    }

    @Test public void preloadLeavesStoppedMissingAndProviderlessAppsAlone() throws Exception {
        installWithProviders("com.dung", android.content.pm.ApplicationInfo.FLAG_STOPPED, "dung.kho");
        installWithProviders("com.khongco", 0);
        installWithProviders("com.b", 0, "b.kho");
        assertEquals(Arrays.asList("b.kho"), preload("com.dung", "com.dago", "com.khongco", "com.b"));
    }

    @Test public void preloadGoesOnAfterAnAppCrashes() throws Exception {
        installWithProviders("com.sap", 0, "sap.kho");
        installWithProviders("com.b", 0, "b.kho");
        assertEquals(Arrays.asList("sap.kho", "b.kho"), preload("com.sap", "com.b"));
    }

    @Test public void preloadIsSkippedWhenMemoryIsLow() throws Exception {
        installWithProviders("com.b", 0, "b.kho");
        android.app.ActivityManager.MemoryInfo low = new android.app.ActivityManager.MemoryInfo();
        low.lowMemory = true;
        shadowOf(app.getSystemService(android.app.ActivityManager.class)).setMemoryInfo(low);
        assertEquals(Arrays.asList(), preload("com.b"));
    }

    @Test public void everyAssignedAppIsListedOnce() {
        Config.set(app, "home", 2, MAPS);
        Config.set(app, "home", 3, "cam360");
        Config.set(app, "mode", 1, "app:x/x.Y");
        Config.set(app, "mode", 3, MAPS);
        Config.set(app, "home", 0, "app:giu/giu.Y");
        Config.setStartApp(app, "app:luc.may.len/x.Y"); // lúc nạp sẵn thì nó đã mở rồi
        assertEquals(Arrays.asList("app:x/x.Y", MAPS, "app:giu/giu.Y"), new ArrayList<>(Config.apps(app)));
    }

    void joinPreloader() throws Exception {
        for (Thread t : Thread.getAllStackTraces().keySet()) if (t.getName().equals("autokey-nap-san")) t.join(10_000);
    }

    @Test public void keyPartPreloadsOnlyAfterTheMachineIsUp() throws Exception {
        installWithProviders("com.b", 0, "b.kho");
        Config.set(app, "home", 2, "app:com.b/com.b.Main");
        org.robolectric.shadows.ShadowSystemProperties.override("sys.boot_completed", "0");
        ASKED.clear();
        assertFalse(KeyHook.init(app));
        idle(50_000); joinPreloader();
        assertEquals(Arrays.asList(), ASKED);
        org.robolectric.shadows.ShadowSystemProperties.override("sys.boot_completed", "1");
        idle(20_000); joinPreloader();
        assertEquals(Arrays.asList("b.kho"), ASKED);
        idle(200_000); joinPreloader(); // chỉ một lần, không lặp
        assertEquals(Arrays.asList("b.kho"), ASKED);
    }

    // ---------------- giữ nút ----------------

    void set(String key, int clicks, String action) { Config.set(app, key, clicks, action); }
    static final int HOLD = 0;

    @Test public void holdActsWhileTheKeyIsStillDown() {
        set("home", HOLD, "cam360");
        event("home", 1); idle(699);
        assertTrue(Calls.LOG.isEmpty());
        idle(1);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
        idle(3000); event("home", 2); idle(2000);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
        assertEquals(Arrays.asList(true, true), claims);
    }

    @Test public void shortPressWithHoldAssignedActsOnRelease() throws Exception {
        set("mode", HOLD, "cam360"); set("mode", 1, MAPS);
        event("mode", 1); idle(150);
        assertNull(shadowOf(app).getNextStartedActivity());
        event("mode", 2); // nhả tay là mở liền, không chờ thêm
        assertNotNull(shadowOf(app).getNextStartedActivity());
        idle(3000); flushLog();
        assertNull(shadowOf(app).getNextStartedActivity());
        assertTrue(Calls.LOG.isEmpty());
        assertTrue(Config.readLog(app).contains("Nút MODE bấm 1 lần → "));
    }

    @Test public void holdLivesTogetherWithOneTwoAndThreePresses() throws Exception {
        set("mode", 1, "app:mot/mot.A"); set("mode", 2, "app:hai/hai.A"); set("mode", 3, "app:ba/ba.A"); set("mode", HOLD, "app:giu/giu.A");
        for (String[] t : new String[][]{{"1", "mot"}, {"2", "hai"}, {"3", "ba"}}) {
            for (int i = 0; i < Integer.parseInt(t[0]); i++) click("mode");
            idle(3000);
            assertEquals(t[1], shadowOf(app).getNextStartedActivity().getComponent().getPackageName());
            assertNull(shadowOf(app).getNextStartedActivity());
        }
        event("mode", 1); idle(2000); event("mode", 2); idle(3000);
        assertEquals("giu", shadowOf(app).getNextStartedActivity().getComponent().getPackageName());
        assertNull(shadowOf(app).getNextStartedActivity());
        flushLog();
        assertTrue(Config.lastResult(Config.readLog(app)).contains("Nút MODE giữ → "));
    }

    @Test public void secondPressHeldDownIsStillTwoPresses() {
        set("mode", 2, "cam360"); set("mode", HOLD, MAPS);
        click("mode"); event("mode", 1);
        assertEquals(Arrays.asList("avm"), Calls.LOG); // đủ 2 lần là làm ngay
        idle(2000); event("mode", 2); idle(2000);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
        assertNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void onlyHoldAssignedKeepsTheCarsJobForShortPresses() {
        set("mode", HOLD, "cam360");
        click("mode");
        assertEquals(Arrays.asList("mode:1", "mode:2"), Calls.LOG);
        event("mode", 1); idle(1500); event("mode", 2); idle(1000);
        assertEquals(Arrays.asList("mode:1", "mode:2", "avm"), Calls.LOG);
        set("mode", HOLD, "khong"); // bỏ gán: trả nút lại cho xe
        click("mode");
        assertEquals(false, claims.get(claims.size() - 1));
    }

    @Test public void carSayingClickInsteadOfReleaseIsNotAHold() {
        set("home", HOLD, MAPS); set("home", 1, "cam360");
        event("home", 1); idle(120); event("home", 3); idle(3000);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
        assertNull(shadowOf(app).getNextStartedActivity());
        event("home", 1); idle(120); event("home", 2); event("home", 3); idle(3000); // báo cả hai: tính một lần
        assertEquals(Arrays.asList("avm", "avm"), Calls.LOG);
        event("home", 3); idle(3000); // báo lẻ loi: bỏ qua
        assertEquals(Arrays.asList("avm", "avm"), Calls.LOG);
    }

    @Test public void clickAfterReleaseDoesNotCountTwice() {
        set("mode", 2, "cam360");
        for (int i = 0; i < 2; i++) { event("mode", 1); idle(60); event("mode", 2); idle(5); event("mode", 3); idle(80); }
        idle(2000);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
    }

    // ---------------- bấm lại để về app trước ----------------

    /** Các chồng app đang mở, như Android trả lời: trên cùng đứng đầu. null = hỏi là lỗi. */
    static List<Object> stacks = new ArrayList<>();
    static final List<Integer> moved = new ArrayList<>();
    static final int STANDARD = 1, HOME_TYPE = 2, RECENTS = 3, FULL = 1, PINNED = 2, SPLIT = 3;

    /** Android trả lời theo danh sách ở trên, và ghi lại app nào được gọi lên trước. */
    @org.robolectric.annotation.Implements(android.app.ActivityManager.class)
    public static class FakeManager extends org.robolectric.shadows.ShadowActivityManager {
        @org.robolectric.annotation.Implementation
        protected static android.app.IActivityManager getService() {
            try {
                Class<?> type = Class.forName("android.app.IActivityManager");
                return (android.app.IActivityManager) java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
                    if (method.getName().equals("getAllStackInfos")) {
                        if (stacks == null) throw new SecurityException("không cho hỏi");
                        return stacks;
                    }
                    if (method.getName().equals("moveTaskToFront")) moved.add((Integer) args[0]);
                    Class<?> r = method.getReturnType();
                    return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : r == long.class ? (Object) 0L : null;
                });
            } catch (ClassNotFoundException e) {
                throw new AssertionError(e);
            }
        }
    }

    static Object stack(int id, String app, int type, int mode, int display, int user, String top) throws Exception {
        Class<?> c = Class.forName("android.app.ActivityManager$StackInfo");
        Object s = c.getConstructor().newInstance();
        c.getField("taskIds").set(s, new int[]{id + 1000, id});
        c.getField("taskNames").set(s, new String[]{"duoi/duoi.A", app + "/" + app + ".Main"});
        c.getField("taskUserIds").set(s, new int[]{77, user});
        c.getField("topActivity").set(s, top == null ? null : android.content.ComponentName.unflattenFromString(top));
        c.getField("displayId").set(s, display);
        Object w = android.content.res.Configuration.class.getField("windowConfiguration").get(c.getField("configuration").get(s));
        w.getClass().getMethod("setWindowingMode", int.class).invoke(w, mode);
        w.getClass().getMethod("setActivityType", int.class).invoke(w, type);
        return s;
    }

    static Object full(int id, String app) throws Exception { return stack(id, app, STANDARD, FULL, 0, 0, app + "/" + app + ".Main"); }
    static Object home(int id) throws Exception { return stack(id, "nha", HOME_TYPE, FULL, 0, 0, "nha/nha.Launcher"); }
    void showing(Object... s) { stacks = new ArrayList<>(Arrays.asList(s)); }

    static final String M = "com.example.maps";

    /** Bấm MODE một cái, trả về việc nó làm. */
    String press() {
        moved.clear(); Calls.LOG.clear();
        event("mode", 1); idle(60); event("mode", 2); idle(10);
        Intent i = shadowOf(app).getNextStartedActivity();
        assertNull(shadowOf(app).getNextStartedActivity());
        String did = i != null ? "mở " + i.getComponent().getPackageName() : "";
        for (int id : moved) did += "về " + id;
        for (String call : Calls.LOG) did += call;
        return did;
    }

    @Test public void pressingAgainGoesBackToTheAppBeneath() throws Exception {
        installWithProviders("ban.do", 0);
        set("mode", 1, MAPS);
        showing(full(5, "ban.do"), home(1));
        assertEquals("mở " + M, press());
        showing(full(9, M), full(5, "ban.do"), home(1));
        idle(5000);
        assertEquals("về 5", press());
        flushLog();
        String last = Config.lastResult(Config.readLog(app));
        assertTrue(last, last.contains("Nút MODE bấm 1 lần → Về ") && !last.contains("Mở"));
        showing(full(5, "ban.do"), full(9, M), home(1));
        idle(5000);
        assertEquals("mở " + M, press());
    }

    @Test public void pressingAgainGoesHomeWhenHomeIsBeneath() throws Exception {
        set("mode", 1, MAPS);
        showing(full(9, M), home(1), full(5, "ban.do"));
        assertEquals("home:1", press());
        flushLog();
        String last = Config.lastResult(Config.readLog(app));
        assertTrue(last, last.endsWith("Nút MODE bấm 1 lần → Về màn hình chính"));
    }

    @Test public void onlyWhatIsReallyOnTheMainScreenCounts() throws Exception {
        set("mode", 1, MAPS);
        Object pip = stack(7, "phim", STANDARD, PINNED, 0, 0, "phim/phim.A");
        Object cluster = stack(8, "dong.ho", STANDARD, FULL, 2, 0, "dong.ho/dong.ho.A");
        Object other = stack(6, "nguoi.khac", STANDARD, FULL, 0, 10, "nguoi.khac/nguoi.khac.A");
        Object recents = stack(4, "he.thong", RECENTS, FULL, 0, 0, "he.thong/he.thong.A");
        Object empty = stack(3, "rong", STANDARD, FULL, 0, 0, null);
        showing(cluster, pip, empty, full(9, M), other, recents, full(5, "ban.do"), home(1));
        assertEquals("về 5", press());
        idle(5000);
        showing(recents, full(9, M), full(5, "ban.do"), home(1)); // đang ở danh sách app gần đây
        assertEquals("mở " + M, press());
        idle(5000);
        showing(stack(9, M, STANDARD, PINNED, 0, 0, M + "/x.A"), full(5, "ban.do"), home(1)); // app đang thu nhỏ trên góc
        assertEquals("mở " + M, press());
        idle(5000);
        showing(stack(9, M, STANDARD, SPLIT, 0, 0, M + "/x.A"), full(5, "ban.do"), home(1)); // đang chia đôi màn hình
        assertEquals("mở " + M, press());
        idle(5000);
        showing(cluster, full(9, M)); // dưới không còn gì
        assertEquals("mở " + M, press());
    }

    @Test public void innerScreensAndSecondWindowsBelongToTheApp() throws Exception {
        set("mode", 1, MAPS);
        showing(stack(9, M, STANDARD, FULL, 0, 0, "dang.nhap/dang.nhap.A"), full(5, "ban.do"), home(1)); // hộp đăng nhập của app khác
        assertEquals("về 5", press());
        idle(5000);
        showing(full(9, M), full(11, M), full(5, "ban.do"), home(1)); // app mở hai cửa sổ
        assertEquals("về 5", press());
    }

    @Test public void hurriedPressesDoNotBounceBack() throws Exception {
        set("mode", 1, MAPS);
        showing(full(5, "ban.do"), home(1));
        assertEquals("mở " + M, press()); // app chưa mở sẵn: hiện lâu
        showing(full(9, M), full(5, "ban.do"), home(1));
        idle(2700);
        assertEquals("mở " + M, press()); // 2,8 giây, tưởng chưa ăn nên bấm nữa
        idle(200);
        assertEquals("về 5", press()); // quá 3 giây tính từ lần đầu
        showing(full(5, "ban.do"), full(9, M), home(1));
        idle(100);
        assertEquals("về 5", press()); // lỡ tay bấm đôi: không mở lại
        idle(900);
        assertEquals("mở " + M, press());
        showing(full(9, M), full(5, "ban.do"), home(1));
        idle(700);
        assertEquals("mở " + M, press());
        idle(170);
        assertEquals("về 5", press()); // app đã mở sẵn thì chỉ chờ 1 giây
    }

    @Test public void twoKeysTwoAppsEachGoBackToTheOther() throws Exception {
        set("mode", 1, MAPS); set("home", 1, "app:phim/phim.A");
        showing(full(5, "phim"), full(9, M), home(1));
        assertEquals("mở " + M, press());
        showing(full(9, M), full(5, "phim"), home(1));
        idle(200);
        event("home", 1); event("home", 2);
        assertEquals("phim", shadowOf(app).getNextStartedActivity().getComponent().getPackageName());
        showing(full(5, "phim"), full(9, M), home(1));
        idle(200);
        assertEquals("mở " + M, press());
    }

    @Test public void goingHomeByKeyForgetsTheLastPress() throws Exception {
        set("mode", 1, MAPS); set("home", 1, "man_hinh_chinh");
        showing(full(9, M), full(5, "ban.do"), home(1));
        assertEquals("về 5", press());
        event("home", 1); event("home", 2); idle(100);
        showing(home(1), full(5, "ban.do"), full(9, M));
        assertEquals("mở " + M, press());
    }

    @Test public void appUnderTheCameraIsShownNotLeft() throws Exception {
        set("mode", 1, MAPS);
        showing(full(9, M), full(5, "ban.do"), home(1));
        com.flyme.auto.keyserver.manager.AVMManager.shown = true;
        assertEquals("mở " + M + "avm", press());
        idle(5000);
        com.flyme.auto.keyserver.manager.AVMManager.shown = false;
        com.flyme.auto.keyserver.manager.AVMManager.sdk = 1;
        assertEquals("mở " + M, press());
        idle(5000);
        com.flyme.auto.keyserver.manager.AVMManager.sdk = 0;
        assertEquals("về 5", press());
    }

    @Test public void openingAnAppOrGoingHomeClosesTheCameraOnTop() throws Exception {
        set("mode", 1, MAPS); set("mode", 2, "man_hinh_chinh"); set("home", 2, "cam360");
        showing(home(1));
        com.flyme.auto.keyserver.manager.AVMManager.shown = true;
        click("mode"); idle(5000);
        assertNotNull(shadowOf(app).getNextStartedActivity());
        assertEquals(Arrays.asList("avm"), Calls.LOG);
        Calls.LOG.clear();
        click("mode"); click("mode"); idle(5000);
        assertEquals(Arrays.asList("home:1", "avm"), Calls.LOG);
        Calls.LOG.clear();
        click("home"); idle(5000); // như xe, vì GEELY có gán ô khác
        assertEquals(Arrays.asList("home:1", "avm"), Calls.LOG);
        Calls.LOG.clear();
        Calls.canStart = false; // đang lùi: phải thấy camera
        click("home"); idle(5000);
        assertEquals(Arrays.asList("home:1"), Calls.LOG);
        Calls.LOG.clear();
        Calls.canStart = true;
        com.flyme.auto.keyserver.manager.AVMManager.shown = false; // camera tắt sẵn thì không được bật lên
        click("mode"); idle(5000); click("home"); idle(5000);
        assertEquals(Arrays.asList("home:1"), Calls.LOG);
    }

    @Test public void missingAppLeavesTheCameraOn() {
        set("mode", 1, "app:khong.co/khong.co.App");
        com.flyme.auto.keyserver.manager.AVMManager.shown = true;
        click("mode"); idle(5000);
        assertTrue(Calls.LOG.toString(), Calls.LOG.isEmpty());
    }

    @Test public void reversingBlocksBothWaysAndSaysSo() throws Exception {
        set("mode", 1, MAPS);
        showing(full(9, M), full(5, "ban.do"), home(1));
        Calls.canStart = false;
        assertEquals("", press());
        flushLog();
        String last = Config.lastResult(Config.readLog(app));
        assertTrue(last, last.endsWith("Nút MODE bấm 1 lần → đang lùi xe, không mở app"));
        assertNull("đang nhìn camera lùi, đừng hiện gì đè lên", ShadowToast.getLatestToast());
        Calls.canStart = true;
        assertEquals("về 5", press()); // hết lùi là bấm được ngay
    }

    @Test public void unknownScreenStillOpensTheApp() throws Exception {
        set("mode", 1, MAPS);
        stacks = null;
        assertEquals("mở " + M, press());
        idle(5000);
        stacks = new ArrayList<>();
        assertEquals("mở " + M, press());
    }

    @Test public void holdAndDoublePressGoBackToo() throws Exception {
        set("mode", HOLD, MAPS); set("home", 2, MAPS);
        showing(full(9, M), full(5, "ban.do"), home(1));
        event("mode", 1); idle(700); event("mode", 2);
        assertEquals(Arrays.asList(5), moved);
        idle(5000); moved.clear();
        click("home"); click("home"); idle(1000);
        assertEquals(Arrays.asList(5), moved);
    }

    // ---------------- việc "Về app trước" ----------------

    static final String PREV = "app_truoc";

    String lastLogged() throws Exception {
        flushLog();
        return Config.lastResult(Config.readLog(app));
    }

    @Test public void previousAppIsTheOneSeenBefore() throws Exception {
        installWithProviders("ban.do", 0);
        set("mode", 1, PREV);
        showing(full(9, M), full(5, "ban.do"), full(3, "phim"), home(1));
        assertEquals("về 5", press());
        assertTrue(lastLogged(), lastLogged().contains("Nút MODE bấm 1 lần → Về "));
        showing(full(5, "ban.do"), full(9, M), full(3, "phim"), home(1));
        idle(1000);
        assertEquals("về 9", press()); // bấm nữa thì qua lại giữa hai app
    }

    @Test public void previousAppLooksPastTheHomeScreen() throws Exception {
        set("mode", 1, PREV);
        showing(full(9, M), home(1), full(5, "ban.do"));
        assertEquals("về 5", press());
        idle(1000);
        showing(home(1), full(5, "ban.do"), full(9, M)); // đang ở màn hình chính: app xem gần nhất
        assertEquals("về 5", press());
    }

    @Test public void withoutAnotherAppItGoesHomeAndAtHomeItSaysSo() throws Exception {
        set("mode", 1, PREV);
        showing(full(9, M), home(1));
        assertEquals("home:1", press());
        assertTrue(lastLogged(), lastLogged().endsWith("Nút MODE bấm 1 lần → Về màn hình chính"));
        idle(1000);
        showing(home(1));
        assertNull(ShadowToast.getLatestToast());
        assertEquals("", press());
        assertTrue(lastLogged(), lastLogged().endsWith("Nút MODE bấm 1 lần → chưa có app nào để về"));
        assertEquals("Chưa có app nào để về", ShadowToast.getTextOfLatestToast());
        idle(1000);
        showing(full(9, M)); // không thấy cả màn hình chính
        assertEquals("", press());
        idle(1000);
        stacks = null; // hỏi không được
        assertEquals("", press());
    }

    @Test public void previousAppSkipsWhatIsNotAnotherAppOnTheMainScreen() throws Exception {
        set("mode", 1, PREV);
        Object pip = stack(7, "phim", STANDARD, PINNED, 0, 0, "phim/phim.A");
        Object cluster = stack(8, "dong.ho", STANDARD, FULL, 2, 0, "dong.ho/dong.ho.A");
        Object other = stack(6, "nguoi.khac", STANDARD, FULL, 0, 10, "nguoi.khac/nguoi.khac.A");
        Object recents = stack(4, "he.thong", RECENTS, FULL, 0, 0, "he.thong/he.thong.A");
        showing(cluster, pip, full(9, M), full(11, M), other, recents, full(5, "ban.do"), home(1));
        assertEquals("về 5", press());
    }

    @Test public void hurriedPreviousPressesDoNotBounceBack() throws Exception {
        set("mode", 1, PREV);
        showing(full(9, M), full(5, "ban.do"), home(1));
        assertEquals("về 5", press());
        showing(full(5, "ban.do"), full(9, M), home(1));
        idle(200);
        assertEquals("về 5", press()); // tưởng chưa ăn nên bấm nữa
        idle(700);
        assertEquals("về 9", press());
    }

    @Test public void previousAppOnHoldNextToAnAppOnOnePress() throws Exception {
        set("mode", 1, MAPS); set("mode", HOLD, PREV);
        showing(full(5, "ban.do"), home(1));
        assertEquals("mở " + M, press());
        showing(full(9, M), full(5, "ban.do"), home(1));
        idle(100); moved.clear();
        event("mode", 1); idle(700); event("mode", 2); // khác cử chỉ thì không phải bấm đôi, về liền
        assertEquals(Arrays.asList(5), moved);
        assertTrue(lastLogged(), lastLogged().contains("Nút MODE giữ → Về "));
    }

    @Test public void reversingBlocksPreviousAppToo() throws Exception {
        set("mode", 1, PREV);
        showing(full(9, M), full(5, "ban.do"), home(1));
        Calls.canStart = false;
        assertEquals("", press());
        assertTrue(lastLogged(), lastLogged().endsWith("đang lùi xe, không mở app"));
    }

    @Test public void previousAppClosesTheCameraThatCoversTheApp() throws Exception {
        set("mode", 1, PREV);
        showing(full(9, M), full(5, "ban.do"), home(1));
        com.flyme.auto.keyserver.manager.AVMManager.shown = true;
        assertEquals("avm", press());
        assertTrue(lastLogged(), lastLogged().endsWith("Nút MODE bấm 1 lần → Mở / tắt camera 360"));
        com.flyme.auto.keyserver.manager.AVMManager.shown = false;
        idle(1000);
        assertEquals("về 5", press());
        com.flyme.auto.keyserver.manager.AVMManager.shown = true;
        Calls.canStart = false; // camera lùi thì không được tắt
        Calls.LOG.clear(); idle(1000);
        assertEquals("", press());
        assertTrue(Calls.LOG.toString(), Calls.LOG.isEmpty());
    }

    @Test public void keysWorkEvenWhenTheVersionCannotBeRead() throws Exception {
        shadowOf(app.getPackageManager()).getInternalMutablePackageInfo(app.getPackageName()); // có sẵn thì mới xóa được
        android.content.Context broken = new android.content.ContextWrapper(app) {
            @Override public android.content.pm.PackageManager getPackageManager() { throw new IllegalStateException("chưa sẵn sàng"); }
        };
        assertFalse(KeyHook.init(broken));
        set("mode", 1, "cam360");
        idle(3_000);
        event("mode", 1);
        assertTrue(Calls.LOG.toString(), Calls.LOG.contains("avm"));
    }

    @Test public void previousAppIsNotOfferedForStartUp() throws Exception {
        android.view.View root = open("Không mở gì").getWindow().getDecorView();
        tap(root, "Lúc máy lên");
        assertFalse(texts(dialog()).contains("Về app trước"));
        tap(root, "Đổi nguồn nhạc");
        tap(dialog(), "Về app trước");
        assertEquals(PREV, Config.get(app, "mode", 1));
        waitFor(root, "Về app trước");
    }

    // ---------------- tự mở app lúc máy lên ----------------

    static final String DONE = "sys.autokey.da_mo";

    static String done() throws Exception {
        return (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, DONE);
    }

    void booted(boolean yes) { org.robolectric.shadows.ShadowSystemProperties.override("sys.boot_completed", yes ? "1" : "0"); }

    String opened() {
        Intent i = shadowOf(app).getNextStartedActivity();
        return i == null ? null : i.getComponent().getPackageName();
    }

    /** Phần phím bắt đầu chạy khi máy mới bật được 30 giây. */
    void startEarly() throws Exception {
        long up = android.os.SystemClock.elapsedRealtime();
        assertTrue("đồng hồ giả đã chạy " + up, up < 200_000);
        assertFalse(KeyHook.init(app));
    }

    @Test public void chosenAppOpensOnceAfterTheMachineIsUp() throws Exception {
        Config.setStartApp(app, MAPS);
        booted(false); showing(home(1));
        startEarly();
        idle(40_000);
        assertNull(opened());
        booted(true);
        idle(2_000);
        assertNull(opened()); // máy vừa lên: chờ màn hình chính yên đã
        idle(3_000);
        assertEquals(M, opened());
        assertEquals("1", done());
        showing(full(9, M), home(1));
        idle(120_000); flushLog();
        assertNull(opened());
        String last = Config.lastResult(Config.readLog(app));
        assertTrue(last, last.contains(" Máy lên → "));
        assertFalse(KeyHook.init(app)); // phần phím chạy lại giữa chừng
        idle(60_000);
        assertNull(opened());
    }

    @Test public void nothingChosenOpensNothingEvenIfChosenLater() throws Exception {
        booted(true); showing(home(1));
        startEarly(); idle(10_000);
        assertNull(opened());
        assertEquals("1", done());
        Config.setStartApp(app, MAPS); // vừa chọn xong thì để lần sau
        assertFalse(KeyHook.init(app));
        idle(60_000);
        assertNull(opened());
    }

    @Test public void waitsForUnlockAndForTheRealHomeScreen() throws Exception {
        Config.setStartApp(app, MAPS);
        booted(true);
        unlocked(false);
        showing(stack(1, "com.android.settings", HOME_TYPE, FULL, 0, 0, "com.android.settings/com.android.settings.FallbackHome"));
        startEarly(); idle(20_000);
        assertNull(opened());
        unlocked(true);
        idle(20_000);
        assertNull(opened());
        showing(home(1));
        idle(5_000);
        assertEquals(M, opened());
    }

    @Test public void reversingOrWatchingTheCameraComesFirst() throws Exception {
        Config.setStartApp(app, MAPS);
        booted(true); showing(home(1));
        Calls.canStart = false;
        startEarly(); idle(60_000);
        assertNull(opened());
        assertEquals("", done());
        Calls.canStart = true;
        com.flyme.auto.keyserver.manager.AVMManager.shown = true;
        idle(60_000);
        assertNull(opened());
        com.flyme.auto.keyserver.manager.AVMManager.shown = false;
        idle(2_000);
        assertEquals(M, opened());
        flushLog();
        String log = Config.readLog(app);
        assertEquals(log, 2, log.split("Máy lên → chờ lùi xe hoặc tắt camera xong mới mở app").length); // ghi một lần thôi
        assertTrue(log, log.trim().split("\n")[log.trim().split("\n").length - 1].contains("Máy lên → Mở "));
    }

    @Test public void pressingAKeyFirstCancelsIt() throws Exception {
        Config.setStartApp(app, MAPS);
        set("mode", 1, "app:phim/phim.A");
        booted(true); showing(home(1));
        startEarly(); idle(1_000);
        event("mode", 1); event("mode", 2);
        assertEquals("phim", opened());
        idle(120_000);
        assertNull(opened());
        assertEquals("1", done());
    }

    @Test public void theCarsOwnHomeKeyCancelsItToo() throws Exception {
        Config.setStartApp(app, MAPS);
        booted(true); showing(home(1));
        startEarly(); idle(4_000);
        assertEquals(M, opened());
        event("home", 1); // chưa gán: xe về màn hình chính
        assertEquals(false, claims.get(0));
        idle(120_000);
        assertNull(opened()); // không mở đè lên lần nữa
    }

    @Test public void cameraKeyDoesNotCancelIt() throws Exception {
        Config.setStartApp(app, MAPS);
        set("mode", 1, "cam360");
        booted(true); showing(home(1));
        startEarly(); idle(1_000);
        event("mode", 1); event("mode", 2);
        com.flyme.auto.keyserver.manager.AVMManager.shown = true;
        idle(30_000);
        assertNull(opened());
        com.flyme.auto.keyserver.manager.AVMManager.shown = false;
        idle(2_000);
        assertEquals(M, opened());
    }

    @Test public void lateHomeScreenIsCoveredAgainOnlyOnce() throws Exception {
        Config.setStartApp(app, MAPS);
        booted(true); showing(home(1));
        startEarly(); idle(4_000);
        assertEquals(M, opened());
        idle(5_000); // màn hình chính lên trễ, vẫn đang đè
        assertEquals(M, opened());
        idle(120_000);
        assertNull(opened());
    }

    @Test public void keyPartRestartingLaterOpensNothing() throws Exception {
        Config.setStartApp(app, MAPS);
        booted(true); showing(home(1));
        idle(10 * 60_000);
        assertFalse(KeyHook.init(app));
        idle(60_000);
        assertNull(opened());
    }

    /** Đã báo cho phần tự cập nhật mấy lần là máy vừa thức dậy. */
    int updateCalls() {
        int n = 0;
        for (Intent i : shadowOf(app).getBroadcastIntents()) {
            if (i.getComponent() != null && i.getComponent().getClassName().equals(WakeReceiver.class.getName())) n++;
        }
        return n;
    }

    @Test public void wakingFromRealSleepOpensIt() throws Exception {
        Config.setStartApp(app, MAPS);
        booted(true); showing(home(1));
        startEarly(); idle(4_000);
        assertEquals(M, opened());
        showing(full(9, M), home(1)); idle(60_000);
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON)); idle(10_000);
        assertNull(opened()); // chỉ tắt rồi bật màn hình
        // Đồng hồ giả quên khoảng ngủ mỗi khi cho giờ trôi, nên báo sáng màn hình ngay lúc vừa thức.
        org.robolectric.shadows.ShadowSystemClock.simulateDeepSleep(Duration.ofSeconds(59));
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON)); idle(0); idle(10_000);
        assertNull(opened());
        assertEquals("ngủ ngắn thì không cài bản mới", 0, updateCalls());
        reset(Startup.class, "slept", 0L);
        org.robolectric.shadows.ShadowSystemClock.simulateDeepSleep(Duration.ofHours(9));
        idle(0);
        assertNull(opened()); // chưa sáng màn hình
        showing(full(5, "ban.do"), full(9, M), home(1));
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON)); idle(0);
        assertNull(opened()); // vừa sáng: chờ yên đã
        idle(3_000);
        assertEquals(M, opened());
        assertEquals("phải mở xong app đã", 0, updateCalls());
        idle(7_000);
        assertEquals(1, updateCalls());
        flushLog();
        String last = Config.lastResult(Config.readLog(app));
        assertTrue(last, last.contains(" Máy thức dậy → "));
        idle(60_000);
        reset(Startup.class, "slept", 0L);
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON)); idle(10_000);
        assertNull(opened());
        assertEquals(1, updateCalls());
    }

    @Test public void removedStartAppDoesNotCrash() throws Exception {
        Config.setStartApp(app, "app:com.gone/com.gone.Main");
        booted(true); showing(home(1));
        startEarly(); idle(60_000); flushLog();
        assertTrue(Config.readLog(app).contains("Máy lên → App đã gỡ (com.gone)"));
        set("mode", 1, "cam360");
        event("mode", 1);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
    }

    @Test public void startAppIsChosenOnTheScreen() throws Exception {
        installWithProviders("com.b", 0, "b.kho");
        android.view.View root = open("Không mở gì").getWindow().getDecorView();
        tap(root, "Lúc máy lên");
        List<String> shown = texts(dialog());
        assertEquals(Arrays.asList("Lúc máy lên", "Không mở gì", "✓",
                "Màn hình chính hiện vài giây là mở. Đang lùi thì lùi xong mới mở."), shown.subList(0, 4));
        Config.setStartApp(app, "app:com.b/com.b.Main");
        tap(root, "Lúc máy lên");
        tap(dialog(), "Không mở gì");
        assertEquals("khong", Config.startApp(app));
    }

    @Test public void holdIsChosenOnTheScreen() {
        android.view.View root = open("Giữ nút").getWindow().getDecorView();
        tap(root, "Giữ nút"); // thẻ đầu tiên là của GEELY
        List<String> shown = texts(dialog());
        assertTrue(shown.toString(), shown.containsAll(Arrays.asList("Nút GEELY  ·  giữ nút", "Không gán",
                "Giữ 0,7 giây. Gán ô này thì bấm 1 lần phải nhả tay ra mới làm.")));
        tap(dialog(), "Mở / tắt camera 360");
        assertEquals("cam360", Config.get(app, "home", HOLD));
        assertEquals("cam360", android.provider.Settings.Global.getString(app.getContentResolver(), "autokey_home_giu"));
        waitFor(root, "Mở / tắt camera 360");
    }

    // ---------------- bấm nút nào, chọn việc cho nút đó ----------------

    /** Phần phím đang chạy, màn hình AutoKey đang mở và đã hỏi thăm phần phím. */
    private SettingsActivity screen() {
        assertFalse(KeyHook.init(app));
        idle(3_000);
        SettingsActivity a = open("Cài đặt");
        idle(3_000);
        Calls.LOG.clear(); claims.clear();
        return a;
    }

    private static android.app.Dialog latest() { return org.robolectric.shadows.ShadowDialog.getLatestDialog(); }

    @Test public void pressingAButtonOpensItsOwnSlot() {
        android.view.View root = screen().getWindow().getDecorView();
        click("mode"); click("mode"); idle(1_500);
        assertEquals("Nút MODE  ·  bấm 2 lần", texts(dialog()).get(0));
        android.app.Dialog first = latest();
        click("home"); click("home"); click("home"); idle(1_500); // hộp đang mở mà bấm nút khác: đổi sang ô đó, không chồng hộp
        assertSame(first, latest());
        assertEquals("Nút GEELY  ·  bấm 3 lần", texts(dialog()).get(0));
        tap(dialog(), "Mở / tắt camera 360");
        assertEquals("cam360", Config.get(app, "home", 3));
        assertFalse(latest().isShowing());
        event("mode", 1); idle(800); event("mode", 2); idle(1_500);
        assertEquals("Nút MODE  ·  giữ nút", texts(dialog()).get(0));
        tap(dialog(), "Đóng");
        assertTrue("chọn thôi, chưa làm gì hết: " + Calls.LOG, Calls.LOG.isEmpty());
        assertFalse("nút đang chọn thì xe đừng làm việc của xe", claims.contains(false));
        click("home"); click("home"); click("home"); idle(1_500); // gán rồi thì bấm là chạy, để thử luôn
        assertEquals(Arrays.asList("avm"), Calls.LOG);
        assertFalse(latest().isShowing());
        assertTrue(texts(root).toString(), texts(root).contains("Mở / tắt camera 360"));
    }

    /** Bấm 1 lần thì ô nào cũng có việc sẵn của xe: cứ để nó làm, kẻo người ta bấm GEELY để thoát mà không thoát được. */
    @Test public void aSinglePressStillDoesTheCarsJob() {
        screen();
        click("home"); idle(1_500);
        assertEquals(Arrays.asList("home:1"), Calls.LOG);
        Calls.LOG.clear();
        click("mode"); idle(1_500);
        assertEquals(Arrays.asList("mode:1", "mode:2"), Calls.LOG);
        assertTrue(latest() == null || !latest().isShowing());
    }

    @Test public void leavingTheScreenGivesTheButtonsBack() {
        SettingsActivity a = screen();
        a.onPause(); idle(10);
        click("mode"); click("mode"); idle(1_500);
        assertEquals("nút chưa gán gì thì về xe liền", Arrays.asList(false, false, false, false), claims);
        assertTrue(latest() == null || !latest().isShowing());
        a.onResume(); idle(3_000); claims.clear();
        click("mode"); click("mode"); idle(1_500);
        assertEquals(Arrays.asList(true, true, true, true), claims);
        assertTrue(latest().isShowing());
    }

    /** Đang xem trang khác trong hộp Cài đặt mà lỡ tay bấm nút thì đừng giật sang chỗ khác. */
    @Test public void anOpenPageIsNotTakenAway() {
        SettingsActivity a = screen();
        tap(a.getWindow().getDecorView(), "Cài đặt"); tap(dialog(), "Nhịp bấm");
        click("mode"); click("mode"); idle(1_500);
        assertTrue(texts(dialog()).toString(), texts(dialog()).contains("Nhịp bấm 2–3 lần"));
        box().dismiss(); idle(1_000);
        tap(a.getWindow().getDecorView(), "Cài đặt"); // trang chỉ để xem thì nhường
        click("mode"); click("mode"); idle(1_500);
        assertEquals("Nút MODE  ·  bấm 2 lần", texts(dialog()).get(0));
    }

    /** App hay mở nằm hàng đầu, khỏi cuộn tìm. */
    @Test public void usualAppsComeFirst() throws Exception {
        installLauncherApp("ban.do", "Bản đồ"); installLauncherApp("am.nhac", "Âm nhạc"); installLauncherApp("com.google.android.youtube", "YouTube");
        SettingsActivity a = open("Chưa gán");
        a.onWindowFocusChanged(true);
        for (int i = 0; i < 200 && ((List<?>) field(a, "apps")).isEmpty(); i++) { Thread.sleep(20); idle(20); }
        tap(a.getWindow().getDecorView(), "Chưa gán");
        waitFor(dialog(), "Hay dùng");
        List<String> seen = texts(dialog());
        assertEquals("YouTube", seen.get(seen.indexOf("Hay dùng") + 1));
        assertEquals("Tất cả", seen.get(seen.indexOf("Hay dùng") + 2));
        waitFor(dialog(), "Bản đồ"); // mới dùng một app thì các app khác vẫn phải còn đó mà chọn
        android.view.View usual = find(dialog(), "YouTube"), row = (android.view.View) usual.getParent();
        assertEquals("hàng hay dùng cao đúng bằng một ô", usual.getHeight(), row.getHeight());
        tap(dialog(), "YouTube");
        assertEquals("app:com.google.android.youtube/com.google.android.youtube.Main", Config.get(app, "home", 2));
        assertFalse(latest().isShowing());
    }

    /** AutoKey chung mã với cả hệ thống, Android kể nó là "android": micro trục trặc thì đừng đổ cho "android" đang giữ. */
    @Test public void whoHoldsTheMicrophone() throws Exception {
        assertNull(Voice.listener(app));
        org.robolectric.shadows.ShadowAudioManager audio = shadowOf(app.getSystemService(android.media.AudioManager.class));
        android.media.AudioRecordingConfiguration mine = audio.createActiveRecordingConfiguration(1, 6, "android"), other = audio.createActiveRecordingConfiguration(2, 6, "tro.ly");
        java.lang.reflect.Field uid = android.media.AudioRecordingConfiguration.class.getDeclaredField("mClientUid");
        uid.setAccessible(true);
        uid.setInt(mine, android.os.Process.myUid());
        audio.setActiveRecordingConfigurations(Arrays.asList(mine), false);
        assertNull(Voice.listener(app));
        audio.setActiveRecordingConfigurations(Arrays.asList(mine, other), false);
        assertEquals("app khác", Voice.listener(app));
        installLauncherApp("tro.ly", "Trợ lý");
        shadowOf(app.getPackageManager()).getInternalMutablePackageInfo("tro.ly").applicationInfo.nonLocalizedLabel = "Trợ lý xe";
        shadowOf(app.getPackageManager()).setPackagesForUid(uid.getInt(other), "tro.ly");
        assertEquals("Trợ lý xe", Voice.listener(app));
    }

    /** Giọng máy to nhỏ: mặc định là To, chạm mức nào là nhớ mức đó và đọc thử liền. */
    @Test public void theVoiceCanBeMadeLouder() {
        assertEquals("To", Config.LOUDNESS[Config.loudness(app)]);
        settings("Giọng nói");
        SCREEN_STARTED.clear();
        float before = 0;
        for (String one : Config.LOUDNESS) {
            tap(dialog(), one);
            assertEquals(one, Config.LOUDNESS[Config.loudness(app)]);
            for (String other : Config.LOUDNESS) assertEquals(other, other.equals(one), find(dialog(), other).isSelected());
            assertTrue("mức sau phải to hơn mức trước", Config.gain(app) > before);
            before = Config.gain(app);
        }
        assertEquals(java.util.Collections.nCopies(4, "doc_thu vn.cockpit.keyhook.VoiceService u0"), SCREEN_STARTED);
        android.provider.Settings.Global.putInt(app.getContentResolver(), "autokey_giong_to", 99);
        assertEquals("giá trị bậy thì về mặc định", "To", Config.LOUDNESS[Config.loudness(app)]);
    }

    /** "Mày nói nhỏ quá": lên một mức mỗi lần nói, tới nấc cuối thì báo chứ không im. */
    @Test public void sayingItIsTooQuietRaisesTheVoice() {
        assertFalse(KeyHook.init(app));
        int[] after = {3, 3, 2, 1, 0, 0};
        String[] said = {Config.SAY_VOICE_UP, Config.SAY_VOICE_UP, Config.SAY_VOICE_DOWN, Config.SAY_VOICE_DOWN, Config.SAY_VOICE_DOWN, Config.SAY_VOICE_DOWN};
        for (int i = 0; i < said.length; i++) {
            said(said[i]); idle(300);
            assertEquals("lần " + i, after[i], Config.loudness(app));
        }
    }

    /** Câu mẫu không phải để ngắm: chạm vào là xe làm thử. */
    @Test public void sampleSentencesCanBeTapped() {
        Config.setVoiceState(app, Config.VOICE_READY);
        SettingsActivity a = open("Cài đặt");
        tap(a.getWindow().getDecorView(), "Cài đặt"); tap(dialog(), "Giọng nói");
        SCREEN_STARTED.clear(); ShadowToast.reset();
        tap(dialog(), "bật điều hòa");
        assertEquals("Phần xử lý phím chưa chạy", ShadowToast.getTextOfLatestToast());
        assertTrue(SCREEN_STARTED.isEmpty());
        assertFalse(KeyHook.init(app));
        idle(6_000);
        for (String one : new String[]{"bật điều hòa", "mở cửa sổ trời", "đóng hết kính rồi bật điều hòa", "mở YouTube"}) tap(dialog(), one);
        assertEquals(java.util.Collections.nCopies(4, "cau_san vn.cockpit.keyhook.VoiceService u0"), SCREEN_STARTED);
    }

    /** Câu mẫu nào cũng phải là câu máy hiểu, không thì chạm vào ra "chưa hiểu" thì kỳ. */
    @Test public void sampleSentencesAreUnderstood() {
        Config.setVoiceState(app, Config.VOICE_READY);
        List<Phrases.Command> known = PhrasesTest.commands();
        tap(open("Cài đặt").getWindow().getDecorView(), "Cài đặt"); tap(dialog(), "Giọng nói");
        List<String> seen = texts(dialog());
        int samples = 0;
        for (String one : seen) {
            if (!find(dialog(), one).hasOnClickListeners() || !one.equals(one.toLowerCase().replace("youtube", "YouTube"))) continue;
            if (one.length() < 3) continue;
            assertNotNull(one, Phrases.match(one, known));
            samples++;
        }
        assertEquals(seen.toString(), 19, samples);
    }

    // ---------------- ô thông báo ----------------

    @Test public void theBadgeSpeaksVietnameseAndOpensAutoKey() throws Exception {
        android.app.NotificationManager notes = app.getSystemService(android.app.NotificationManager.class);
        assertFalse("phần phím chưa đặt ô nào thì thôi", Badge.show(app));
        notes.createNotificationChannel(new android.app.NotificationChannel("com.flyme.auto.keyserver", "KeyServer", android.app.NotificationManager.IMPORTANCE_LOW));
        notes.notify(1023, new android.app.Notification.Builder(app, "com.flyme.auto.keyserver").setSmallIcon(android.R.drawable.ic_delete).build());
        assertTrue(Badge.show(app));
        assertEquals(1, notes.getActiveNotifications().length);
        android.app.Notification shown = notes.getActiveNotifications()[0].getNotification();
        assertEquals("AutoKey đang chạy", shown.extras.getString(android.app.Notification.EXTRA_TITLE));
        assertEquals("Chạm để chọn việc cho nút vô lăng", shown.extras.getString(android.app.Notification.EXTRA_TEXT));
        assertTrue((shown.flags & android.app.Notification.FLAG_ONGOING_EVENT) != 0); // chạm vào mở ra gì thì xem kich-ban-man-hinh.sh, Android giả không có getActivityAsUser
    }

    /** Những chữ đang hiện trên màn hình, từ trên xuống. */
    static List<String> texts(android.view.View v) {
        List<String> out = new ArrayList<>();
        if (v.getVisibility() != android.view.View.VISIBLE) return out;
        if (v instanceof android.widget.TextView) out.add(((android.widget.TextView) v).getText().toString());
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) out.addAll(texts(g.getChildAt(i)));
        }
        return out;
    }
}
