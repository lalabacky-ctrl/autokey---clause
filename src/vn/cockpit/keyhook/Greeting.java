package vn.cockpit.keyhook;

import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/** Lời chào lúc lên xe. Không dùng gì của Android để chạy thử được trên máy tính. */
final class Greeting {
    /** Năm nhỏ hơn mức này là máy vừa lên, đồng hồ chưa chỉnh: đừng nói sáng hay tối. */
    private static final int KNOWN_YEAR = 2025;
    private static final int MOST_SENTENCES = 2;

    private Greeting() {
    }

    /** @return "sáng", "trưa", "chiều", "tối", rỗng nếu đồng hồ chưa đúng */
    static String partOfDay(Date now) {
        Calendar c = Calendar.getInstance();
        c.setTime(now);
        int hour = c.get(Calendar.HOUR_OF_DAY);
        return c.get(Calendar.YEAR) < KNOWN_YEAR ? "" : hour >= 4 && hour < 11 ? "sáng" : hour >= 11 && hour < 14 ? "trưa" : hour >= 14 && hour < 18 ? "chiều" : "tối";
    }

    /** Câu có sẵn. Không có nhiệt độ thì câu này có bản đọc sẵn trong APK. */
    static String plain(String part, String degrees) {
        String wish = "chúc đi đường bình an.", hello = part.isEmpty() ? "" : "Chào buổi " + part + ", ";
        if (degrees != null) hello = (hello.isEmpty() ? "Chào bạn, " : hello) + "ngoài trời " + degrees + " độ, ";
        return hello.isEmpty() ? "Chúc đi đường bình an." : hello + wish;
    }

    /** Lời nhờ Gemini chào. */
    static String wanted(String part, String degrees) {
        return "(Đây là lời máy nhắc, không phải người lái nói.) Người lái vừa lên xe" + (part.isEmpty() ? "" : ", đang là buổi " + part) + (degrees == null ? "" : ", ngoài trời " + degrees + " độ")
                + ". Bạn chủ động chào một câu thật ngắn, đúng tên, đúng vai, đúng cách xưng hô của bạn" + (degrees == null ? "" : ", có nhắc nhiệt độ ngoài trời") + ". Không hỏi lại, không rủ rê gì. Để \"lenh\" rỗng.";
    }

    /** Dặn một câu mà nó nói dài thì lấy khúc đầu. */
    static List<String> trimmed(String words) {
        List<String> all = Speaker.sentences(words);
        return all.size() > MOST_SENTENCES ? Collections.unmodifiableList(all.subList(0, MOST_SENTENCES)) : all;
    }
}
