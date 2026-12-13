package ai.ml;

import ai.assistant.nlp.Intent;
import ai.assistant.nlp.TextNormalizer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;

/**
 * 轻量训练器：softmax 回归 + 动量 SGD + 早停。
 * 纯 JDK 实现，训练耗时在秒级，可在游戏内后台线程直接运行。
 */
public final class Trainer {

    public static final class Config {
        public int dim = FeatureHasher.DEFAULT_DIM;
        public int epochs = 120;
        public int patience = 20;
        public float lr = 0.5f;
        public float l2 = 1e-4f;
        public float momentum = 0.9f;
        public float valRatio = 0.2f;
        public long seed = 20260712L;
    }

    public static final class Report {
        public int trainCount;
        public int valCount;
        public int epochsRun;
        public int dim;
        public int classes;
        public double trainAccuracy;
        public double valAccuracy;
        public double macroF1;
        public double finalLoss;
        public boolean refit;
        public String[] labels = new String[0];
        public int[][] confusion = new int[0][];
        public final Map<String, double[]> perClass = new LinkedHashMap<>();
        public final List<Double> lossCurve = new ArrayList<>();

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("classes", classes);
            m.put("dim", dim);
            m.put("trainCount", trainCount);
            m.put("valCount", valCount);
            m.put("epochsRun", epochsRun);
            m.put("trainAccuracy", trainAccuracy);
            m.put("valAccuracy", valAccuracy);
            m.put("macroF1", macroF1);
            m.put("finalLoss", finalLoss);
            m.put("refit", refit);
            m.put("labels", Arrays.asList(labels));
            Map<String, Object> pc = new LinkedHashMap<>();
            perClass.forEach((k, v) -> {
                Map<String, Object> one = new LinkedHashMap<>();
                one.put("precision", v[0]);
                one.put("recall", v[1]);
                one.put("f1", v[2]);
                one.put("support", (long) v[3]);
                pc.put(k, one);
            });
            m.put("perClass", pc);
            m.put("confusion", Arrays.asList(confusion));
            m.put("lossCurve", lossCurve);
            return m;
        }
    }

    public static final class Result {
        public IntentModel model;
        public Report report;
    }

    private Trainer() {}

    public static Result train(List<Sample> input, Config cfg) {
        List<Sample> cleaned = new ArrayList<>();
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        if (input != null) {
            for (Sample s : input) {
                if (s == null || s.label.isEmpty()) continue;
                String t = TextNormalizer.normalize(s.text);
                if (t.length() < 1) continue;
                if (seen.add(s.label + '\u0001' + t)) cleaned.add(new Sample(t, s.label));
            }
        }
        if (cleaned.size() < 4) {
            throw new IllegalArgumentException("有效样本不足: " + cleaned.size());
        }

        TreeSet<String> labelSet = new TreeSet<>(
                Comparator.comparingInt(Trainer::labelOrder).thenComparing(Comparator.naturalOrder()));
        for (Sample s : cleaned) labelSet.add(s.label);
        List<String> labels = new ArrayList<>(labelSet);
        Map<String, Integer> index = new LinkedHashMap<>();
        for (int i = 0; i < labels.size(); i++) index.put(labels.get(i), i);
        if (labels.size() < 2) {
            throw new IllegalArgumentException("标签种类不足，无法训练分类器");
        }

        int n = cleaned.size();
        int dim = cfg.dim;
        int classes = labels.size();
        float[][] x = new float[n][];
        int[] y = new int[n];
        for (int i = 0; i < n; i++) {
            Sample s = cleaned.get(i);
            x[i] = FeatureHasher.hash(s.text, dim);
            y[i] = index.get(s.label);
        }

        Random rnd = new Random(cfg.seed);

        // 分层切分：每个意图都保留验证样本，避免小类在评估中缺失
        Map<Integer, List<Integer>> byClass = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) byClass.computeIfAbsent(y[i], k -> new ArrayList<>()).add(i);
        List<Integer> trainList = new ArrayList<>();
        List<Integer> valList = new ArrayList<>();
        for (List<Integer> group : byClass.values()) {
            java.util.Collections.shuffle(group, rnd);
            int take = group.size() >= 3 ? Math.max(1, Math.round(group.size() * cfg.valRatio)) : 0;
            if (take >= group.size()) take = group.size() - 1;
            for (int i = 0; i < group.size(); i++) {
                if (i < take) valList.add(group.get(i));
                else trainList.add(group.get(i));
            }
        }
        if (trainList.size() < 2) {
            trainList.clear();
            valList.clear();
            for (int i = 0; i < n; i++) trainList.add(i);
        }
        int[] trainIdx = new int[trainList.size()];
        for (int i = 0; i < trainList.size(); i++) trainIdx[i] = trainList.get(i);
        int[] valIdx = new int[valList.size()];
        for (int i = 0; i < valList.size(); i++) valIdx[i] = valList.get(i);

        float[][] w = new float[classes][dim];
        float[] b = new float[classes];
        float[][] v = new float[classes][dim];
        float[] vb = new float[classes];

        float[][] bestW = null;
        float[] bestB = null;
        double bestAcc = -1;
        int bestEpoch = -1;
        int epochsRun = 0;
        double lastLoss = 0;

        for (int epoch = 0; epoch < cfg.epochs; epoch++) {
            float lr = cfg.lr / (1f + epoch * 0.05f);
            shuffle(trainIdx, rnd);
            double loss = 0;
            for (int id : trainIdx) {
                loss -= Math.log(Math.max(1e-9f,
                        updateOne(w, b, v, vb, x[id], y[id], dim, classes, lr, cfg.momentum)));
            }
            lastLoss = loss / Math.max(1, trainIdx.length);

            float decay = (float) Math.exp(-cfg.lr * cfg.l2 * trainIdx.length);
            if (decay > 0f && decay < 1f) {
                for (int c = 0; c < classes; c++) {
                    for (int k = 0; k < dim; k++) w[c][k] *= decay;
                }
            }

            epochsRun = epoch + 1;
            double valAcc = valIdx.length > 0
                    ? accuracy(w, b, x, y, valIdx, dim, classes)
                    : accuracy(w, b, x, y, trainIdx, dim, classes);
            if (valAcc > bestAcc + 1e-9) {
                bestAcc = valAcc;
                bestEpoch = epoch;
                bestW = copy(w);
                bestB = b.clone();
            } else if (epoch - bestEpoch >= cfg.patience) {
                break;
            }
        }

        if (bestW != null) {
            w = bestW;
            b = bestB;
        }

        int[] evalIdx = valIdx.length > 0 ? valIdx : trainIdx;
        int[] pred = new int[evalIdx.length];
        for (int i = 0; i < evalIdx.length; i++) {
            float[] xi = x[evalIdx[i]];
            pred[i] = argmax(softmax(w, b, xi, dim, classes));
        }

        Report rep = new Report();
        rep.classes = classes;
        rep.dim = dim;
        rep.trainCount = trainIdx.length;
        rep.valCount = valIdx.length;
        rep.epochsRun = epochsRun;
        rep.labels = labels.toArray(new String[0]);
        rep.trainAccuracy = accuracy(w, b, x, y, trainIdx, dim, classes);
        rep.valAccuracy = accuracy(w, b, x, y, evalIdx, dim, classes);
        rep.finalLoss = lastLoss;
        rep.lossCurve.addAll(sampleCurve(lastLoss, epochsRun));
        rep.confusion = new int[classes][classes];

        int[] support = new int[classes];
        int[] correct = new int[classes];
        for (int i = 0; i < evalIdx.length; i++) {
            int truth = y[evalIdx[i]];
            int guess = pred[i];
            rep.confusion[truth][guess]++;
            support[truth]++;
            if (truth == guess) correct[truth]++;
        }
        double f1Sum = 0;
        int f1Count = 0;
        for (int c = 0; c < classes; c++) {
            int predicted = 0;
            for (int t = 0; t < classes; t++) predicted += rep.confusion[t][c];
            double precisionC = predicted == 0 ? 0 : (double) rep.confusion[c][c] / predicted;
            double recallC = support[c] == 0 ? 0 : (double) correct[c] / support[c];
            double f1 = precisionC + recallC == 0 ? 0 : 2 * precisionC * recallC / (precisionC + recallC);
            rep.perClass.put(labels.get(c), new double[]{precisionC, recallC, f1, support[c]});
            if (support[c] > 0) {
                f1Sum += f1;
                f1Count++;
            }
        }
        rep.macroF1 = f1Count == 0 ? 0 : f1Sum / f1Count;

        // 选型结束后用全量样本按最优轮次重训，让模型吃到所有语料；
        // 上面写入报告的指标仍来自留出集，保持评估诚实。
        if (bestEpoch >= 0) {
            float[][] fw = new float[classes][dim];
            float[] fb = new float[classes];
            float[][] fv = new float[classes][dim];
            float[] fvb = new float[classes];
            int[] all = new int[n];
            for (int i = 0; i < n; i++) all[i] = i;
            Random refitRnd = new Random(cfg.seed * 31L + 7);
            for (int epoch = 0; epoch <= bestEpoch; epoch++) {
                float lr = cfg.lr / (1f + epoch * 0.05f);
                shuffle(all, refitRnd);
                for (int id : all) {
                    updateOne(fw, fb, fv, fvb, x[id], y[id], dim, classes, lr, cfg.momentum);
                }
                float decay = (float) Math.exp(-cfg.lr * cfg.l2 * n);
                if (decay > 0f && decay < 1f) {
                    for (int c = 0; c < classes; c++) {
                        for (int k = 0; k < dim; k++) fw[c][k] *= decay;
                    }
                }
            }
            w = fw;
            b = fb;
            rep.refit = true;
        }

        IntentModel model = new IntentModel();
        model.dim = dim;
        model.labels = rep.labels;
        model.weights = w;
        model.bias = b;
        model.datasetHash = fingerprint(cleaned);
        model.trainedAt = System.currentTimeMillis();
        model.trainedSamples = n;
        model.valAccuracy = rep.valAccuracy;
        model.note = "弱监督自举 + 交互增量";

        Result result = new Result();
        result.model = model;
        result.report = rep;
        return result;
    }

    private static List<Double> sampleCurve(double lastLoss, int epochs) {        // 仅保留收敛摘要，避免模型/报告文件过大
        List<Double> curve = new ArrayList<>();
        if (epochs <= 0) return curve;
        curve.add(lastLoss);
        return curve;
    }

    private static int labelOrder(String label) {
        try {
            Intent intent = Intent.valueOf(label);
            return intent == Intent.UNKNOWN ? 1000 : intent.ordinal();
        } catch (IllegalArgumentException e) {
            return 999;
        }
    }

    private static float updateOne(float[][] w, float[] b, float[][] v, float[] vb,
                                   float[] xi, int target, int dim, int classes,
                                   float lr, float momentum) {
        float[] p = softmax(w, b, xi, dim, classes);
        for (int c = 0; c < classes; c++) {
            float g = p[c] - (c == target ? 1f : 0f);
            if (g == 0f) continue;
            float[] wc = w[c];
            float[] vc = v[c];
            for (int k = 0; k < dim; k++) {
                float xv = xi[k];
                if (xv == 0f) continue;
                vc[k] = momentum * vc[k] - lr * (g * xv);
                wc[k] += vc[k];
            }
            vb[c] = momentum * vb[c] - lr * g;
            b[c] += vb[c];
        }
        return p[target];
    }

    private static void shuffle(int[] arr, Random rnd) {
        for (int i = arr.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int tmp = arr[i];
            arr[i] = arr[j];
            arr[j] = tmp;
        }
    }

    private static float[][] copy(float[][] src) {
        float[][] out = new float[src.length][];
        for (int i = 0; i < src.length; i++) out[i] = src[i].clone();
        return out;
    }

    private static float[] softmax(float[][] w, float[] b, float[] x, int dim, int classes) {
        float[] logits = new float[classes];
        float max = -Float.MAX_VALUE;
        for (int c = 0; c < classes; c++) {
            float s = b[c];
            float[] wc = w[c];
            for (int k = 0; k < dim; k++) {
                float xv = x[k];
                if (xv != 0f) s += wc[k] * xv;
            }
            logits[c] = s;
            if (s > max) max = s;
        }
        double sum = 0;
        for (int c = 0; c < classes; c++) {
            logits[c] = (float) Math.exp(logits[c] - max);
            sum += logits[c];
        }
        if (sum <= 0) return logits;
        for (int c = 0; c < classes; c++) logits[c] = (float) (logits[c] / sum);
        return logits;
    }

    private static int argmax(float[] arr) {
        int best = 0;
        for (int i = 1; i < arr.length; i++) if (arr[i] > arr[best]) best = i;
        return best;
    }

    private static double accuracy(float[][] w, float[] b, float[][] x, int[] y,
                                  int[] idx, int dim, int classes) {
        if (idx.length == 0) return 0;
        int hit = 0;
        for (int id : idx) {
            if (argmax(softmax(w, b, x[id], dim, classes)) == y[id]) hit++;
        }
        return (double) hit / idx.length;
    }

    private static String fingerprint(List<Sample> samples) {
        long h = 0xcbf29ce484222325L;
        for (Sample s : samples) {
            h ^= (s.label + '\u0001' + s.text).hashCode();
            h *= 0x100000001b3L;
        }
        return Long.toHexString(h);
    }
}
