package vn.cockpit.keyhook;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.SystemClock;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Đọc câu trả lời của Gemini ra loa. Vừa đọc câu này vừa chuẩn bị câu sau, khỏi chờ xong cả đoạn. */
final class Speaker {
    /** Giọng đọc. */
    interface Reader {
        /** Số mẫu mỗi giây. */
        int rate();

        /** @return các mẫu tiếng từ -1 tới 1 */
        float[] read(String sentence);

        /** Trả bộ nhớ lại, không đọc nữa. */
        default void close() { }
    }

    interface Listener {
        boolean stopped();

        /** App khác đang nói chen vào, như chỉ đường: ngưng, chờ nó nói xong. */
        boolean cutIn();

        /** Bắt đầu đọc câu này. */
        void reading(String sentence);

        /** Tiếng đang to chừng nào, từ 0 tới 1, để vẽ. */
        void level(float level);

        /** Đọc to gấp mấy lần giọng gốc, theo mức chủ xe chọn. */
        float gain();
    }

    /** Câu ngắn hơn chừng này thì đọc chung với câu sau, dài hơn chừng này thì ngắt ở dấu phẩy. */
    private static final int SHORT = 14, LONG = 110;
    /** Dài tới đâu cũng chỉ đọc chừng này chữ. */
    private static final int MOST = 1_200;
    /** Đọc xong mà loa còn vang thì khoan mở micro. */
    private static final int TAIL_MS = 150;
    /** Loa đứng im chừng này là hỏng: thôi, đừng chờ mãi. */
    private static final int STUCK_MS = 3_000;

    private static final class Piece {
        final String words;
        final float[] samples;

        Piece(String words, float[] samples) {
            this.words = words;
            this.samples = samples;
        }
    }

    private static final Piece END = new Piece("", null);

    private Speaker() {
    }

    /** Chữ để đọc: bỏ biểu tượng mặt cười, dấu trang trí và đường dẫn. */
    static String clean(String text) {
        String s = text.replaceAll("https?://\\S+", " ").replaceAll("°(?: ?C\\b)?", " độ ").replaceAll("[\\p{So}\\p{Sk}\\p{Cn}\\p{Co}\\p{Cs}\\x{FE0F}\\x{200D}*_#`~|<>\\[\\]{}]", " ")
                .replaceAll("[^\\u0000-\\uFFFF]", " ").replaceAll("\\s+([,.!?…:;])", "$1").replaceAll("\\s+", " ").trim();
        return s.length() <= MOST ? s : s.substring(0, s.lastIndexOf(' ', MOST));
    }

    /** Tên nước ngoài thì giọng đọc đánh vần từng chữ, nghe không ra gì: đổi sang cách người mình hay đọc. Trên thẻ vẫn hiện chữ gốc. */
    private static final Map<String, String> SPOKEN = new HashMap<>();

    static {
        for (String one : ("youtube=diu túp,google=gu gồ,maps=máp,map=máp,zalo=da lô,facebook=phây búc,gemini=giem mi nai,spotify=xì po ti phai,tiktok=tích tóc,netflix=nét phờ lích,"
                + "wifi=quai phai,wi-fi=quai phai,bluetooth=blu tút,gps=di pi ét,AI=ây ai,ok=ô kê,okay=ô kê,oke=ô kê,okie=ô kê,camera=ca mê ra,video=vi đê ô,karaoke=ca ra ô kê,"
                + "podcast=pót cát,playlist=lây lít,album=an bum,mv=em vi,dj=đi giây,remix=ri mích,rap=ráp,pop=póp,ballad=ba lát,bolero=bô lê rô,acoustic=ơ cút tích,radio=ra đi ô,"
                + "tv=ti vi,show=sô,live=lai,game=ghêm,chill=chiu,hot=hót,top=tốp,trend=tren,stress=xì trét,cool=cun,coffee=cà phê,cafe=cà phê,pizza=pi da,hello=hê lô,bye=bai,"
                + "sorry=xo ri,link=linh,web=goép,file=phai,app=áp,email=i meo,internet=in tơ nét,online=on lai,android=an đờ roi,iphone=ai phôn,siri=xi ri,chatgpt=chát gi pi ti,"
                + "coolray=cun rây,geely=di li,autokey=ô tô ki,vinfast=vin phát,suv=ét u vê,taxi=tắc xi,km=ki lô mét,km/h=ki lô mét trên giờ,kg=ki lô gam,"
                + "tphcm=thành phố Hồ Chí Minh,tp.hcm=thành phố Hồ Chí Minh").split(",")) SPOKEN.put(one.split("=")[0], one.split("=")[1]);
    }

