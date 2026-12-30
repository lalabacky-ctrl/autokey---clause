package vn.cockpit.keyhook;

import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** App hay dùng: xếp theo thời gian mở trong hai tuần gần đây, thiếu thì thêm mấy app người ta hay gán cho nút. */
final class Usual {
    static final int MOST = 5;
    private static final long DAYS_MS = 14 * 24 * 3_600_000L, ENOUGH_MS = 3 * 60_000;
    /** Có chữ này trong tên gói thì là app người ta hay gán, đứng trước là hay hơn. */
    private static final String[] KNOWN = {"android.youtube", "vietmap", "google.android.apps.maps", "spotify", "zing.mp3", "waze", "carplay", "youtube.music", "zalo", "tiktok", "trill", "chrome"};

    private Usual() {
    }

    /** @return gói nào mở bao lâu (ms), rỗng là máy không cho biết. Đọc file nên gọi ở luồng phụ */
    static Map<String, Long> used(Context c) {
        Map<String, Long> all = new HashMap<>();
        try {
            long now = System.currentTimeMillis();
            for (UsageStats one : c.getSystemService(UsageStatsManager.class).queryAndAggregateUsageStats(now - DAYS_MS, now).values()) all.put(one.getPackageName(), one.getTotalTimeInForeground());
        } catch (RuntimeException e) {
            Log.w("AutoKey", "không hỏi được app hay dùng", e);
        }
        return all;
    }

    /** @return các gói hay dùng, nhiều nhất MOST gói */
    static List<String> pick(Collection<String> installed, final Map<String, Long> used) {
        LinkedHashSet<String> all = new LinkedHashSet<>();
        List<String> often = new ArrayList<>();
        for (String one : installed) if (time(used, one) >= ENOUGH_MS) often.add(one);
        Collections.sort(often, new Comparator<String>() {
            @Override public int compare(String a, String b) { return Long.compare(time(used, b), time(used, a)); }
        });
        all.addAll(often);
        for (String known : KNOWN) for (String one : installed) if (one.contains(known)) all.add(one);
        List<String> first = new ArrayList<>(all);
        return first.size() > MOST ? new ArrayList<>(first.subList(0, MOST)) : first;
    }

    private static long time(Map<String, Long> used, String app) {
        Long ms = used.get(app);
        return ms == null ? 0 : ms;
    }
}
