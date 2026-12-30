package vn.cockpit.keyhook;

import android.content.Context;
import android.net.Uri;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Câu tự đặt: một câu nói, hay một nút, làm nhiều việc. "Đi làm" là mở bản đồ, bật điều hòa, phát nhạc.
 * Dạy bằng miệng hoặc chọn trong màn hình AutoKey. Gán cho nút thì việc của nút là "cau:Đi làm".
 */
final class Routines {
    static final String PREFIX = "cau:";
    static final int MOST = 20, MOST_NAME = 30;
    private static final String SAVED = "autokey_cau";

    static final class Routine {
        final String name;
        /** Các việc, theo thứ tự. Chỉ dùng action với title của từng việc. */
        final List<Phrases.Command> jobs;

        Routine(String name, List<Phrases.Command> jobs) {
            this.name = name;
            this.jobs = jobs;
        }

        String action() {
            return PREFIX + name;
        }

        List<String> actions() {
            List<String> all = new ArrayList<>();
            for (Phrases.Command c : jobs) all.add(c.action);
            return all;
        }

        /** "Mở Bản đồ, bật điều hòa, phát nhạc". */
        String told() {
            List<String> titles = new ArrayList<>();
            for (Phrases.Command c : jobs) titles.add(c.title);
            return titles.isEmpty() ? "" : Phrases.join(titles);
        }

        Phrases.Command command() {
            return new Phrases.Command(action(), name, name);
        }
    }

    private Routines() {
    }

    static Uri uri() {
        return Settings.Global.getUriFor(SAVED);
    }

    static List<Routine> all(Context c) {
        List<Routine> all = new ArrayList<>();
        String saved = Settings.Global.getString(c.getContentResolver(), SAVED);
        if (saved == null || saved.isEmpty()) return all;
        try {
            JSONArray list = new JSONArray(saved);
            for (int i = 0; i < list.length(); i++) {
                JSONObject one = list.getJSONObject(i);
                JSONArray jobs = one.getJSONArray("viec");
                List<Phrases.Command> commands = new ArrayList<>();
                for (int j = 0; j < jobs.length(); j++) commands.add(new Phrases.Command(jobs.getJSONArray(j).getString(0), jobs.getJSONArray(j).getString(1)));
                all.add(new Routine(one.getString("ten"), commands));
            }
        } catch (JSONException e) {
            Log.w("AutoKey", "danh sách câu tự đặt bị hỏng", e);
        }
        return all;
    }

    /** @return null nếu đã xóa */
    static Routine find(Context c, String action) {
        for (Routine r : all(c)) if (r.action().equals(action)) return r;
        return null;
    }

    /** Trùng tên thì thay câu cũ. @param before tên cũ, null là câu mới. @return false là đã đủ số câu */
    static boolean save(Context c, String before, Routine routine) {
        List<Routine> all = all(c);
        int at = all.size();
        for (int i = all.size() - 1; i >= 0; i--) {
            if (!same(all.get(i).name, routine.name) && (before == null || !same(all.get(i).name, before))) continue;
            all.remove(i);
            at = i;
        }
        if (all.size() >= MOST) return false;
        all.add(at, routine);
        write(c, all);
        if (before != null && !before.equals(routine.name)) moveButtons(c, PREFIX + before, routine.action());
        return true;
    }

    static void delete(Context c, Routine routine) {
        List<Routine> all = all(c);
        for (int i = all.size() - 1; i >= 0; i--) if (same(all.get(i).name, routine.name)) all.remove(i);
        write(c, all);
    }

    /** Đổi tên câu thì nút nào đang gán câu đó cũng theo tên mới. */
    private static void moveButtons(Context c, String from, String to) {
        for (String key : Config.ASSIGNABLE) for (int n : Config.SLOTS) if (from.equals(Config.get(c, key, n))) Config.set(c, key, n, to);
    }

