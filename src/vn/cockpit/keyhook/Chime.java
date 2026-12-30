package vn.cockpit.keyhook;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.util.Log;

/** Hai tiếng báo ngắn: xong thì đi lên, không được thì đi xuống. Mắt nhìn đường vẫn biết. Tự tạo ra, khỏi kèm file. */
final class Chime {
    private static final int RATE = 22_050, NOTE_MS = 90, FADE_MS = 160;
    private static final double[] DONE = {784, 1175}, FAILED = {330, 247};

    private Chime() {
    }

    static void ring(Handler main, boolean done) {
        try {
            final short[] all = notes(done ? DONE : FAILED);
            final AudioTrack track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(all.length * 2).setTransferMode(AudioTrack.MODE_STATIC).build();
            track.write(all, 0, all.length);
            track.play();
            main.postDelayed(new Runnable() {
                @Override public void run() { track.release(); }
            }, all.length * 1000L / RATE + 500);
        } catch (RuntimeException e) {
            Log.w("AutoKey", "không kêu được tiếng báo", e);
        }
    }

    /** Hai nốt gối đầu nhau, mỗi nốt gõ nhẹ rồi lịm dần. */
    static short[] notes(double[] tones) {
        int note = RATE * NOTE_MS / 1000, fade = RATE * FADE_MS / 1000;
        double[] sum = new double[note + fade];
        for (int k = 0; k < tones.length; k++) {
            for (int i = 0; i < fade && k * note + i < sum.length; i++) {
                double t = i / (double) RATE, turn = 2 * Math.PI * tones[k] * t;
                sum[k * note + i] += Math.min(1, i / 60.0) * Math.exp(-t * 22) * (1 - i / (double) fade) * (Math.sin(turn) + 0.25 * Math.sin(2 * turn));
            }
        }
        short[] all = new short[sum.length];
        for (int i = 0; i < all.length; i++) all[i] = (short) (Math.max(-1, Math.min(1, sum[i] * 0.3)) * 32767);
        return all;
    }
}
