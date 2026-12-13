package ai.ml;

import ai.assistant.nlp.TextNormalizer;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 轻量意图模型（softmax 线性分类器）。
 * 权重以 JSON 形式导出，游戏内与离线工具共用同一份产物。
 */
public final class IntentModel {

    public static final String FORMAT = "dawn-intent-model";
    public static final int VERSION = 1;

    public int dim;
    public int featureVersion = FeatureHasher.VERSION;
    public String[] labels = new String[0];
    public float[][] weights = new float[0][];
    public float[] bias = new float[0];

    public String datasetHash = "";
    public long trainedAt;
    public int trainedSamples;
    public double valAccuracy;
    public String note = "";

    public static final class Prediction {
        public final String label;
        public final float confidence;
        public final float[] scores;
        public final String[] labels;

        public Prediction(String label, float confidence, float[] scores, String[] labels) {
            this.label = label;
            this.confidence = confidence;
            this.scores = scores;
            this.labels = labels;
        }

        public float probabilityOf(String name) {
            if (name == null) return 0f;
            for (int i = 0; i < labels.length; i++) {
                if (name.equals(labels[i])) return scores[i];
            }
            return 0f;
        }
    }

    public float[] probabilities(float[] x) {
        int c = labels.length;
        float[] logits = new float[c];
        float max = -Float.MAX_VALUE;
        for (int i = 0; i < c; i++) {
            float s = bias[i];
            float[] w = weights[i];
            for (int k = 0; k < dim && k < x.length; k++) {
                s += w[k] * x[k];
            }
            logits[i] = s;
            if (s > max) max = s;
        }
        double sum = 0;
        for (int i = 0; i < c; i++) {
            logits[i] = (float) Math.exp(logits[i] - max);
            sum += logits[i];
        }
        float[] p = new float[c];
        if (sum <= 0) return p;
        for (int i = 0; i < c; i++) p[i] = (float) (logits[i] / sum);
        return p;
    }

    public Prediction predict(String text) {
        String norm = TextNormalizer.normalize(text);
        float[] x = FeatureHasher.hash(norm, dim);
        float[] p = probabilities(x);
        int best = 0;
        for (int i = 1; i < p.length; i++) {
            if (p[i] > p[best]) best = i;
        }
        return new Prediction(labels[best], p[best], p, labels);
    }

    public String toJsonString() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("format", FORMAT);
        m.put("version", VERSION);
        m.put("dim", dim);
        m.put("featureVersion", featureVersion);
        m.put("labels", Arrays.asList(labels));
        m.put("bias", bias);
        m.put("weights", Arrays.asList(weights));
        m.put("datasetHash", datasetHash);
        m.put("trainedAt", trainedAt);
        m.put("trainedSamples", trainedSamples);
        m.put("valAccuracy", valAccuracy);
        m.put("note", note);
        return Json.write(m);
    }

    public void save(File file) throws IOException {
        File dir = file.getParentFile();
        if (dir != null && !dir.exists() && !dir.mkdirs()) {
            throw new IOException("无法创建模型目录: " + dir);
        }
        String json = toJsonString();

        File tmp = new File(file.getPath() + ".tmp");
        try (Writer w = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
            w.write(json);
        }
        try {
            java.nio.file.Files.move(tmp.toPath(), file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            try (Writer w = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
                w.write(json);
            }
            if (!tmp.delete()) tmp.deleteOnExit();
        }
    }

    public static IntentModel load(File file) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (Reader r = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            char[] buf = new char[8192];
            int n;
            while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
        }
        return loadText(sb.toString());
    }

    @SuppressWarnings("unchecked")
    public static IntentModel loadText(String json) throws IOException {
        Object parsed;
        try {
            parsed = Json.parse(json);
        } catch (RuntimeException e) {
            throw new IOException("模型文件不是合法 JSON: " + e.getMessage(), e);
        }
        if (!(parsed instanceof Map<?, ?> raw)) throw new IOException("模型文件结构错误");
        Map<String, Object> m = (Map<String, Object>) raw;
        if (!FORMAT.equals(m.get("format"))) throw new IOException("模型格式不匹配");

        IntentModel model = new IntentModel();
        model.dim = intOf(m.get("dim"), 0);
        model.featureVersion = intOf(m.get("featureVersion"), 0);
        if (model.featureVersion != FeatureHasher.VERSION) {
            throw new IOException("特征方案版本不匹配（模型 " + model.featureVersion
                    + "，当前 " + FeatureHasher.VERSION + "），需重新训练");
        }
        model.labels = stringsOf(m.get("labels"));
        model.bias = floatsOf(m.get("bias"));
        List<Object> rows = (List<Object>) m.get("weights");
        if (rows == null || rows.size() != model.labels.length) throw new IOException("模型权重行数不匹配");
        model.weights = new float[rows.size()][];
        for (int i = 0; i < rows.size(); i++) {
            model.weights[i] = floatsOf(rows.get(i));
            if (model.weights[i].length != model.dim) throw new IOException("模型维度不匹配");
        }
        if (model.bias.length != model.labels.length) throw new IOException("模型偏置长度不匹配");
        if (model.dim <= 0 || model.labels.length == 0) throw new IOException("模型内容为空");

        model.datasetHash = stringOf(m.get("datasetHash"));
        model.trainedAt = longOf(m.get("trainedAt"));
        model.trainedSamples = intOf(m.get("trainedSamples"), 0);
        model.valAccuracy = doubleOf(m.get("valAccuracy"));
        model.note = stringOf(m.get("note"));
        return model;
    }

    public long sizeBytes() {
        long n = (long) dim * labels.length * 4L;
        return n + labels.length * 4L;
    }

    private static String stringOf(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static int intOf(Object o, int def) {
        return o instanceof Number n ? n.intValue() : def;
    }

    private static long longOf(Object o) {
        return o instanceof Number n ? n.longValue() : 0L;
    }

    private static double doubleOf(Object o) {
        return o instanceof Number n ? n.doubleValue() : 0d;
    }

    private static String[] stringsOf(Object o) {
        if (!(o instanceof List<?> list)) return new String[0];
        String[] out = new String[list.size()];
        for (int i = 0; i < list.size(); i++) out[i] = String.valueOf(list.get(i));
        return out;
    }

    private static float[] floatsOf(Object o) {
        if (!(o instanceof List<?> list)) return new float[0];
        float[] out = new float[list.size()];
        for (int i = 0; i < list.size(); i++) {
            Object v = list.get(i);
            out[i] = v instanceof Number n ? n.floatValue() : 0f;
        }
        return out;
    }

    public List<String> labelList() {
        return new ArrayList<>(Arrays.asList(labels));
    }
}