    private static final Pattern WORD = Pattern.compile("(?i)km/h|wi-fi|tp\\.hcm|\\p{L}[\\p{L}\\p{N}]*");

    static String spoken(String sentence) {
        String s = sentence.replaceAll("(?<=\\d) ?h(?=\\d)", " giờ ").replaceAll("(?<=\\d) ?h\\b", " giờ").replaceAll("(?<=\\d)(?=\\p{L})", " "); // "14h30", "25km"
        StringBuilder all = new StringBuilder();
        int from = 0;
        for (Matcher m = WORD.matcher(s); m.find(); from = m.end()) {
            String word = m.group(), low = word.toLowerCase(Locale.ROOT);
            all.append(s, from, m.start()).append(SPOKEN.containsKey(word) ? SPOKEN.get(word) : SPOKEN.containsKey(low) ? SPOKEN.get(low) : word);
        }
        return all.append(s.substring(from)).toString();
    }

    static List<String> sentences(String text) {
        List<String> all = new ArrayList<>();
        StringBuilder now = new StringBuilder();
        for (String part : clean(text).split("(?<=[.!?…;:])\\s+")) {
            for (String bit : part.length() > LONG ? part.split("(?<=,)\\s+") : new String[]{part}) {
                if (now.length() > 0 && now.length() + bit.length() > LONG) flush(now, all);
                if (now.length() > 0) now.append(' ');
                now.append(bit);
            }
            if (now.length() >= SHORT) flush(now, all);
        }
        flush(now, all);
        return all;
    }

    private static void flush(StringBuilder now, List<String> all) {
        String s = now.toString().trim();
        now.setLength(0);
        if (s.matches(".*[\\p{L}\\p{N}].*")) all.add(s);
    }

    /** Đọc xong hoặc bị bấm thôi mới trở về. @param other luồng để phát tiếng, khác luồng đang gọi */
    static void say(final Reader voice, List<String> sentences, ExecutorService other, final Listener listener) throws IOException, InterruptedException {
        final Iterator<String> all = sentences.iterator();
        say(voice, new Source() {
            @Override public String next() { return all.hasNext() ? all.next() : null; }
        }, other, listener);
    }

    /** Đưa từng câu để đọc. */
    interface Source {
        /** Chưa có câu kế thì chờ. @return null là hết */
        String next() throws InterruptedException;
    }

    static void say(final Reader voice, Source sentences, ExecutorService other, final Listener listener) throws IOException, InterruptedException {
        final BlockingQueue<Piece> ready = new LinkedBlockingQueue<>();
        final int rate = voice.rate();
        Future<?> playing = other.submit(new java.util.concurrent.Callable<Void>() {
            @Override public Void call() throws Exception {
                play(rate, ready, listener);
                return null;
            }
        });
        try {
            for (String one; (one = sentences.next()) != null; ) {
                if (listener.stopped() || playing.isDone()) break;
                ready.add(new Piece(one, voice.read(spoken(one))));
            }
        } finally {
            ready.add(END);
        }
        try {
            playing.get();
        } catch (ExecutionException e) {
            Throwable why = e.getCause();
            throw why instanceof Plain.Told ? (Plain.Told) why : new Plain.Told("không phát được tiếng", why);
        }
    }

    /** Phát một câu đã có sẵn tiếng, ngay ở luồng đang gọi. */
    static void play(int rate, String words, float[] samples, Listener listener) throws IOException, InterruptedException {
        play(rate, new LinkedBlockingQueue<>(Arrays.asList(new Piece(words, samples), END)), listener);
    }