    private static void write(Context c, List<Routine> all) {
        JSONArray list = new JSONArray();
        try {
            for (Routine r : all) {
                JSONArray jobs = new JSONArray();
                for (Phrases.Command job : r.jobs) jobs.put(new JSONArray().put(job.action).put(job.title));
                list.put(new JSONObject().put("ten", r.name).put("viec", jobs));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e); // toàn là chữ, không thể xảy ra
        }
        Settings.Global.putString(c.getContentResolver(), SAVED, list.toString());
    }

    static boolean same(String a, String b) {
        return Phrases.bare(a).equals(Phrases.bare(b));
    }

    /** "đi làm" thành "Đi làm", gọn trong một dòng. */
    static String name(String said) {
        String one = Config.tidy(said, MOST_NAME);
        return one.isEmpty() ? "" : one.substring(0, 1).toUpperCase(Locale.ROOT) + one.substring(1);
    }

    /** Hai việc cùng loại thì cái sau thay cái trước: "24°" với "26°", mở với đóng cùng một tấm kính. */
    static String kind(String action) {
        if (Config.SAY_PLAY.equals(action) || Config.SAY_PAUSE.equals(action)) return "nhac";
        if (action.equals(Vehicle.tilt())) return kind(Vehicle.glass(Vehicle.ROOF, 0));
        return action.startsWith(Vehicle.PREFIX) ? action.replaceFirst("[=:-]*\\d+$", "") : action;
    }

    // ---------------- dạy bằng miệng ----------------

    private static final String WHO = "(?:(?:tao|tôi|tui|mình|anh|em|chị|tớ|ba|mẹ|bố|con|ông|bà|cô|chú|bác) )?";
    /** "Từ giờ tao nói đi làm thì...", "khi anh nói về nhà là...". */
    private static final Pattern BEGINS = Pattern.compile("(?:^|.* )(?:từ giờ|từ nay|từ bây giờ|sau này|lần sau|mai mốt|mỗi khi|khi nào|khi|hễ|nếu|lúc nào|mỗi lần) (?:(?:mà|cứ|hễ|khi|nếu|nghe) )*" + WHO + "(?:mà )?(?:nói|bảo|kêu|hô)(?: |$)(?:câu |là )?(.*)"),
            TEACH = Pattern.compile("(?:^|.*? )(?:nói|bảo|kêu|hô) (?:câu |là )?(.+?) (?:thì|là|nghĩa là|tức là) (?:(?:mày|em|máy|xe|nhớ|hãy|cứ|phải|giúp|làm ơn|tự|tự động) )*(.+)"),
            /** "Từ giờ nói chuyện thì xưng em" là dặn Gemini, "khi nào nói xong thì mở nhạc" là chuyện thường. */
            NOT_NAME = Pattern.compile("(?:chuyện|xong|gì)(?: .*)?|(?:rồi|hết|vậy|thế|sao|to|nhỏ|chậm|nhanh)(?: (?:lại|lên|thôi|hơn|quá|nữa|câu|lời|rồi|đi))*"),
            FORGET = Pattern.compile("(?!.*(?:đừng|không|chưa|chớ) )(?:.* )?(?:quên|xóa|xoá|bỏ) (?:giúp |giùm |cái )*câu (.+?)(?: (?:đi|nha|nhé|giúp|giùm|dùm|luôn|cho|tôi|tao|anh|em))*");

    /** Đang dạy câu mới: còn kể dài, đừng vội ngắt. */
    static boolean teaching(String heard) {
        return BEGINS.matcher(heard).matches();
    }

    /** Điều vừa được dạy. */
    static final class Lesson {
        /** Câu mới, null là chưa hiểu hết. */
        final Routine routine;
        final String problem, more;
        /** Tên câu, và khúc kể việc: chưa hiểu thì còn nhờ Gemini đoán được. */
        final String name, list;

        private Lesson(Routine routine, String problem, String more, String name, String list) {
            this.routine = routine;
            this.problem = problem;
            this.more = more;
            this.name = name;
            this.list = list;
        }

