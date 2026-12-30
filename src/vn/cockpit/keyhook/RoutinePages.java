package vn.cockpit.keyhook;

import android.app.Dialog;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Hai trang "Câu của tôi" trong hộp ra lệnh giọng nói: danh sách, và trang sửa một câu. */
final class RoutinePages {
    private final SettingsActivity on;
    private final Dialog dialog;
    /** Về trang trước của danh sách. */
    private final Runnable back;
    /** Đang chọn việc cho một nút mà thêm câu mới: thêm xong là gán luôn cho nút đó. null là không phải. */
    private final Made made;

    interface Made {
        void made(Routines.Routine one);
    }

    RoutinePages(SettingsActivity on, Dialog dialog, Runnable back, Made made) {
        this.on = on;
        this.dialog = dialog;
        this.back = back;
        this.made = made;
    }

    /** Câu đang sửa, chưa lưu. */
    private static final class Draft {
        /** Tên cũ, null là câu mới. */
        final String before;
        String name;
        final List<Phrases.Command> jobs;

        Draft(String before, String name, List<Phrases.Command> jobs) {
            this.before = before;
            this.name = name;
            this.jobs = new ArrayList<>(jobs);
        }
    }

    // ---------------- danh sách ----------------

    void showAll() {
        LinearLayout box = on.column();
        List<Routines.Routine> all = Routines.all(on);
        if (all.isEmpty()) {
            TextView head = on.text(box, 22, SettingsActivity.TEXT);
            head.setText("Nói một câu, xe làm một loạt việc");
            head.setPadding(on.px(18), on.px(4), on.px(18), on.px(8));
        }
        for (final Routines.Routine one : all) row(box, one);
        TextView how = on.text(box, 17, SettingsActivity.MUTED);
        how.setLineSpacing(on.px(3), 1);
        how.setPadding(on.px(18), on.px(all.isEmpty() ? 0 : 10), on.px(18), on.px(14));
        String talk = Config.howToTalk(on);
        how.setText("Dạy bằng miệng: " + (talk == null ? "gọi giọng nói" : talk.substring(0, 1).toLowerCase() + talk.substring(1)) + " rồi nói “từ giờ tôi nói đi làm thì mở bản đồ, bật điều hòa rồi phát nhạc”. "
                + "Muốn bỏ thì nói “quên câu đi làm”.");
        LinearLayout inner = on.column();
        inner.setPadding(on.px(18), 0, on.px(18), 0);
        box.addView(inner);
        Wrap chips = on.chips(inner, "Có sẵn, chạm để thêm", WheelView.VOICE_COLOR);
        for (final Routines.Routine one : ready()) {
            boolean have = false;
            for (Routines.Routine mine : all) have |= Routines.same(mine.name, one.name);
            if (!have) on.tappable(on.chip(chips, one.name, WheelView.VOICE_COLOR), new View.OnClickListener() {
                @Override public void onClick(View v) { edit(new Draft(null, one.name, one.jobs)); }
            });
        }
        on.tappable(on.chip(chips, "+  Câu khác", WheelView.VOICE_COLOR), new View.OnClickListener() {
            @Override public void onClick(View v) { edit(new Draft(null, "", new ArrayList<Phrases.Command>())); }
        });
        on.show(dialog, "Câu của tôi", on.scrolling(box), 860, on.hint(all.isEmpty() || made != null ? "" : "Gán vào nút vô lăng cũng được: chạm ô của nút, câu của tôi nằm trong đó."), back);
    }

