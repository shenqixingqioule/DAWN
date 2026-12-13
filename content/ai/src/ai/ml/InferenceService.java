package ai.ml;

import ai.assistant.nlp.TextNormalizer;

import java.io.File;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 推理服务：模型热加载、LRU 预测缓存与运行统计。
 * 游戏内直接调用；同时由本地 HTTP 接口对外暴露。
 */
public final class InferenceService {

    private static volatile IntentModel model;
    private static volatile String note = "未加载模型";
    private static volatile File modelFile;

    private static final Map<String, IntentModel.Prediction> cache =
            Collections.synchronizedMap(new LinkedHashMap<>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, IntentModel.Prediction> eldest) {
                    return size() > 256;
                }
            });

    private static final AtomicLong calls = new AtomicLong();
    private static final AtomicLong hits = new AtomicLong();
    private static final AtomicLong nanos = new AtomicLong();
    private static volatile int port = -1;

    private InferenceService() {}

    public static synchronized boolean load(File file) {
        modelFile = file;
        try {
            if (file != null && file.isFile()) {
                model = IntentModel.load(file);
                note = "已加载 " + file.getName() + " · 样本 " + model.trainedSamples
                        + " · 准确率 " + String.format("%.1f%%", model.valAccuracy * 100);
                cache.clear();
                return true;
            }
            model = null;
            note = "未找到模型文件";
        } catch (Exception e) {
            model = null;
            note = "模型加载失败: " + e.getMessage();
        }
        return false;
    }

    public static synchronized void install(IntentModel m) {
        model = m;
        note = m == null ? "已清空模型" : "内存模型 · 准确率 " + String.format("%.1f%%", m.valAccuracy * 100);
        cache.clear();
    }

    /** 直接从字符串装载（压缩包安装时可读取模组内置模型，无需落盘）。 */
    public static synchronized boolean loadText(String json) {
        try {
            IntentModel m = IntentModel.loadText(json);
            model = m;
            note = "内置模型 · 样本 " + m.trainedSamples
                    + " · 准确率 " + String.format("%.1f%%", m.valAccuracy * 100);
            cache.clear();
            return true;
        } catch (Exception e) {
            note = "内置模型解析失败: " + e.getMessage();
            return false;
        }
    }

    public static boolean ready() {
        return model != null;
    }

    public static IntentModel model() {
        return model;
    }

    public static File modelFile() {
        return modelFile;
    }

    public static IntentModel.Prediction predict(String text) {
        IntentModel m = model;
        if (m == null) return null;
        String key = TextNormalizer.normalize(text);
        long t0 = System.nanoTime();
        IntentModel.Prediction p = cache.get(key);
        if (p != null) {
            hits.incrementAndGet();
        } else {
            p = m.predict(key);
            cache.put(key, p);
        }
        nanos.addAndGet(System.nanoTime() - t0);
        calls.incrementAndGet();
        return p;
    }

    public static void setPort(int p) {
        port = p;
    }

    public static int port() {
        return port;
    }

    public static String endpoint() {
        return port > 0 ? "http://127.0.0.1:" + port : "";
    }

    public static String status() {
        IntentModel m = model;
        if (m == null) return "推理服务待训练 · " + note;
        long c = calls.get();
        double avgMs = c == 0 ? 0 : nanos.get() / 1_000_000.0 / c;
        return String.format("模型就绪 · %d 类 · 验证 %.1f%% · 调用 %d 次 · 平均 %.2fms",
                m.labels.length, m.valAccuracy * 100, c, avgMs);
    }

    public static String note() {
        return note;
    }

    public static Map<String, Object> health() {
        IntentModel m = model;
        long c = calls.get();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ready", m != null);
        out.put("note", note);
        out.put("endpoint", endpoint());
        if (m != null) {
            out.put("labels", java.util.Arrays.asList(m.labels));
            out.put("classes", m.labels.length);
            out.put("dim", m.dim);
            out.put("samples", m.trainedSamples);
            out.put("valAccuracy", m.valAccuracy);
            out.put("datasetHash", m.datasetHash);
            out.put("trainedAt", m.trainedAt);
            out.put("modelBytes", m.sizeBytes());
        }
        out.put("calls", c);
        out.put("cacheHits", hits.get());
        out.put("avgLatencyMs", c == 0 ? 0.0 : nanos.get() / 1_000_000.0 / c);
        out.put("cacheSize", cache.size());
        return out;
    }

    public static void resetStats() {
        calls.set(0);
        hits.set(0);
        nanos.set(0);
    }
}
