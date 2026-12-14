package ai.ml;

import arc.Core;
import arc.Events;
import arc.util.Log;
import arc.util.Timer;
import mindustry.Vars;
import mindustry.game.EventType;
import mindustry.mod.Mods.LoadedMod;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * AI 运行时编排：启动采集 → 训练 → 导出 → 推理服务，并保持增量更新。
 *
 * 存储策略：所有文件统一落在 StorageConfig 解析出的单一根目录（默认即模组目录下的 ai/）。
 * 目录不可写时切换为只读内存模式，全程不写磁盘；删除模组目录即完成卸载，不留任何外部残留。
 */
public final class AiPipeline {

    public static final int DEFAULT_PORT = 8787;
    private static final long TELEMETRY_MS = 30000L;
    private static final int KEEP_TELEMETRY = 1500;
    private static final int KEEP_INTERACTIONS = 4000;

    private static volatile boolean installed;
    private static volatile boolean training;
    private static volatile String report = "尚未启动";
    private static volatile int pendingInteractions;
    private static long lastTelemetry;
    private static long lastCheck;

    private static RecordStore store;
    private static LocalHttpApi api;
    private static File storageRoot;
    private static File dataDir;
    private static File modelDir;
    private static boolean persistent;
    private static volatile boolean staticCollected;
    private static volatile boolean retrievalBuilding;

    /** 只读模式下的增量交互样本（有上限，不落盘）。 */
    private static final List<Sample> memorySamples = Collections.synchronizedList(new ArrayList<>());

    private AiPipeline() {}

    public static synchronized void install() {
        if (installed) return;
        installed = true;
        try {
            LoadedMod mod = Vars.mods.locateMod("破晓");
            File modAiDir = mod != null
                    ? new File(mod.root.file(), "ai")
                    : new File("ai").getAbsoluteFile();

            StorageConfig.resolve(modAiDir, readConfigText(mod));
            storageRoot = StorageConfig.root();
            persistent = StorageConfig.writable();

            boolean loaded = loadBundledModel(mod);

            if (persistent) {
                dataDir = StorageConfig.dataDir();
                modelDir = StorageConfig.modelDir();
                if (!dataDir.exists()) dataDir.mkdirs();
                if (!modelDir.exists()) modelDir.mkdirs();

                Cleanup.markInstalled(storageRoot);
                Cleanup.sweepTempFiles(storageRoot);
                try {
                    List<String> legacy = Cleanup.sweepLegacy(
                            Core.settings.getDataDirectory().file(), storageRoot);
                    if (!legacy.isEmpty()) Log.info("[破晓AI] 已清理历史残留: " + legacy);
                } catch (Throwable ignored) { }

                store = new RecordStore(dataDir);
                int dropped = store.compactIfNeeded(KEEP_TELEMETRY, KEEP_INTERACTIONS);
                if (dropped > 0) Log.info("[破晓AI] 数据仓压缩完成，移除 " + dropped + " 条过期记录");

                File persisted = new File(modelDir, TrainingPipeline.MODEL_FILE);
                if (persisted.isFile()) {
                    loaded = InferenceService.load(persisted) || loaded;
                }
                buildRetrievalAsync();
            }

            api = new LocalHttpApi();
            boolean served = api.start(DEFAULT_PORT);

            report = loaded ? "已加载模型" : "无可用模型，开始自举训练";
            Log.info("[破晓AI] 存储: " + StorageConfig.describe() + "，已有记录 "
                    + (store == null ? 0 : store.size()) + " 条");
            if (!StorageConfig.warning().isEmpty()) Log.warn("[破晓AI] " + StorageConfig.warning());
            Log.info("[破晓AI] 推理服务: " + (served ? InferenceService.endpoint() + "/predict" : "未启动（端口占用）"));

            if (!loaded) trainAsync();

            Timer.schedule(() -> Core.app.post(AiPipeline::tick), 6f, 6f);
            Events.on(EventType.ClientLoadEvent.class, e -> Core.app.post(AiPipeline::collectStatic));
        } catch (Throwable t) {
            Log.err("[破晓AI] 初始化失败", t);
            report = "初始化失败：" + t;
            if (storageRoot == null) installed = false;
        }
    }

    public static void ensureStarted() {
        if (!installed) install();
    }

