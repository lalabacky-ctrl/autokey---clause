package vn.cockpit.keyhook;

import android.util.Log;

import java.util.Arrays;
import java.util.List;

/** Hỏi nhiều nơi cùng lúc, nơi nào có câu đầu tiên trước thì nghe trọn nơi đó, không trộn lời hai bên. */
final class Race {
    interface Lane {
        Gemini.Answer ask(int lane, Gemini.Hearer mine) throws Exception;
    }

    /** Không nơi nào trả lời được. */
    static final class Lost extends Exception {
        final List<Exception> why;

        Lost(Exception[] why) {
            this.why = Arrays.asList(why);
        }
    }

    private final Gemini.Hearer hearer;
    private final Exception[] why;
    private int winner = -1, left;
    private Gemini.Answer answer;
    private Exception broken;

    private Race(int lanes, Gemini.Hearer hearer) {
        this.hearer = hearer;
        why = new Exception[lanes];
        left = lanes;
    }

    /** @param hearer nghe từng câu của nơi thắng, null là chỉ cần câu trả lời trọn */
    static Gemini.Answer run(int lanes, Gemini.Hearer hearer, final Lane lane) throws Lost, InterruptedException {
        final Race race = new Race(lanes, hearer);
        for (int i = 0; i < lanes; i++) {
            final int me = i;
            new Thread("hoi-gemini-" + i) {
                @Override public void run() { race.run(me, lane); }
            }.start();
        }
        return race.result();
    }

    /** Nơi thua cứ để đọc cho hết rồi bỏ: cắt ngang thì mất đường dây đã nối, câu sau phải nối lại. */
    private void run(final int me, Lane lane) {
        final boolean[] odd = {false};
        try {
            Gemini.Answer got = lane.ask(me, hearer == null ? null : new Gemini.Hearer() {
                @Override public void said(String sentence) {
                    if (Gemini.unmarked(sentence)) odd[0] |= !won(me);
                    if (!odd[0] && claim(me)) hearer.said(sentence);
                }
            });
            if (!won(me) && (odd[0] || Gemini.unmarked(got.words))) throw new java.io.IOException("viết không dấu");
            end(me, got, null);
        } catch (Exception e) {
            end(me, null, e);
        }
    }

    private synchronized boolean won(int me) {
        return winner == me;
    }

    private synchronized boolean claim(int me) {
        if (winner < 0) {
            winner = me;
            Log.i("AutoKey", "Gemini: mẫu " + (me + 1) + " trả lời trước");
        }
        return winner == me;
    }

    private synchronized void end(int me, Gemini.Answer got, Exception e) {
        left--;
        why[me] = e;
        if (got != null && claim(me)) answer = got;
        else if (e != null && winner == me) broken = e;
        notifyAll();
    }

    private synchronized Gemini.Answer result() throws Lost, InterruptedException {
        while (answer == null && broken == null && !(winner < 0 && left == 0)) wait();
        if (answer != null) return answer;
        throw new Lost(why.clone());
    }
}
