package com.k2fsa.sherpa.onnx;

/*
 * Lời gọi sang phần đọc chữ của sherpa-onnx (https://github.com/k2-fsa/sherpa-onnx, giấy phép Apache 2.0),
 * viết lại bằng Java từ kotlin-api của họ. Tên lớp và tên biến phải giữ y nguyên, xem OfflineRecognizer.
 */
/** Đọc chữ thành tiếng. Phải System.load thư viện trước. */
public final class OfflineTts {
    private long ptr;

    /** @param speed lớn hơn 1 là đọc chậm lại */
    public OfflineTts(String model, String tokens, String data, float speed, int threads) {
        OfflineTtsConfig config = new OfflineTtsConfig();
        config.model.vits.model = model;
        config.model.vits.tokens = tokens;
        config.model.vits.dataDir = data;
        config.model.vits.lengthScale = speed;
        config.model.vits.noiseScale = 0.5f; // hai số này là của tác giả giọng vais1000 dặn
        config.model.vits.noiseScaleW = 0.333f;
        config.model.numThreads = threads;
        ptr = newFromFile(config);
        if (ptr == 0) throw new IllegalStateException("không mở được giọng đọc");
    }

    public int rate() {
        return getSampleRate(ptr);
    }

    /** @return các mẫu tiếng từ -1 tới 1 */
    public float[] read(String text) {
        return (float[]) generateImpl(ptr, text, 0, 1f)[0];
    }

    public void close() {
        if (ptr != 0) delete(ptr);
        ptr = 0;
    }

    private native long newFromFile(OfflineTtsConfig config);

    private native int getSampleRate(long ptr);

    private native Object[] generateImpl(long ptr, String text, int sid, float speed);

    private native void delete(long ptr);
}

class OfflineTtsConfig {
    OfflineTtsModelConfig model = new OfflineTtsModelConfig();
    String ruleFsts = "";
    String ruleFars = "";
    int maxNumSentences = 1;
    float silenceScale = 0.2f;
}

class OfflineTtsModelConfig {
    OfflineTtsVitsModelConfig vits = new OfflineTtsVitsModelConfig();
    OfflineTtsMatchaModelConfig matcha = new OfflineTtsMatchaModelConfig();
    OfflineTtsKokoroModelConfig kokoro = new OfflineTtsKokoroModelConfig();
    OfflineTtsKittenModelConfig kitten = new OfflineTtsKittenModelConfig();
    int numThreads = 1;
    boolean debug = false;
    String provider = "cpu";
}

class OfflineTtsVitsModelConfig {
    String model = "";
    String lexicon = "";
    String tokens = "";
    String dataDir = "";
    String dictDir = "";
    float noiseScale = 0.667f;
    float noiseScaleW = 0.8f;
    float lengthScale = 1.0f;
}

class OfflineTtsMatchaModelConfig {
    String acousticModel = "";
    String vocoder = "";
    String lexicon = "";
    String tokens = "";
    String dataDir = "";
    String dictDir = "";
    float noiseScale = 1.0f;
    float lengthScale = 1.0f;
}

class OfflineTtsKokoroModelConfig {
    String model = "";
    String voices = "";
    String tokens = "";
    String dataDir = "";
    String lexicon = "";
    String lang = "";
    String dictDir = "";
    float lengthScale = 1.0f;
}

class OfflineTtsKittenModelConfig {
    String model = "";
    String voices = "";
    String tokens = "";
    String dataDir = "";
    float lengthScale = 1.0f;
}