        /** Gemini đoán ra mấy việc này. @return null nếu vẫn chưa hiểu */
        Lesson with(List<Phrases.Command> jobs) {
            return jobs == null || jobs.isEmpty() ? null : lesson(name, list, jobs);
        }
    }

    /** @return null nếu câu này không phải là dạy */
    static Lesson learn(String heard, List<Phrases.Command> commands) {
        Matcher begins = BEGINS.matcher(heard), teach = TEACH.matcher(heard);
        boolean sure = begins.matches();
        String[] unknown = new String[1];
        if (!teach.matches()) return sure ? hurried(begins.group(1).split(" "), commands) : null;
        String said = teach.group(1), list = teach.group(2);
        if (NOT_NAME.matcher(said).matches()) return null;
        List<Phrases.Command> jobs = Phrases.jobs(list, commands, unknown);
        if (jobs != null) return jobs.isEmpty() ? null : lesson(said, list, jobs);
        return sure ? new Lesson(null, "Chưa hiểu “" + unknown[0] + "”", "Nói lại cả câu giúp, từng việc một.", said, list) : null; // "tao nói mày thì mày làm" là chuyện thường
    }

    /** Nói lướt, không nghe ra chữ "thì": tên câu hết ở chỗ bắt đầu kể việc. */
    private static Lesson hurried(String[] said, List<Phrases.Command> commands) {
        for (int i = 1; i < said.length; i++) {
            String name = String.join(" ", Arrays.copyOf(said, i)), list = String.join(" ", Arrays.copyOfRange(said, i, said.length));
            if (NOT_NAME.matcher(name).matches()) return null;
            List<Phrases.Command> jobs = Phrases.jobs(list, commands, new String[1]);
            if (jobs != null && !jobs.isEmpty()) return lesson(name, list, jobs);
        }
        return null;
    }

    private static Lesson lesson(String said, String list, List<Phrases.Command> jobs) {
        String name = name(said), taken = taken(name);
        if (taken != null) return new Lesson(null, taken, "Chọn câu khác giúp.", said, "");
        if (jobs.size() > Phrases.MOST_JOBS) return new Lesson(null, "Nhiều việc quá", "Một câu làm được nhiều nhất " + Phrases.MOST_JOBS + " việc.", said, "");
        return new Lesson(new Routine(name, jobs), null, null, said, list);
    }

    /** Trả lời "không" thì có nhiều kiểu, nhưng "đi làm thôi", "không mưa" là câu đặt được. */
    private static final Pattern REFUSAL = Pattern.compile("(?:(?:không|thôi|đừng|dừng|hủy|huỷ|khỏi|khoan|để yên)(?: (?:cần|khỏi|đừng|mở|đóng|đi|nha|nhé|lại|luôn|em))*)");

    /** Câu này máy đang dùng để hỏi đáp, đặt lại là rối. @return lời báo, null là đặt được */
    static String taken(String name) {
        Phrases.Command c = Phrases.match(name, Phrases.builtIn());
        boolean answer = c != null && Config.NONE.equals(c.action) || Phrases.reply(name, "Mở nha?") == Phrases.YES || REFUSAL.matcher(name.toLowerCase(Locale.ROOT)).matches();
        return name.isEmpty() ? "Chưa có tên" : answer ? "“" + name + "” thì máy đang dùng rồi" : null;
    }

    /** "Quên câu đi làm đi". @return tên câu, null nếu không phải bảo quên */
    static String forgets(String heard) {
        Matcher m = FORGET.matcher(heard);
        return m.matches() ? m.group(1) : null;
    }

    /** Câu nào tên giống vậy, null là không có. */
    static Routine named(Context c, String name) {
        List<Phrases.Command> names = new ArrayList<>();
        for (Routine r : all(c)) names.add(r.command());
        Phrases.Command found = Phrases.match(name, names);
        return found == null ? null : find(c, found.action);
    }
}
