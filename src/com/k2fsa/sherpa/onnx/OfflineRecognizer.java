package com.k2fsa.sherpa.onnx;

/*
 * Lời gọi sang thư viện nhận giọng sherpa-onnx (https://github.com/k2-fsa/sherpa-onnx, giấy phép Apache 2.0).
 *
 * Viết lại bằng Java từ kotlin-api của họ, chỉ giữ phần nhận giọng cả câu. Thư viện đọc thẳng các biến theo đúng tên,
 * kể cả của những loại mô hình không dùng tới, nên tên lớp và tên biến phải giữ y nguyên.
 */
/** Nhận giọng cả câu. Tạo xong dùng lại được nhiều lần, xong hẳn thì gọi close. Phải System.load thư viện trước. */
public final class OfflineRecognizer {
    private static final int SAMPLE_RATE = 16_000;
    private final OfflineStream streams = new OfflineStream();
    private long ptr;

    public OfflineRecognizer(String encoder, String decoder, String joiner, String tokens, int threads) {
        OfflineRecognizerConfig config = new OfflineRecognizerConfig();
        config.modelConfig.transducer.encoder = encoder;
        config.modelConfig.transducer.decoder = decoder;
        config.modelConfig.transducer.joiner = joiner;
        config.modelConfig.tokens = tokens;
        config.modelConfig.modelType = "transducer";
        config.modelConfig.numThreads = threads;
        ptr = newFromFile(config);
        if (ptr == 0) throw new IllegalStateException("không mở được mô hình giọng nói");
    }

    /** @param samples tiếng 16 kHz, mỗi mẫu trong khoảng -1 tới 1 */
    public String recognize(float[] samples) {
        long stream = createStream(ptr);
        try {
            streams.acceptWaveform(stream, samples, SAMPLE_RATE);
            decode(ptr, stream);
            return (String) getResult(stream)[0];
        } finally {
            streams.delete(stream);
        }
    }

    public void close() {
        if (ptr != 0) delete(ptr);
        ptr = 0;
    }

    private native long newFromFile(OfflineRecognizerConfig config);

    private native long createStream(long ptr);

    private native void decode(long ptr, long streamPtr);

    private native Object[] getResult(long streamPtr);

    private native void delete(long ptr);
}

class OfflineRecognizerConfig {
    FeatureConfig featConfig = new FeatureConfig();
    OfflineModelConfig modelConfig = new OfflineModelConfig();
    HomophoneReplacerConfig hr = new HomophoneReplacerConfig();
    String decodingMethod = "greedy_search";
    int maxActivePaths = 4;
    String hotwordsFile = "";
    float hotwordsScore = 1.5f;
    String ruleFsts = "";
    String ruleFars = "";
    float blankPenalty = 0.0f;
    OfflineCtcFstDecoderConfig ctcFstDecoderConfig = new OfflineCtcFstDecoderConfig();
}

class FeatureConfig {
    int sampleRate = 16000;
    int featureDim = 80;
    float dither = 0.0f;
}

class OfflineModelConfig {
    OfflineTransducerModelConfig transducer = new OfflineTransducerModelConfig();
    OfflineParaformerModelConfig paraformer = new OfflineParaformerModelConfig();
    OfflineWhisperModelConfig whisper = new OfflineWhisperModelConfig();
    OfflineFireRedAsrModelConfig fireRedAsr = new OfflineFireRedAsrModelConfig();
    OfflineMoonshineModelConfig moonshine = new OfflineMoonshineModelConfig();
    OfflineNemoEncDecCtcModelConfig nemo = new OfflineNemoEncDecCtcModelConfig();
    OfflineSenseVoiceModelConfig senseVoice = new OfflineSenseVoiceModelConfig();
    OfflineDolphinModelConfig dolphin = new OfflineDolphinModelConfig();
    OfflineZipformerCtcModelConfig zipformerCtc = new OfflineZipformerCtcModelConfig();
    OfflineWenetCtcModelConfig wenetCtc = new OfflineWenetCtcModelConfig();
    OfflineOmnilingualAsrCtcModelConfig omnilingual = new OfflineOmnilingualAsrCtcModelConfig();
    OfflineMedAsrCtcModelConfig medasr = new OfflineMedAsrCtcModelConfig();
    OfflineFunAsrNanoModelConfig funasrNano = new OfflineFunAsrNanoModelConfig();
    OfflineQwen3AsrModelConfig qwen3Asr = new OfflineQwen3AsrModelConfig();
    OfflineFireRedAsrCtcModelConfig fireRedAsrCtc = new OfflineFireRedAsrCtcModelConfig();
    OfflineCanaryModelConfig canary = new OfflineCanaryModelConfig();
    OfflineCohereTranscribeModelConfig cohereTranscribe = new OfflineCohereTranscribeModelConfig();
    OfflineW2vBertCtcModelConfig w2vBertCtc = new OfflineW2vBertCtcModelConfig();
    KaldiModelConfig kaldi = new KaldiModelConfig();
    String teleSpeech = "";
    int numThreads = 1;
    boolean debug = false;
    String provider = "cpu";
    String modelType = "";
    String tokens = "";
    String modelingUnit = "";
    String bpeVocab = "";
}

