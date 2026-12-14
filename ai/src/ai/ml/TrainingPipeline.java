package ai.ml;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 训练流水线：读取数据仓 → 构建数据集 → 训练 → 评估 → 导出模型与报告。
 * 全流程自动完成，导出后由推理服务热加载。
 */
public final class TrainingPipeline {

    public static final String MODEL_FILE = "intent-model.json";
    public static final String METRICS_FILE = "metrics.json";
    public static final String DATASET_FILE = "dataset.jsonl";
    public static final int MIN_SAMPLES = 40;

    public static final class Outcome {
        public IntentModel model;
        public Trainer.Report report;
        public boolean exported;
        public String message = "";
        public File modelFile;
        public int samples;
        public int corpus;
        public String corpusSource = "memory";
        public double accuracy;
    }

    private TrainingPipeline() {}

    /** 只读模式：用内存样本训练，不写任何文件，模型直接交给推理服务。 */
    public static synchronized Outcome runMemory(List<Sample> samples) {
        Outcome out = new Outcome();
        out.samples = samples == null ? 0 : samples.size();
        if (samples == null || samples.size() < MIN_SAMPLES) {
            out.message = "样本不足 (" + out.samples + ")，暂不训练";
            return out;
        }
        Trainer.Result result;
        try {
            result = Trainer.train(samples, new Trainer.Config());
        } catch (RuntimeException e) {
            out.message = "训练失败: " + e.getMessage();
            return out;
        }
        out.model = result.model;
        out.report = result.report;
        out.exported = false;
        out.accuracy = result.report.valAccuracy;
        out.message = String.format("内存训练完成：%d 样本 / %d 类，验证准确率 %.1f%%，宏平均 F1 %.3f",
                result.report.trainCount + result.report.valCount,
                result.report.classes,
                result.report.valAccuracy * 100,
                result.report.macroF1);
        return out;
    }

    public static synchronized Outcome run(RecordStore store, File modelDir, boolean includeSeed) {
        Outcome out = new Outcome();
        long started = System.currentTimeMillis();
        File modelFile = new File(modelDir, MODEL_FILE);
        out.modelFile = modelFile;

        if (store == null || modelDir == null) {
            out.message = "训练上下文缺失";
            return out;
        }
        if (!modelDir.exists() && !modelDir.mkdirs()) {
            out.message = "无法创建模型目录: " + modelDir;
            return out;
        }

        List<DataRecord> records = store.readAll();
        // 优先使用显式安装的语料包；没有则在内存里按需合成，避免把大文件塞进模组
        List<Sample> corpus = CorpusPack.sample(store.dir(), 200);
        out.corpusSource = corpus.isEmpty() ? "memory" : "pack";
        if (corpus.isEmpty()) {
            corpus = SampleFactory.trainingSample(SampleFactory.TRAIN_PER_LABEL);
        }
        out.corpus = corpus.size();
        List<Sample> samples = DatasetBuilder.build(records, includeSeed, corpus);
        out.samples = samples.size();
        if (samples.size() < MIN_SAMPLES) {
            out.message = "样本不足 (" + samples.size() + ")，暂不训练";
            return out;
        }

        Trainer.Result result;
        try {
            result = Trainer.train(samples, new Trainer.Config());
        } catch (RuntimeException e) {
            out.message = "训练失败: " + e.getMessage();
            return out;
        }

        IntentModel previous = null;
        try {
            if (modelFile.isFile()) previous = IntentModel.load(modelFile);
        } catch (Exception ignored) { }

        boolean better = previous == null || result.report.valAccuracy >= previous.valAccuracy - 0.03;
        try {
            if (better) {
                result.model.save(modelFile);
                out.exported = true;
            }
        } catch (Exception e) {
            out.message = "模型导出失败: " + e.getMessage();
        }

        writeDataset(store.dir(), samples);
        writeMetrics(store.dir(), out, result, started, previous);
        store.markModel(better ? MODEL_FILE : "kept-previous", result.report.valAccuracy);

        out.model = result.model;
        out.report = result.report;
        out.accuracy = result.report.valAccuracy;
        if (out.message.isEmpty()) {
            out.message = String.format("训练完成：%d 样本 / %d 类，验证准确率 %.1f%%，宏平均 F1 %.3f%s",
                    result.report.trainCount + result.report.valCount,
                    result.report.classes,
                    result.report.valAccuracy * 100,
                    result.report.macroF1,
                    better ? "，已导出新模型" : "，保留旧模型");
        }
        return out;
    }

    private static void writeDataset(File dir, List<Sample> samples) {
        File f = new File(dir, DATASET_FILE);
        try (Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
            for (Sample s : samples) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("text", s.text);
                m.put("label", s.label);
                w.write(Json.write(m));
                w.write('\n');
            }
        } catch (Exception ignored) { }
    }

    private static void writeMetrics(File dir, Outcome out, Trainer.Result result,
                                     long started, IntentModel previous) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("updatedAt", System.currentTimeMillis());
        m.put("durationMs", System.currentTimeMillis() - started);
        m.put("samples", out.samples);
        m.put("corpus", out.corpus);
        m.put("corpusSource", out.corpusSource);
        m.put("exported", out.exported);
        m.put("previousAccuracy", previous == null ? 0.0 : previous.valAccuracy);
        m.put("report", result.report.toMap());
        m.put("message", out.message);
        File f = new File(dir, METRICS_FILE);
        try (Writer w = new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8)) {
            w.write(Json.write(m));
        } catch (Exception ignored) { }
    }
}