    /** Một câu: tên, các việc, và nút làm thử. Chạm vào để sửa. */
    private void row(LinearLayout box, final Routines.Routine one) {
        LinearLayout row = new LinearLayout(on);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(on.px(18), on.px(10), on.px(12), on.px(10));
        row.setBackground(on.ripple(on.rounded(0, 14, 0), 14));
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { edit(new Draft(one.name, one.name, one.jobs)); }
        });
        box.addView(row);
        LinearLayout words = on.column();
        row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView name = on.text(words, 20, SettingsActivity.TEXT), jobs = on.text(words, 15, SettingsActivity.MUTED);
        name.setText("“" + one.name + "”");
        jobs.setText(one.told());
        jobs.setSingleLine();
        jobs.setEllipsize(TextUtils.TruncateAt.END);
        on.ghost(row, "Làm thử", new View.OnClickListener() {
            @Override public void onClick(View v) { on.perform(one.action()); }
        }).setTextColor(SettingsActivity.OK);
    }

    // ---------------- sửa một câu ----------------

    private void edit(final Draft draft) {
        LinearLayout box = on.column();
        final EditText name = on.field(box, "Câu để nói, ví dụ: Đi làm", InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(Routines.MOST_NAME)});
        name.setText(draft.name);
        LinearLayout inner = on.column();
        inner.setPadding(on.px(18), on.px(6), on.px(18), 0);
        box.addView(inner);
        final Wrap chosen = on.chips(inner, "Xe sẽ làm lần lượt  ·  chạm để bỏ", SettingsActivity.OK);
        final Runnable refresh = new Runnable() {
            @Override public void run() { showJobs(chosen, draft, this); }
        };
        refresh.run();
        Adder adder = new Adder() {
            @Override public void add(Phrases.Command job) {
                put(draft, job);
                refresh.run();
            }
        };
        LinearLayout left = on.column(), right = (LinearLayout) on.halves(box, left).getChildAt(1);
        group(left, "Điều hòa, ghế, rèm", WheelView.MODE_COLOR, adder, Vehicle.power(true), Vehicle.temperature(22), Vehicle.temperature(24), Vehicle.temperature(26), Vehicle.fan(2), Vehicle.fan(5),
                Vehicle.insideAir(true), Vehicle.insideAir(false), Vehicle.seat(true, Vehicle.DRIVER_SEAT, true), Vehicle.glass(Vehicle.SHADE, 100), Vehicle.glass(Vehicle.SHADE, 0), Vehicle.power(false));
        group(left, "Kính, cửa sổ trời  ·  hỏi lại rồi mới làm", SettingsActivity.BAD, adder, Vehicle.glass(Vehicle.WINDOWS, 0), Vehicle.glass(Vehicle.ROOF, 0), Vehicle.glass(Vehicle.ROOF, 100), Vehicle.tilt(),
                Vehicle.glass(Vehicle.DRIVER, 100), Vehicle.glass(Vehicle.DRIVER, 50), Vehicle.glass(Vehicle.WINDOWS, 100));
        Wrap apps = on.chips(right, "App", WheelView.GEELY_COLOR);
        for (final SettingsActivity.App app : on.usual) on.tappable(on.chip(apps, app.label, WheelView.GEELY_COLOR), adding(adder, open(app)));
        on.tappable(on.chip(apps, "App khác  ›", WheelView.GEELY_COLOR), new View.OnClickListener() {
            @Override public void onClick(View v) {
                draft.name = name.getText().toString();
                chooseApp(draft);
            }
        });
        group(right, "Nhạc, màn hình", SettingsActivity.START_COLOR, adder, Config.SAY_PLAY, Config.SAY_PAUSE, Config.SAY_LOUDER, Config.SAY_QUIETER, Config.SAY_CAMERA_ON, Config.GO_HOME);
        LinearLayout actions = on.hint("");
        if (draft.before != null) on.ghost(actions, "Xóa câu này", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Routines.delete(on, new Routines.Routine(draft.before, draft.jobs));
                on.updateSlots();
                showAll();
            }
        }).setTextColor(SettingsActivity.BAD);
        on.ghost(actions, "Lưu", new View.OnClickListener() {
            @Override public void onClick(View v) {
                draft.name = name.getText().toString();
                save(draft);
            }
        }).setTextColor(SettingsActivity.OK);
        on.show(dialog, draft.before == null ? "Thêm câu" : "Sửa câu", on.scrolling(box), 1040, actions, new Runnable() {
            @Override public void run() { showAll(); }
        });
    }

    private interface Adder {
        void add(Phrases.Command job);
    }

    private static View.OnClickListener adding(final Adder adder, final Phrases.Command job) {
        return new View.OnClickListener() {
            @Override public void onClick(View v) { adder.add(job); }
        };
    }

    private void group(LinearLayout box, String name, int color, Adder adder, String... actions) {
        Wrap chips = on.chips(box, name, color);
        for (String action : actions) {
            Phrases.Command job = Phrases.job(action);
            on.tappable(on.chip(chips, job.title, color), adding(adder, job));
        }
    }

    private void showJobs(Wrap chosen, final Draft draft, final Runnable refresh) {
        chosen.removeAllViews();
        if (draft.jobs.isEmpty()) on.chip(chosen, "Chưa có việc nào, chạm ở dưới để thêm", SettingsActivity.FAINT);
        for (final Phrases.Command job : draft.jobs) on.tappable(on.chip(chosen, job.title + "   ✕", SettingsActivity.OK), new View.OnClickListener() {
            @Override public void onClick(View v) {
                draft.jobs.remove(job);
                refresh.run();
            }
        });
    }

    /** Hai việc trái nhau ("24°" rồi "26°", mở rồi đóng cùng một tấm kính) thì lấy việc sau, để đúng chỗ của việc trước. */
    private void put(Draft draft, Phrases.Command job) {
        for (int i = 0; i < draft.jobs.size(); i++) {
            if (!Routines.kind(draft.jobs.get(i).action).equals(Routines.kind(job.action))) continue;
            draft.jobs.set(i, job);
            return;
        }
        if (draft.jobs.size() < Phrases.MOST_JOBS) draft.jobs.add(job);
        else KeyHook.say(on.getApplicationContext(), "Một câu làm được nhiều nhất " + Phrases.MOST_JOBS + " việc");
    }

    private void chooseApp(final Draft draft) {
        on.show(dialog, "Mở app nào", on.appGrid(new SettingsActivity.Picked() {
            @Override public void at(SettingsActivity.App app) {
                put(draft, open(app));
                edit(draft);
            }
        }, ""), 860, null, new Runnable() {
            @Override public void run() { edit(draft); }
        });
    }

    private static Phrases.Command open(SettingsActivity.App app) {
        return new Phrases.Command(Config.APP_PREFIX + app.name.flattenToString(), "Mở " + app.label);
    }

    private void save(Draft draft) {
        String name = Routines.name(draft.name), problem = Routines.taken(name);
        if (problem == null && draft.jobs.isEmpty()) problem = "Chưa chọn việc nào";
        for (Routines.Routine have : Routines.all(on)) if (problem == null && Routines.same(have.name, name) && (draft.before == null || !Routines.same(draft.before, name))) problem = "Đã có câu “" + have.name + "”, đặt tên khác giúp";
        Routines.Routine one = new Routines.Routine(name, draft.jobs);
        if (problem == null && !Routines.save(on, draft.before, one)) problem = "Đủ " + Routines.MOST + " câu rồi, xóa bớt một câu đã";
        if (problem != null) {
            KeyHook.say(on.getApplicationContext(), problem);
            return;
        }
        on.updateSlots();
        if (draft.before == null && made != null) made.made(one);
        else showAll();
    }

    // ---------------- có sẵn ----------------

    /** Mấy câu ai cũng dùng được, chạm vào còn sửa lại theo ý mình. */
    private List<Routines.Routine> ready() {
        Phrases.Command map = null;
        for (String known : new String[]{"vietmap", "google.android.apps.maps", "waze"}) for (SettingsActivity.App app : on.apps) if (map == null && app.name.getPackageName().contains(known)) map = open(app);
        List<Routines.Routine> all = new ArrayList<>();
        all.add(ready("Đi làm", map, Vehicle.power(true), Vehicle.temperature(24), Config.SAY_PLAY));
        all.add(ready("Về nhà", map, Config.SAY_PLAY));
        all.add(ready("Trời mưa", null, Vehicle.glass(Vehicle.WINDOWS, 0), Vehicle.glass(Vehicle.ROOF, 0), Vehicle.insideAir(true), Vehicle.power(true)));
        all.add(ready("Hút thuốc", null, Vehicle.glass(Vehicle.DRIVER, 50), Vehicle.tilt(), Vehicle.insideAir(false)));
        all.add(ready("Nghỉ trưa", null, Config.SAY_PAUSE, Vehicle.temperature(26), Vehicle.fan(2), Vehicle.glass(Vehicle.SHADE, 0)));
        return all;
    }

    private static Routines.Routine ready(String name, Phrases.Command first, String... actions) {
        List<Phrases.Command> jobs = new ArrayList<>();
        if (first != null) jobs.add(first);
        for (String action : Arrays.asList(actions)) jobs.add(Phrases.job(action));
        return new Routines.Routine(name, jobs);
    }
}