class HomophoneReplacerConfig {
    String dictDir = "";
    String lexicon = "";
    String ruleFsts = "";
}

class OfflineCtcFstDecoderConfig {
    String graph = "";
    int maxActive = 3000;
}

class OfflineTransducerModelConfig {
    String encoder = "";
    String decoder = "";
    String joiner = "";
    QnnConfig qnnConfig = new QnnConfig();
}

class OfflineParaformerModelConfig {
    String model = "";
    QnnConfig qnnConfig = new QnnConfig();
}

class OfflineWhisperModelConfig {
    String encoder = "";
    String decoder = "";
    String language = "en";
    String task = "transcribe";
    int tailPaddings = 1000;
    boolean enableTokenTimestamps = false;
    boolean enableSegmentTimestamps = false;
    QnnConfig qnnConfig = new QnnConfig();
}

class OfflineFireRedAsrModelConfig {
    String encoder = "";
    String decoder = "";
}

class OfflineMoonshineModelConfig {
    String preprocessor = "";
    String encoder = "";
    String uncachedDecoder = "";
    String cachedDecoder = "";
    String mergedDecoder = "";
    QnnConfig qnnConfig = new QnnConfig();
}

class OfflineNemoEncDecCtcModelConfig {
    String model = "";
    QnnConfig qnnConfig = new QnnConfig();
}

class OfflineSenseVoiceModelConfig {
    String model = "";
    String language = "";
    boolean useInverseTextNormalization = true;
    QnnConfig qnnConfig = new QnnConfig();
}

class OfflineDolphinModelConfig {
    String model = "";
}

class OfflineZipformerCtcModelConfig {
    String model = "";
    QnnConfig qnnConfig = new QnnConfig();
}

class OfflineWenetCtcModelConfig {
    String model = "";
}

class OfflineOmnilingualAsrCtcModelConfig {
    String model = "";
}

class OfflineMedAsrCtcModelConfig {
    String model = "";
}

class OfflineFunAsrNanoModelConfig {
    String encoderAdaptor = "";
    String llm = "";
    String embedding = "";
    String tokenizer = "";
    String systemPrompt = "You are a helpful assistant.";
    String userPrompt = "";
    int maxNewTokens = 512;
    float temperature = 1e-6f;
    float topP = 0.8f;
    int seed = 42;
    String language = "";
    boolean itn = true;
    String hotwords = "";
}

class OfflineQwen3AsrModelConfig {
    String convFrontend = "";
    String encoder = "";
    String decoder = "";
    String tokenizer = "";
    int maxTotalLen = 512;
    int maxNewTokens = 128;
    float temperature = 1e-6f;
    float topP = 0.8f;
    int seed = 42;
    String hotwords = "";
}

class OfflineFireRedAsrCtcModelConfig {
    String model = "";
}

class OfflineCanaryModelConfig {
    String encoder = "";
    String decoder = "";
    String srcLang = "en";
    String tgtLang = "en";
    boolean usePnc = true;
}

class OfflineCohereTranscribeModelConfig {
    String encoder = "";
    String decoder = "";
    String language = "";
    boolean usePunct = true;
    boolean useItn = true;
}

class OfflineW2vBertCtcModelConfig {
    String model = "";
}

class KaldiModelConfig {
    String modelDir = "";
}

class QnnConfig {
    String backendLib = "";
    String contextBinary = "";
    String systemLib = "";
    boolean htpPerfMode = false;
}

class OfflineStream {
    native void acceptWaveform(long ptr, float[] samples, int sampleRate);

    native void delete(long ptr);
}
