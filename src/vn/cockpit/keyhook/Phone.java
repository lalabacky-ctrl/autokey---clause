package vn.cockpit.keyhook;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import android.view.View;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.concurrent.Semaphore;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Gửi mã khóa Gemini từ điện thoại sang xe: gõ 39 chữ trên màn hình xe thì khổ, dán trên điện thoại rồi bấm gửi thì dễ.
 *
 * Đây là hình mã QR. Hình còn hiện thì xe mở một trang nhỏ ở địa chỉ wifi của mình, hình tắt là đóng trang.
 */
final class Phone extends View {
    private static final String TAG = "AutoKey";
    /** Trang hiện trên điện thoại. */
    private static final String HTML = "autokey/dien-thoai.html";
    /** Lâu lâu xem lại xe còn ở wifi đó không. */
    private static final long LOOK_MS = 2_000;
    /** Chờ xe thử mã khóa với Google. Mã vừa tạo thì VoiceService thử tới hơn một phút. Trang trên điện thoại chờ lâu hơn chừng này. */
    private static final long TRY_MS = 100_000;
    /** Viền trắng quanh hình, tính bằng ô. Thiếu là máy quét không nhận ra. */
    private static final int MARGIN = 4;

    /** Màn hình đang chứa hình này. */
    interface Host {
        /** @param name tên wifi xe đang dùng, rỗng là không đọc được tên, null là xe chưa vào wifi nào */
        void wifi(String name);

        /** Điện thoại đã mở trang. */
        void visited();
    }

    private final Host host;
    private final Paint ink = new Paint();
    private Page page;
    private boolean[][] code;

    private final Runnable look = new Runnable() {
        @Override public void run() {
            InetAddress now = address(getContext());
            if (page == null || !page.at.equals(now)) open(now);
            postDelayed(this, LOOK_MS);
        }
    };

    Phone(Context c, Host host) {
        super(c);
        this.host = host;
        ink.setColor(Color.BLACK);
        setContentDescription("Hình mã để quét bằng máy ảnh điện thoại");
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        look.run();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(look);
        close();
    }

    private void open(InetAddress at) {
        boolean first = page == null && code == null;
        close();
        if (at != null) {
            try (InputStream in = getContext().getAssets().open(HTML)) {
                page = new Page(at, readAll(in), new Runnable() {
                    @Override public void run() {
                        post(new Runnable() {
                            @Override public void run() { host.visited(); }
                        });
                    }
                }, new Taker() {
                    @Override public String take(String key) { return tryKey(getContext(), key); }
                });
                code = Qr.of(page.url());
            } catch (IOException e) {
                Log.w(TAG, "không mở được trang cho điện thoại", e);
            }
        } else if (!first && getVisibility() == INVISIBLE) return; // vẫn chưa có wifi
        setVisibility(page == null ? INVISIBLE : VISIBLE);
        host.wifi(page == null ? null : wifiName(getContext()));
        invalidate();
    }

    private void close() {
        if (page != null) page.close();
        page = null;
        code = null;
    }

    @Override protected void onDraw(Canvas canvas) {
        if (code == null) return;
        int all = Qr.SIZE + 2 * MARGIN, cell = Math.min(getWidth(), getHeight()) / all; // ô phải tròn điểm ảnh, kẻo ô to ô nhỏ
        int left = (getWidth() - cell * Qr.SIZE) / 2, top = (getHeight() - cell * Qr.SIZE) / 2;
        for (int y = 0; y < Qr.SIZE; y++) {
            for (int x = 0; x < Qr.SIZE; x++) {
                if (code[y][x]) canvas.drawRect(left + x * cell, top + y * cell, left + (x + 1) * cell, top + (y + 1) * cell, ink);
            }
        }
    }

