package vn.cockpit.keyhook;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Mở bài Lạc Trôi": tìm trên YouTube rồi mở thẳng video đầu tiên, vào là phát, khỏi chạm màn hình.
 *
 * Không tìm được video (YouTube đổi trang) thì mở trang kết quả ngay trong app YouTube, người ta chạm một cái.
 */
final class Songs {
    private static final String TAG = "AutoKey";
    /** Nói "mở nhạc" mà trong máy không có gì đang phát dở. */
    static final String ANYTHING = "nhạc trẻ hay nhất";
    private static final int CONNECT_MS = 4_000, READ_MS = 6_000, MOST = 4 * 1024 * 1024;
    /** Kết quả đầu tiên là video thật: quảng cáo mang tên khác. */
    private static final Pattern FIRST = Pattern.compile("\"videoRenderer\":\\{\"videoId\":\"([\\w-]{11})\"");
    private static final int FIRST_LENGTH = 45;
    /** Chỉ để bài thử đổi sang chỗ khác. */
    static String where = "https://www.youtube.com/results?sp=EgIQAQ%253D%253D&hl=vi&gl=VN&search_query="; // sp này là chỉ lấy video, bỏ kênh với danh sách

    private Songs() {
    }

    /** @return mã của video đầu tiên, null là trang không có video nào */
    static String find(String words) throws IOException {
        String fake = fake();
        if (fake != null) return fake;
        HttpURLConnection http = (HttpURLConnection) new URL(where + URLEncoder.encode(words, "UTF-8")).openConnection();
        try {
            http.setConnectTimeout(CONNECT_MS);
            http.setReadTimeout(READ_MS);
            http.setRequestProperty("User-Agent", "AutoKey");
            if (http.getResponseCode() != 200) return null;
            StringBuilder page = new StringBuilder();
            byte[] part = new byte[32 * 1024];
            try (InputStream in = http.getInputStream()) {
                for (int n; page.length() < MOST && (n = in.read(part)) > 0; ) {
                    int from = Math.max(0, page.length() - FIRST_LENGTH);
                    page.append(new String(part, 0, n, StandardCharsets.ISO_8859_1));
                    Matcher m = FIRST.matcher(page);
                    if (m.find(from)) return m.group(1); // thấy là thôi, khỏi tải hết trang
                }
            }
            return null;
        } finally {
            http.disconnect();
        }
    }

    /** Bản giả lập ghi sẵn mã video để thử, bản cho xe không có lớp này. */
    private static String fake() {
        try {
            return (String) Class.forName("vn.cockpit.keyhook.BaiGia").getDeclaredMethod("id").invoke(null);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** App YouTube trong máy, có nhiều bản thì lấy bản hay mở nhất. @return null là không có */
    static String player(Set<String> installed, Map<String, Long> used) {
        String best = null;
        boolean bestMusic = true;
        for (String name : installed) {
            String low = name.toLowerCase(Locale.ROOT);
            if (!low.contains("youtube") || low.matches(".*(?:kids|creator|studio|\\.tv|unplugged).*")) continue;
            boolean music = low.contains("music");
            if (best != null && (music && !bestMusic || music == bestMusic && time(used, name) <= time(used, best))) continue;
            best = name;
            bestMusic = music;
        }
        return best;
    }

    private static long time(Map<String, Long> used, String app) {
        Long ms = used.get(app);
        return ms == null ? 0 : ms;
    }

    /** Chờ YouTube phát lâu nhất chừng này. Đang phát bài cũ thì chừng SWAP_MS mới tính là bài mới. */
    private static final long PLAY_MS = 15_000, SWAP_MS = 2_000;

    /** Hỏi mạng nên phải gọi ở luồng phụ. Chờ tới lúc nghe được nhạc mới về. @return null là đang phát, còn lại là lý do không được */
    static String play(Context app, String words) throws ReflectiveOperationException {
        int user = KeyHook.currentUser();
        Set<String> installed = new LinkedHashSet<>();
        for (ResolveInfo r : KeyHook.asCurrentUser(app).getPackageManager().queryIntentActivities(Config.launcher(), Config.ANY_APP)) installed.add(r.activityInfo.packageName);
        String player = player(installed, Usual.used(app));
        if (player == null) return "Máy chưa có app YouTube";
        String id = null;
        try {
            id = find(words);
        } catch (IOException e) {
            Log.w(TAG, "không tìm được bài hát", e);
            if (Plain.NO_NET.equals(Plain.why(e))) return "Không có mạng, chưa mở nhạc được";
        }
        Log.i(TAG, "tìm “" + words + "”: " + id);
        if (!KeyHook.canStartApp()) return "Đang lùi xe, không mở app"; // tìm xong thì xe có khi đã vào số lùi
        boolean before = MediaKeys.playing(app, player);
        for (Intent one : ways(player, id, words)) {
            try {
                KeyHook.start(app, one.setPackage(player).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION), user);
                return id == null ? "Chạm một bài trên màn hình để phát" : sounds(app, player, before) ? null : "YouTube mở rồi mà chưa phát, mạng đang chậm";
            } catch (InterruptedException e) {
                return null;
            } catch (Exception e) {
                Log.w(TAG, player + " không nhận " + one, e);
            }
        }
        return "YouTube không nhận lệnh mở bài";
    }

    private static boolean sounds(Context app, String player, boolean before) throws InterruptedException {
        long begun = SystemClock.uptimeMillis();
        Thread.sleep(before ? SWAP_MS : 0);
        while (!MediaKeys.playing(app, player)) {
            if (SystemClock.uptimeMillis() - begun > PLAY_MS) return false;
            Thread.sleep(200);
        }
        return true;
    }

    /** Các cách mở, cách trước không được thì tới cách sau. */
    static Intent[] ways(String player, String id, String words) {
        Intent results = new Intent(Intent.ACTION_SEARCH).putExtra("query", words);
        if (id == null) return new Intent[]{results};
        Intent page = new Intent(Intent.ACTION_VIEW, Uri.parse("https://" + (player.toLowerCase(Locale.ROOT).contains("music") ? "music" : "www") + ".youtube.com/watch?v=" + id));
        return player.toLowerCase(Locale.ROOT).contains("music") ? new Intent[]{page, results} : new Intent[]{new Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:" + id)), page, results};
    }
}
