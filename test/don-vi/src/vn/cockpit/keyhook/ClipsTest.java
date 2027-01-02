package vn.cockpit.keyhook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

/** Câu nào máy có thể hỏi, nhắc, chào thì phải có bản đọc sẵn trong APK, và nghe được. */
public class ClipsTest {
    private static final Path FOLDER = Paths.get("../../assets/doc");

    private static List<String> sentences() {
        TreeSet<String> all = new TreeSet<>();
        List<String> glass = new ArrayList<>();
        for (Phrases.Command c : Phrases.builtIn()) {
            if (!Vehicle.needsConfirm(c.action)) continue;
            glass.add(c.action);
            if (Vehicle.opensGlass(c.action)) for (int percent : new int[]{15, 50, 80}) glass.add(Vehicle.partly(c.action, percent));
        }
        assertTrue(glass.toString(), glass.size() > 12);
        for (String action : glass) {
            all.add(Clips.question(Arrays.asList(action)));
            all.add(Clips.question(Arrays.asList(Vehicle.power(true), action, Config.SAY_PLAY)));
        }
        all.add(Clips.question(glass));
        all.addAll(Arrays.asList(VoiceService.LEFT_GLASS, VoiceService.LEFT_ROOF, VoiceService.LEFT_BOTH));
        for (String part : new String[]{"", "sáng", "trưa", "chiều", "tối"}) all.add(Greeting.plain(part, null));
        return new ArrayList<>(all);
    }

    @Test public void cauNaoCungCoFile() throws IOException {
        TreeSet<String> wanted = new TreeSet<>(), there = new TreeSet<>();
        for (String s : sentences()) wanted.add(Clips.file(s));
        try (java.util.stream.Stream<Path> files = Files.list(FOLDER)) { files.forEach(f -> there.add(f.getFileName().toString())); }
        assertEquals("thiếu thì máy im re, thừa thì nặng APK", wanted, there);
    }

    @Test public void ngheDuoc() throws IOException {
        for (String s : sentences()) {
            float[] sound = Clips.unpack(Files.readAllBytes(FOLDER.resolve(Clips.file(s))));
            double seconds = sound.length / (double) Clips.RATE, power = 0;
            float loudest = 0;
            for (float v : sound) { loudest = Math.max(loudest, Math.abs(v)); power += v * v; }
            int words = Phrases.bare(s).split(" ").length;
            assertTrue(s + ": " + seconds + " giây", seconds > words * 0.12 && seconds < words * 0.45);
            assertTrue(s + ": to nhất " + loudest, loudest > 0.7 && loudest < 0.95);
            assertTrue(s + ": nhỏ quá", Math.sqrt(power / sound.length) > 0.05);
        }
    }

    @Test public void toLenMaKhongRe() throws IOException {
        float[] voice = Clips.unpack(Files.readAllBytes(FOLDER.resolve(Clips.file("Chúc đi đường bình an."))));
        double before = 0;
        for (float gain : new float[]{0.5f, 1, 2, 5}) {
            float[] loud = Speaker.louder(voice, Clips.RATE, gain);
            double power = 0;
            for (float v : loud) {
                assertTrue("vượt ngưỡng là rè: " + v, Math.abs(v) <= 0.9701f);
                power += v * v;
            }
            System.out.printf("vặn %.1f: %.1f dB%n", gain, 10 * Math.log10(power / loud.length));
            assertEquals(voice.length, loud.length);
            assertTrue(gain + " phải to hơn hẳn", power > before * 1.5);
            before = power;
        }
        assertEquals(0, Speaker.louder(new float[0], Clips.RATE, 2).length);
        assertEquals("mức gốc thì để y", 0.4f, Speaker.louder(new float[]{0.4f, 0.4f}, Clips.RATE, 1)[1], 1e-6);
    }

    @Test public void hoiDungViecPhaiHoi() {
        assertEquals("Mở cửa sổ trời nha?", Clips.question(Arrays.asList(Vehicle.glass(Vehicle.ROOF, 100))));
        assertEquals("chỉ hỏi phần kính", "Đóng hết kính nha?", Clips.question(Arrays.asList(Vehicle.power(false), Vehicle.glass(Vehicle.WINDOWS, 0), Config.SAY_PAUSE)));
        assertEquals("Mở một phần kính bên lái nha?", Clips.question(Arrays.asList(Vehicle.glass(Vehicle.DRIVER, 50))));
        assertEquals(Clips.ALL, Clips.question(Arrays.asList(Vehicle.glass(Vehicle.WINDOWS, 0), Vehicle.glass(Vehicle.ROOF, 0))));
        assertEquals(Clips.ALL, Clips.question(Arrays.asList(Vehicle.power(true))));
    }
}
