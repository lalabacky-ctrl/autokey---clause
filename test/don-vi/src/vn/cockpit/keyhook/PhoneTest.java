package vn.cockpit.keyhook;

import static org.junit.Assert.*;

import com.google.zxing.*;
import com.google.zxing.common.*;
import com.google.zxing.qrcode.QRCodeReader;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Gửi mã khóa từ điện thoại: hình mã đọc được, trang nhỏ trên xe chỉ nhận đúng mã khóa. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class PhoneTest {
    static final String KEY = "ma-khoa-gia_0123456789-ABCDEFGHIJKLMNOP";
    final List<String> taken = Collections.synchronizedList(new ArrayList<>());
    volatile int visits;
    volatile String problem;
    byte[] html;
    Phone.Page page;

    @Before public void openPage() throws IOException {
        html = Files.readAllBytes(Paths.get("../../assets/dien-thoai.html"));
        page = new Phone.Page(InetAddress.getByName("127.0.0.1"), html, () -> visits++, key -> { taken.add(key); return problem; });
    }

    @After public void closePage() { page.close(); }

    /** Vẽ ra như trên màn hình xe rồi đọc như điện thoại: phải tìm thấy ba mắt, rồi giải ra đúng chữ. */
    static String scan(boolean[][] code, int cell, boolean turned) throws ReaderException {
        int all = (Qr.SIZE + 8) * cell;
        int[] picture = new int[all * all];
        for (int y = 0; y < all; y++) {
            for (int x = 0; x < all; x++) {
                int row = y / cell - 4, column = x / cell - 4;
                boolean black = row >= 0 && row < Qr.SIZE && column >= 0 && column < Qr.SIZE && code[row][column];
                picture[turned ? x * all + all - 1 - y : y * all + x] = black ? 0xFF000000 : 0xFFFFFFFF;
            }
        }
        return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(all, all, picture)))).getText();
    }

    @Test public void phoneCanReadEveryCode() throws Exception {
        Random random = new Random(7);
        int missed = 0;
        String letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
        for (int i = 0; i < 300; i++) {
            StringBuilder url = new StringBuilder("http://192.168." + random.nextInt(256) + "." + random.nextInt(256) + ":" + (1024 + random.nextInt(64000)) + "/#");
            for (int n = i % 3 == 0 ? random.nextInt(70) : 76; n > 0; n--) url.append(letters.charAt(random.nextInt(letters.length())));
            boolean[][] code = Qr.of(url.toString());
            BitMatrix bits = new BitMatrix(Qr.SIZE);
            for (int y = 0; y < Qr.SIZE; y++) for (int x = 0; x < Qr.SIZE; x++) if (code[y][x]) bits.set(x, y);
            DecoderResult read = new com.google.zxing.qrcode.decoder.Decoder().decode(bits);
            assertEquals(url.toString(), read.getText());
            assertEquals("vẽ sai vài ô", 0, (int) read.getErrorsCorrected());
            try {
                if (i < 60) assertEquals(url.toString(), scan(code, 5 + i % 5, i % 2 == 1));
            } catch (NotFoundException e) { missed++; } // bộ dò của zxing lâu lâu sót một hình, hình do chính nó vẽ cũng vậy
        }
        assertTrue("sót " + missed, missed <= 2);
    }

    @Test public void longestAddressStillFits() throws Exception {
        assertEquals(page.url(), scan(Qr.of(page.url()), 6, false));
        int pad = page.url().length() - page.url().indexOf('#');
        assertEquals("địa chỉ dài nhất cũng phải vừa hình", Qr.MOST, "http://255.255.255.255:65535/".length() + pad);
        try {
            Qr.of(new String(new char[Qr.MOST + 1]).replace('\0', 'a'));
            fail("dài quá mà vẫn vẽ");
        } catch (IllegalArgumentException expected) { }
    }

    HttpURLConnection connect(String path) throws IOException {
        URL at = new URL(page.url());
        HttpURLConnection http = (HttpURLConnection) new URL("http", at.getHost(), at.getPort(), path).openConnection(Proxy.NO_PROXY);
        http.setReadTimeout(5_000);
        return http;
    }

    static byte[] read(InputStream in) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (int b; (b = in.read()) >= 0; ) all.write(b);
        return all.toByteArray();
    }

    /** Trộn đúng cách trang web làm. */
    String mix(String key) {
        byte[] pad = Base64.getUrlDecoder().decode(page.url().split("#")[1]);
        StringBuilder hex = new StringBuilder();
        for (int i = 0; i < key.length(); i++) hex.append(String.format("%02x", key.charAt(i) ^ pad[i % pad.length] & 0xFF));
        return hex.toString();
    }

    String send(String body) throws IOException {
        HttpURLConnection http = connect("/gui");
        http.setDoOutput(true);
        http.getOutputStream().write(body.getBytes(StandardCharsets.US_ASCII));
        assertEquals(200, http.getResponseCode());
        return new String(read(http.getInputStream()), StandardCharsets.UTF_8);
    }

    @Test public void phoneOpensThePageAndSendsTheKey() throws Exception {
        for (String path : new String[]{"/", "/?utm_source=zalo&utm_medium=zalo"}) { // vài app quét mã tự gắn thêm đuôi
            HttpURLConnection http = connect(path);
            assertEquals(200, http.getResponseCode());
            assertEquals("text/html; charset=utf-8", http.getContentType());
            assertArrayEquals(html, read(http.getInputStream()));
        }
        assertEquals(2, visits);
        assertEquals("ok", send(mix(KEY)));
        assertEquals(Collections.singletonList(KEY), taken);
        problem = "Mã khóa sai hoặc đã bị xóa.";
        String longer = KEY + KEY + "abc"; // dài hơn chuỗi trộn cũng phải ra đúng
        assertEquals(problem, send(mix(longer)));
        assertEquals(longer, taken.get(1));
    }

    @Test public void keyNeverTravelsInTheClear() {
        assertFalse(mix(KEY).contains(KEY));
        StringBuilder hex = new StringBuilder();
        for (char c : KEY.toCharArray()) hex.append(String.format("%02x", (int) c));
        assertNotEquals(hex.toString(), mix(KEY));
        assertNotEquals("mỗi lần mở là một chuỗi trộn khác", page.url(), another());
    }

    String another() {
        try {
            Phone.Page other = new Phone.Page(InetAddress.getByName("127.0.0.1"), html, () -> { }, key -> null);
            other.close();
            return other.url().replaceAll(":\\d+/", ":" + page.url().split("[:/]")[4] + "/");
        } catch (IOException e) { throw new AssertionError(e); }
    }

    @Test public void strangersGetNothing() throws Exception {
        for (String path : new String[]{"/gemini", "/../gemini", "/gui", "/favicon.ico"}) assertEquals(path, 404, connect(path).getResponseCode());
        for (String junk : new String[]{"", "zz", "abc", "00", mix("ngắn"), mix("có dấu cách và chữ lạ trong này nè!!"), new String(new char[2_000]).replace('\0', 'a')}) {
            assertEquals(junk, "Mã này chưa đúng, chép lại cho đủ rồi dán vào đây.", send(junk));
        }
        assertTrue(taken.toString(), taken.isEmpty());
        URL at = new URL(page.url());
        try (Socket s = new Socket(Proxy.NO_PROXY)) { // gửi mãi không hết phần đầu
            s.connect(new InetSocketAddress(at.getHost(), at.getPort()));
            s.setSoTimeout(5_000);
            byte[] line = "X-Rac: 0123456789012345678901234567890123456789\r\n".getBytes(StandardCharsets.US_ASCII);
            try {
                s.getOutputStream().write("GET / HTTP/1.1\r\n".getBytes(StandardCharsets.US_ASCII));
                for (int i = 0; i < 400; i++) s.getOutputStream().write(line);
                assertEquals(-1, s.getInputStream().read());
            } catch (SocketException cut) { }
        }
        assertEquals("vẫn còn phục vụ khách khác", 200, connect("/").getResponseCode());
    }

    @Test public void closedPageTakesNoNewGuests() throws Exception {
        page.close();
        try {
            connect("/").getResponseCode();
            fail("đóng rồi mà vẫn vào được");
        } catch (ConnectException expected) { }
    }

    /** Lời dặn trên điện thoại phải là tiếng Việt, và trang không được lấy thứ gì từ chỗ khác về. */
    @Test public void pageStandsAlone() {
        String page = new String(html, StandardCharsets.UTF_8);
        assertFalse(page.contains("src="));
        assertFalse(page.contains("@import"));
        assertEquals("chỉ có một đường dẫn ra ngoài", 2, page.split("https?://").length);
        assertTrue(html.length < 9_000);
    }
}