    /** Lưu, thử với Google, chờ kết quả. @return null là được, không thì lý do */
    private static String tryKey(Context c, String key) {
        Config.setGeminiState(c, Config.GEMINI_TRYING);
        try {
            Voice.gemini(c, key);
        } catch (ReflectiveOperationException e) {
            Log.w(TAG, "không gọi được phần giọng nói", e);
            return "Xe chưa gọi được phần giọng nói. Tắt máy xe, mở lại rồi thử lần nữa.";
        }
        String state = Config.GEMINI_TRYING;
        for (long until = SystemClock.elapsedRealtime() + TRY_MS; Config.GEMINI_TRYING.equals(state) && SystemClock.elapsedRealtime() < until; ) {
            SystemClock.sleep(200);
            state = Config.geminiState(c);
        }
        if (Config.GEMINI_ON.equals(state)) return null;
        if (!state.startsWith(Config.GEMINI_FAILED)) return "Xe chưa thử xong, xem tiếp trên màn hình xe.";
        return Plain.sentence(state.substring(Config.GEMINI_FAILED.length()))
                + (Config.geminiUntried(c) ? " Xe đã giữ mã, có mạng là tự thử lại. Trang này đóng được rồi." : " Chép lại cho đủ, hoặc tạo mã khác rồi gửi lại.");
    }

    // ---------------- wifi ----------------

    /** Mạng do chính xe phát ra thì Android không kể trong danh sách mạng, phải nhìn tên. */
    private static final Pattern HOTSPOT = Pattern.compile("(?:ap|swlan|softap|uap|mlan|wlan|wifi|p2p).*");

    /** Địa chỉ của xe trong wifi: wifi xe đang bắt, hoặc wifi xe tự phát. Không bao giờ lấy mạng khác của xe. @return null nếu không có */
    private static InetAddress address(Context c) {
        ConnectivityManager net = c.getSystemService(ConnectivityManager.class);
        for (Network one : net.getAllNetworks()) {
            NetworkCapabilities kind = net.getNetworkCapabilities(one);
            LinkProperties link = net.getLinkProperties(one);
            if (kind == null || link == null || !kind.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue;
            for (LinkAddress each : link.getLinkAddresses()) if (each.getAddress() instanceof Inet4Address) return each.getAddress();
        }
        try {
            for (NetworkInterface one : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!one.isUp() || !HOTSPOT.matcher(one.getName()).matches()) continue;
                for (InetAddress each : Collections.list(one.getInetAddresses())) if (each instanceof Inet4Address && each.isSiteLocalAddress()) return each;
            }
        } catch (SocketException e) {
            Log.w(TAG, "không xem được các mạng", e);
        }
        return null;
    }

    /** @return tên wifi xe đang dùng, rỗng là không đọc được tên, null là xe chưa vào wifi nào */
    static String wifi(Context c) {
        return address(c) == null ? null : wifiName(c);
    }

    private static String wifiName(Context c) {
        WifiManager wifi = c.getSystemService(WifiManager.class);
        String name = wifi.getConnectionInfo().getSSID();
        if (name == null || name.isEmpty() || name.startsWith("<")) { // xe đang tự phát wifi
            try {
                name = ((WifiConfiguration) WifiManager.class.getMethod("getWifiApConfiguration").invoke(wifi)).SSID;
            } catch (Exception e) {
                Log.w(TAG, "không đọc được tên wifi: " + e);
            }
        }
        return name == null || name.startsWith("<") ? "" : name.replaceAll("^\"|\"$", "");
    }

    // ---------------- trang cho điện thoại ----------------

    interface Taker {
        /** @return null là được, không thì lý do để hiện trên điện thoại */
        String take(String key);
    }

    /** Chỉ trả đúng một trang và nhận mã khóa, hỏi gì khác cũng không có. */
    static final class Page {
        private static final int MOST_HEAD = 8_192, MOST_BODY = 400, GUESTS = 4, PATIENCE_MS = 5_000;
        private static final Pattern LENGTH = Pattern.compile("(?i)\r\nContent-Length: *(\\d{1,5})\r\n"), HEX = Pattern.compile("(?:[0-9a-f]{2})+");

