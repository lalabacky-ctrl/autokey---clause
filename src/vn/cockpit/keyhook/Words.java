package vn.cockpit.keyhook;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Câu trả lời của Gemini về từng khúc: trọn câu nào thì đưa ra đọc câu đó, khỏi chờ hết. */
final class Words {
    /** Có lệnh thì không đọc gì: phải chờ đủ rồi mới tính. */
    private static final Pattern TALK = Pattern.compile("\"lenh\"\\s*:\\s*\\[\\s*\\].*?\"noi\"\\s*:\\s*\"", Pattern.DOTALL);
    /** Có dặn tên, vai, văn phong thì cũng chờ: tên nghe lộn còn phải sửa rồi mới đọc. */
    private static final Pattern ORDERED = Pattern.compile("\"(?:ten|vai|giong)\"\\s*:\\s*\"[^\"]");
    private static final Pattern END = Pattern.compile("[.!?…]+(?=\\s)");
    /** Câu ngắn quá thì để dành đọc chung với câu sau. */
    private static final int SHORT = 14;
    private int taken;
    private boolean strange;

    /** @param json phần đã về @return mấy câu vừa trọn */
    List<String> more(String json) {
        String all = said(json);
        if (strange || all.length() <= taken) return Collections.emptyList();
        int end = taken;
        for (Matcher m = END.matcher(all); m.find(); ) if (m.end() - taken >= SHORT) end = m.end();
        return take(all, end);
    }

    /** Về đủ rồi. @param words trọn câu trả lời @return phần chưa đọc */
    List<String> rest(String words) {
        return strange || taken == 0 || taken >= words.length() ? Collections.<String>emptyList() : take(words, words.length());
    }

    /** Đã đưa ra câu nào chưa. */
    boolean begun() {
        return taken > 0;
    }

    private List<String> take(String all, int end) {
        if (end == taken) return Collections.emptyList();
        String part = all.substring(taken, end);
        if (taken == 0 && Gemini.unmarked(part)) { // viết không dấu thì phải hỏi lại, đừng đọc
            strange = true;
            return Collections.emptyList();
        }
        taken = end;
        return Speaker.sentences(part);
    }

    /** Phần "noi" đã về, rỗng nếu chưa tới hoặc câu này là lệnh. */
    static String said(String json) {
        Matcher m = TALK.matcher(json);
        if (!m.find() || ORDERED.matcher(m.group()).find()) return "";
        StringBuilder all = new StringBuilder();
        for (int i = m.end(); i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '"') break;
            if (c != '\\') {
                all.append(c);
                continue;
            }
            if (++i >= json.length()) break;
            c = json.charAt(i);
            if (c == 'u') {
                if (i + 4 >= json.length()) break;
                all.append((char) Integer.parseInt(json.substring(i + 1, i + 5), 16));
                i += 4;
            } else all.append(c == 'n' || c == 'r' || c == 't' ? ' ' : c);
        }
        return all.toString();
    }
}
