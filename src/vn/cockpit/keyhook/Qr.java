package vn.cockpit.keyhook;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hình mã QR cho một địa chỉ web ngắn, theo ISO/IEC 18004. Chỉ có một cỡ: 37 × 37 ô (cỡ 5), sửa lỗi mức L, chữ thường của bàn phím.
 */
final class Qr {
    static final int SIZE = 37;
    private static final int DATA = 108, CHECK = 26;
    /** Dài nhất chừng này chữ. */
    static final int MOST = DATA - 2;

    /** Ô đen, và ô của khung (ba mắt, vạch, chấm): khung thì không chứa chữ, không bị lật màu. */
    private final boolean[][] black = new boolean[SIZE][SIZE], frame = new boolean[SIZE][SIZE];

    private Qr() {
    }

    /** @return [hàng][cột], true là ô đen. Quanh hình phải chừa trắng 4 ô */
    static boolean[][] of(String text) {
        int[] words = words(text.getBytes(StandardCharsets.US_ASCII));
        boolean[][] best = null;
        int least = Integer.MAX_VALUE;
        for (int mask = 0; mask < 8; mask++) { // tám kiểu lật màu, lấy kiểu máy quét dễ nhìn nhất
            Qr qr = new Qr();
            qr.drawFrame(mask);
            qr.fill(words, mask);
            int bad = mess(qr.black);
            if (bad >= least) continue;
            least = bad;
            best = qr.black;
        }
        return best;
    }

    /** Chữ, rồi phần kiểm tra Reed-Solomon để nhòe vài ô vẫn đọc được. */
    private static int[] words(byte[] text) {
        int n = text.length;
        if (n > MOST) throw new IllegalArgumentException("dài quá: " + n);
        int[] all = new int[DATA + CHECK];
        all[0] = 0x40 | n >> 4; // 4 bit kiểu chữ, 8 bit độ dài, nên mọi byte sau đó lệch nửa byte
        all[1] = n << 4 & 0xF0;
        for (int i = 0; i < n; i++) {
            all[i + 1] |= text[i] >> 4 & 0x0F;
            all[i + 2] = text[i] << 4 & 0xF0;
        }
        for (int i = n + 2, pad = 0xEC; i < DATA; i++, pad ^= 0xEC ^ 0x11) all[i] = pad;

        int[] by = new int[CHECK];
        by[CHECK - 1] = 1;
        for (int i = 0, root = 1; i < CHECK; i++, root = times(root, 2)) {
            for (int j = 0; j < CHECK; j++) by[j] = times(by[j], root) ^ (j + 1 < CHECK ? by[j + 1] : 0);
        }
        for (int i = 0; i < DATA; i++) {
            int factor = all[i] ^ all[DATA];
            System.arraycopy(all, DATA + 1, all, DATA, CHECK - 1);
            all[DATA + CHECK - 1] = 0;
            for (int j = 0; j < CHECK; j++) all[DATA + j] ^= times(by[j], factor);
        }
        return all;
    }

    /** Nhân trong trường GF(256) của QR. */
    private static int times(int a, int b) {
        int out = 0;
        for (; b > 0; b >>= 1, a = a << 1 ^ (a >> 7) * 0x11D) if ((b & 1) != 0) out ^= a;
        return out;
    }

    private void drawFrame(int mask) {
        for (int i = 0; i < SIZE; i++) {
            mark(6, i, i % 2 == 0);
            mark(i, 6, i % 2 == 0);
        }
        eye(3, 3, 4);
        eye(3, SIZE - 4, 4);
        eye(SIZE - 4, 3, 4);
        eye(SIZE - 7, SIZE - 7, 2);

        int kind = 1 << 3 | mask, rest = kind; // mức L là 01
        for (int i = 0; i < 10; i++) rest = rest << 1 ^ (rest >> 9) * 0x537;
        int format = (kind << 10 | rest) ^ 0x5412;
        for (int i = 0; i < 15; i++) {
            boolean on = (format >> i & 1) != 0;
            if (i < 8) mark(i < 6 ? i : i + 1, 8, on);
            else mark(8, i == 8 ? 7 : 14 - i, on);
            if (i < 8) mark(8, SIZE - 1 - i, on);
            else mark(SIZE - 15 + i, 8, on);
        }
        mark(SIZE - 8, 8, true);
    }