        final InetAddress at;
        /**
         * Chuỗi ngẫu nhiên để trộn mã khóa trước khi gửi. Nó nằm sau dấu # của địa chỉ nên trình duyệt không gửi đi đâu, chỉ ai
         * nhìn thấy hình mới biết: người dùng chung wifi có nghe lén cũng không đọc được mã khóa.
         */
        private final byte[] pad = new byte[57];
        private final ServerSocket door;
        private final byte[] html;
        private final Runnable visited;
        private final Taker taker;
        private final Semaphore room = new Semaphore(GUESTS);

        Page(InetAddress at, byte[] html, Runnable visited, Taker taker) throws IOException {
            this.at = at;
            this.html = html;
            this.visited = visited;
            this.taker = taker;
            new SecureRandom().nextBytes(pad);
            door = new ServerSocket(0, GUESTS, at);
            new Thread("autokey-dien-thoai") {
                @Override public void run() { welcome(); }
            }.start();
        }

        String url() {
            return "http://" + at.getHostAddress() + ":" + door.getLocalPort() + "/#" + Base64.encodeToString(pad, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
        }

        /** Thôi nhận khách mới. Ai đang chờ trả lời thì vẫn được trả lời. */
        void close() {
            try {
                door.close();
            } catch (IOException e) {
                Log.w(TAG, "không đóng được trang cho điện thoại", e);
            }
        }

        private void welcome() {
            try {
                while (true) {
                    final Socket guest = door.accept();
                    if (!room.tryAcquire()) {
                        guest.close();
                        continue;
                    }
                    new Thread("autokey-khach") {
                        @Override public void run() {
                            try (Socket s = guest) {
                                serve(s);
                            } catch (IOException e) {
                                Log.w(TAG, "điện thoại bỏ ngang: " + e);
                            } finally {
                                room.release();
                            }
                        }
                    }.start();
                }
            } catch (IOException e) {
                if (!door.isClosed()) Log.w(TAG, "trang cho điện thoại bị dừng", e);
            }
        }

        private void serve(Socket s) throws IOException {
            s.setSoTimeout(PATIENCE_MS);
            InputStream in = new BufferedInputStream(s.getInputStream());
            ByteArrayOutputStream read = new ByteArrayOutputStream();
            String head = "";
            while (!head.endsWith("\r\n\r\n")) {
                int one = in.read();
                if (one < 0 || read.size() > MOST_HEAD) return;
                read.write(one);
                if (one == '\n') head = read.toString("ISO-8859-1");
            }
            String status = "200 OK", kind = "text/plain";
            byte[] body = {};
            if (head.matches("(?s)GET /(?:\\?\\S*)? .*")) { // vài app quét mã tự gắn thêm "?utm_source=..."
                kind = "text/html";
                body = html;
                visited.run();
            } else if (head.startsWith("POST /gui ")) {
                Matcher length = LENGTH.matcher(head);
                int left = length.find() ? Integer.parseInt(length.group(1)) : 0;
                byte[] sent = new byte[left <= MOST_BODY ? left : 0];
                for (int n = 0, got; n < sent.length; n += got) if ((got = in.read(sent, n, sent.length - n)) < 0) return;
                String key = Gemini.clean(unmix(new String(sent, StandardCharsets.US_ASCII))),
                        problem = key == null ? "Mã này chưa đúng, chép lại cho đủ rồi dán vào đây." : taker.take(key);
                body = (problem == null ? "ok" : problem).getBytes(StandardCharsets.UTF_8);
            } else status = "404 Not Found";
            OutputStream out = s.getOutputStream();
            out.write(("HTTP/1.1 " + status + "\r\nContent-Type: " + kind + "; charset=utf-8\r\nContent-Length: " + body.length
                    + "\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.write(body);
            out.flush();
        }

        private String unmix(String hex) {
            if (!HEX.matcher(hex).matches()) return "";
            StringBuilder key = new StringBuilder();
            for (int i = 0; i < hex.length() / 2; i++) key.append((char) (Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16) ^ pad[i % pad.length] & 0xFF));
            return key.toString();
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        byte[] some = new byte[8192];
        for (int n; (n = in.read(some)) > 0; ) all.write(some, 0, n);
        return all.toByteArray();
    }
}