    /** Ghi từng ít một chứ không đứng chờ loa: loa treo thì vẫn thôi được. @return false là người lái bấm thôi */
    private static boolean write(AudioTrack track, short[] samples, int n, Listener listener) throws IOException, InterruptedException {
        long moved = SystemClock.uptimeMillis();
        for (int at = 0; at < n; ) {
            if (listener.stopped()) return false;
            int put = track.write(samples, at, n - at, AudioTrack.WRITE_NON_BLOCKING);
            if (put < 0) throw new Plain.Told("loa báo lỗi " + put);
            at += put;
            if (put > 0) moved = SystemClock.uptimeMillis();
            else if (SystemClock.uptimeMillis() - moved > STUCK_MS) throw new Plain.Told("loa không chạy");
            else Thread.sleep(10);
        }
        return true;
    }

    /** Chỗ to nhất cũng chừa lại chút xíu, kẻo loa rè. */
    private static final float TOP = 0.97f;

    /**
     * Giọng đọc gốc nhỏ hơn nhạc nhiều. Vặn to lên, chỗ nào sắp vượt ngưỡng thì chỉ vặn tới ngưỡng, nên to mà không rè.
     * Mức vặn đổi dần trong từng khúc 10 ms, không nhảy cái rụp.
     */
    static float[] louder(float[] samples, int rate, float gain) {
        int step = Math.max(1, rate / 100), blocks = (samples.length + step - 1) / step;
        float[] most = new float[blocks], edge = new float[blocks + 1], out = new float[samples.length];
        for (int b = 0; b < blocks; b++) {
            float peak = 0;
            for (int i = b * step; i < Math.min(samples.length, (b + 1) * step); i++) peak = Math.max(peak, Math.abs(samples[i]));
            most[b] = peak * gain > TOP ? TOP / peak : gain;
        }
        for (int e = 0; e <= blocks; e++) {
            edge[e] = Math.min(e > 0 ? most[e - 1] : gain, e < blocks ? most[e] : gain);
            if (e > 0) edge[e] = Math.min(edge[e], edge[e - 1] + (gain - edge[e - 1]) * 0.15f); // to lại từ từ
        }
        for (int i = 0; i < out.length; i++) {
            int b = i / step;
            out[i] = samples[i] * (edge[b] + (edge[b + 1] - edge[b]) * (i - b * step) / step);
        }
        return out;
    }

    private static void play(int rate, BlockingQueue<Piece> ready, Listener listener) throws IOException, InterruptedException {
        int step = rate / 20, min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        // Kênh nhạc của xe: người lái đang nghe nhạc cỡ nào thì nghe Gemini cỡ đó, vặn tiếng cũng ăn. Muốn to nhỏ hơn nhạc thì chỉnh trong Cài đặt.
        AudioTrack track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(Math.max(min, rate / 5 * 2)).setTransferMode(AudioTrack.MODE_STREAM).build();
        try {
            track.play();
            long written = 0;
            short[] out = new short[step], quiet = new short[step];
            for (Piece p = ready.take(); p.samples != null; p = ready.take()) {
                if (listener.stopped()) return;
                listener.reading(p.words);
                float[] loud = louder(p.samples, rate, listener.gain());
                for (int at = 0; at < p.samples.length; at += step) {
                    if (listener.cutIn()) {
                        track.pause();
                        while (listener.cutIn() && !listener.stopped()) Thread.sleep(50);
                        track.play();
                    }
                    if (listener.stopped()) return;
                    int n = Math.min(step, p.samples.length - at);
                    double power = 0;
                    for (int i = 0; i < n; i++) {
                        out[i] = (short) (Math.max(-1, Math.min(1, loud[at + i])) * 32767);
                        power += p.samples[at + i] * p.samples[at + i]; // hình vẽ thì theo giọng gốc
                    }
                    if (!write(track, out, n, listener)) return;
                    written += n;
                    listener.level((float) Math.min(1, Math.sqrt(power / n) * 4));
                }
            }
            // Độn thêm im lặng cho loa đẩy hết câu cuối ra. Gọi stop() thì Android quên luôn là đã phát tới đâu.
            for (int ms = 0; ms < TAIL_MS + 400; ms += 50) if (!write(track, quiet, step, listener)) return;
            long until = SystemClock.uptimeMillis() + STUCK_MS;
            while (!listener.stopped() && track.getPlaybackHeadPosition() < written + rate * TAIL_MS / 1000 && SystemClock.uptimeMillis() < until) Thread.sleep(20);
        } finally {
            track.release();
        }
    }
}