    /** Các vòng vuông lồng nhau: mắt to ở ba góc có viền trắng bao ngoài, mắt nhỏ thì không. */
    private void eye(int row, int column, int reach) {
        for (int y = -reach; y <= reach; y++) {
            for (int x = -reach; x <= reach; x++) {
                int ring = Math.max(Math.abs(x), Math.abs(y));
                if (row + y >= 0 && row + y < SIZE && column + x >= 0 && column + x < SIZE) mark(row + y, column + x, reach == 4 ? ring != 2 && ring != 4 : ring != 1);
            }
        }
    }

    private void mark(int row, int column, boolean on) {
        black[row][column] = on;
        frame[row][column] = true;
    }

    /** Rải từng bit theo cặp cột, từ góc phải dưới, đi lên rồi đi xuống. */
    private void fill(int[] words, int mask) {
        int bit = 0;
        for (int right = SIZE - 1; right > 0; right -= right == 8 ? 3 : 2) { // cột 6 là vạch của khung, nhảy qua
            boolean up = (right > 6 ? SIZE - 1 - right : 5 - right + 2) / 2 % 2 == 0;
            for (int i = 0; i < SIZE * 2; i++) {
                int row = up ? SIZE - 1 - i / 2 : i / 2, column = right - i % 2;
                if (frame[row][column]) continue;
                boolean on = bit < words.length * 8 && (words[bit / 8] >> 7 - bit % 8 & 1) != 0;
                black[row][column] = on ^ flips(mask, row, column);
                bit++;
            }
        }
    }

    private static boolean flips(int mask, int row, int column) {
        int both = row * column;
        switch (mask) {
            case 0: return (row + column) % 2 == 0;
            case 1: return row % 2 == 0;
            case 2: return column % 3 == 0;
            case 3: return (row + column) % 3 == 0;
            case 4: return (row / 2 + column / 3) % 2 == 0;
            case 5: return both % 2 + both % 3 == 0;
            case 6: return (both % 2 + both % 3) % 2 == 0;
            default: return ((row + column) % 2 + both % 3) % 2 == 0;
        }
    }

    private static final Pattern RUN = Pattern.compile("0{5,}|1{5,}"), LIKE_AN_EYE = Pattern.compile("(?=10111010000|00001011101)");

    /** Điểm rối mắt: dải dài một màu, mảng vuông một màu, chỗ giống mắt, đen trắng lệch nhau. */
    private static int mess(boolean[][] black) {
        int bad = 0, dark = 0;
        for (int i = 0; i < SIZE; i++) {
            StringBuilder row = new StringBuilder(), column = new StringBuilder();
            for (int j = 0; j < SIZE; j++) {
                row.append(black[i][j] ? '1' : '0');
                column.append(black[j][i] ? '1' : '0');
                if (black[i][j]) dark++;
                if (i > 0 && j > 0 && black[i][j] == black[i - 1][j] && black[i][j] == black[i][j - 1] && black[i][j] == black[i - 1][j - 1]) bad += 3;
            }
            for (StringBuilder line : new StringBuilder[]{row, column}) {
                for (Matcher m = RUN.matcher(line); m.find(); ) bad += m.end() - m.start() - 2;
                for (Matcher m = LIKE_AN_EYE.matcher(line); m.find(); ) bad += 40;
            }
        }
        return bad + Math.abs(dark * 20 - SIZE * SIZE * 10) / (SIZE * SIZE) * 10;
    }
}