    private static String readConfigText(LoadedMod mod) {
        if (mod == null) return null;
        try {
            var cfg = mod.root.child("ai").child(StorageConfig.CONFIG);
            return cfg.exists() ? cfg.readString() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean loadBundledModel(LoadedMod mod) {
        if (mod == null) return false;
        try {
            var file = mod.root.child("ai").child("model").child(TrainingPipeline.MODEL_FILE);
            if (!file.exists()) return false;
            return InferenceService.loadText(file.readString());
        } catch (Throwable t) {
            Log.err("[破晓AI] 内置模型读取失败", t);
            return false;
        }
    }

    /** 游戏内容与本地化文本只采集一次（重进地图不重复扫描）。 */
    private static void collectStatic() {
        if (store == null || staticCollected) return;
        staticCollected = true;
        try {
            DataCollector.collectContent(store);
            File bundles = null;
            try {
                var mod = Vars.mods.locateMod("破晓");
                if (mod != null) {
                    File candidate = new File(mod.root.file(), "bundles");
                    if (candidate.isDirectory()) bundles = candidate;
                }
            } catch (Throwable ignored) { }
            if (bundles != null) DataCollector.collectLocale(bundles, store);
            try {
                var mod2 = Vars.mods.locateMod("破晓");
                if (mod2 != null) {
                    var kb = mod2.root.child("ai").child("data").child("knowledge")
                            .child("mindustry-zh.jsonl");
                    if (kb.exists()) DataCollector.collectKnowledge(kb.readString(), store);
                }
            } catch (Throwable ignored) { }
            report = "采集完成，共 " + store.size() + " 条记录";
            buildRetrievalAsync();
        } catch (Throwable t) {
            Log.err("[破晓AI] 静态采集失败", t);
        }
    }

    private static void tick() {
        if (store == null) return;
        long now = System.currentTimeMillis();
        if (!staticCollected && Vars.content != null) {
            collectStatic();
        }
        if (now - lastTelemetry >= TELEMETRY_MS) {
            lastTelemetry = now;
            DataCollector.collectTelemetry(store);
        }
        if (now - lastCheck >= 15000) {
            lastCheck = now;
            if (pendingInteractions >= 20 && !training) {
                pendingInteractions = 0;
                trainAsync();
            }
        }
    }

    public static void observeInteraction(String query, String reply, String label, String entityId) {
        if (query == null || query.trim().isEmpty()) return;

        if (persistent && store != null) {
            try {
                int added = DataCollector.interaction(store, query, reply, label, entityId);
                // 只有可信标签的新样本才计入训练触发，避免为无标签样本空转训练
                if (added > 0 && DatasetBuilder.validLabel(label)) pendingInteractions += added;
            } catch (Throwable ignored) { }
            return;
        }

        // 只读模式：仅可信标签进入内存样本，不写磁盘
        if (!DatasetBuilder.validLabel(label)) return;
        synchronized (memorySamples) {
            memorySamples.add(new Sample(query, label));
            while (memorySamples.size() > 400) memorySamples.remove(0);
        }
        bumpAndMaybeTrain();
    }

    /** 用户显式纠错：真值样本，优先级最高。 */
    public static void recordCorrection(String query, String intent) {
        if (query == null || query.trim().isEmpty()) return;
        if (!DatasetBuilder.validLabel(intent)) return;

        if (persistent && store != null) {
            try {
                pendingInteractions += DataCollector.correction(store, query, intent);
            } catch (Throwable ignored) { }
            return;
        }
        synchronized (memorySamples) {
            memorySamples.add(new Sample(query, intent));
            while (memorySamples.size() > 400) memorySamples.remove(0);
        }
        bumpAndMaybeTrain();
    }

    private static void bumpAndMaybeTrain() {
        if (++pendingInteractions >= 20 && !training) {
            pendingInteractions = 0;
            trainAsync();
        }
    }

    private static void trainAsync() {
        if (training) return;
        if (persistent && store == null) return;
        training = true;
        report = "训练中…";
        Thread worker = new Thread(() -> {
            try {
                if (persistent) {
                    TrainingPipeline.Outcome outcome =
                            TrainingPipeline.run(store, modelDir, true);
                    report = outcome.message;
                    if (outcome.exported) {
                        InferenceService.load(new File(modelDir, TrainingPipeline.MODEL_FILE));
                        Log.info("[破晓AI] 模型已热更新：" + outcome.message);
                    } else {
                        Log.info("[破晓AI] " + outcome.message);
                    }
                } else {
                    List<Sample> samples = new ArrayList<>(SeedCorpus.samples());
                    synchronized (memorySamples) {
                        samples.addAll(memorySamples);
                    }
                    TrainingPipeline.Outcome outcome = TrainingPipeline.runMemory(samples);
                    report = outcome.message;
                    if (outcome.model != null) {
                        InferenceService.install(outcome.model);
                        Log.info("[破晓AI] 内存模型已更新：" + outcome.message);
                    }
                }
            } catch (Throwable t) {
                report = "训练失败：" + t;
                Log.err("[破晓AI] 训练失败", t);
            } finally {
                training = false;
            }
        }, "dawn-ai-training");
        worker.setDaemon(true);
        worker.start();
    }

    private static void buildRetrievalAsync() {
        if (store == null || retrievalBuilding) return;
        retrievalBuilding = true;
        Thread worker = new Thread(() -> {
            try {
                RetrievalIndex.build(store);
            } catch (Throwable t) {
                Log.err("[破晓AI] 资料索引构建失败", t);
            } finally {
                retrievalBuilding = false;
            }
        }, "dawn-ai-index");
        worker.setDaemon(true);
        worker.start();
    }

    /** 规则与模型都无法处理时的本地资料检索兜底，返回 null 表示没有可用结果。 */
    public static String retrieve(String query) {
        if (!RetrievalIndex.ready()) return null;
        List<RetrievalIndex.Hit> hits = RetrievalIndex.search(query, 3);
        if (hits.isEmpty()) return null;
        StringBuilder sb = new StringBuilder("【本地资料库】没有完全匹配的意图，以下是相关条目：");
        for (RetrievalIndex.Hit hit : hits) {
            sb.append('\n').append("- ").append(snippet(hit.text, 90));
        }
        return sb.toString();
    }

    private static String snippet(String text, int max) {
        if (text == null) return "";
        String trimmed = text.replace('\n', ' ').trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max) + "…";
    }

    /** 清除采集数据与训练产物；随模组预置的模型保留，AI 能力不受影响。 */
    public static synchronized String cleanupData() {
        if (!persistent || storageRoot == null) {
            return "只读内存模式：未在磁盘写入任何文件，无需清理";
        }
        if (training) return "训练正在进行，请稍后再清理";
        List<String> removed = Cleanup.purgeData(storageRoot);
        staticCollected = false;
        pendingInteractions = 0;
        InferenceService.resetStats();
        try {
            if (!dataDir.exists()) dataDir.mkdirs();
            store = new RecordStore(dataDir);
        } catch (Throwable t) {
            store = null;
        }
        return removed.isEmpty()
                ? "没有可清理的运行数据（当前已是最简状态）"
                : "已清理 " + String.join("、", removed) + "，随后会自动重新采集";
    }

    public static String status() {
        return InferenceService.status();
    }

    public static String storageInfo() {
        return StorageConfig.describe();
    }

    public static String detail() {
        StringBuilder sb = new StringBuilder();
        sb.append("推理服务：").append(InferenceService.endpoint().isEmpty()
                ? "未启动" : InferenceService.endpoint() + "/predict").append('\n');
        sb.append("存储：").append(storageRoot == null ? "未初始化" : StorageConfig.describe()).append('\n');
        sb.append("数据规模：").append(store == null ? 0 : store.size()).append(" 条");
        if (store != null) {
            var counts = store.sourceCounts();
            if (!counts.isEmpty()) {
                sb.append("（");
                boolean first = true;
                for (var entry : counts.entrySet()) {
                    if (!first) sb.append("，");
                    first = false;
                    sb.append(entry.getKey()).append(' ').append(entry.getValue());
                }
                sb.append("）");
            }
        } else {
            sb.append("（只读内存模式，交互样本 ")
                    .append(memorySamples.size()).append(" 条）");
        }
        sb.append('\n');
        sb.append("资料索引：").append(RetrievalIndex.ready()
                ? RetrievalIndex.size() + " 条" : (retrievalBuilding ? "构建中" : "未构建")).append('\n');
        sb.append("向量库：").append(RetrievalIndex.ready()
                ? RetrievalIndex.stats().get("backend") + " / " + RetrievalIndex.size() + " 条 / "
                + RetrievalIndex.stats().get("dim") + " 维" : "未构建").append('\n');
        sb.append("模型状态：").append(InferenceService.note()).append('\n');
        sb.append("运行报告：").append(report);
        return sb.toString();
    }

    public static RecordStore store() {
        return store;
    }

    public static LocalHttpApi service() {
        return api;
    }
}
