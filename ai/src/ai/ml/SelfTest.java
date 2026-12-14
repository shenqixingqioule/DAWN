package ai.ml;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 离线自检 / 维护入口（不依赖游戏运行时）：
 * 采集本地化文本 → 构建数据集 → 训练 → 导出模型 → 冒烟推理 → 验证 HTTP 服务。
 * 用法：java -cp . ai.ml.SelfTest [模组根目录]
 */
public final class SelfTest {

    private SelfTest() {}

    public static void main(String[] args) throws Exception {
        File modRoot = new File(args.length > 0 ? args[0] : ".").getAbsoluteFile();
        File aiDir = new File(modRoot, "ai");
        System.out.println("== 破晓 AI 离线自检 ==");
        System.out.println("模组根目录: " + modRoot);
        if (!aiDir.isDirectory()) {
            System.out.println("[FAIL] 未找到 ai 目录: " + aiDir);
            System.exit(2);
        }

        File dataDir = new File(aiDir, "data");
        File modelDir = new File(aiDir, "model");

        RecordStore store = new RecordStore(dataDir);
        int before = store.size();
        int collected = ingestLocalization(modRoot, store);
        System.out.println("[采集] 本地化/元数据 +" + collected + " 条，累计 " + store.size()
                + " 条（此前 " + before + "）");

        int again = ingestLocalization(modRoot, store);
        boolean idempotent = again == 0;
        System.out.println("[清洗] 重复采集新增 " + again + " 条 → 去重" + (idempotent ? "通过" : "失败"));

        // 语料：生成器容量（内存合成）+ 可选外置包
        CorpusPack.Summary corpus = CorpusPack.verify(dataDir);
        int capacity = SampleFactory.fullSize(100000);
        List<Sample> generated = SampleFactory.trainingSample(SampleFactory.TRAIN_PER_LABEL);
        boolean corpusOk = capacity >= 100000 && generated.size() >= 200;
        System.out.println("[语料] 生成器可合成 " + capacity + " 条，训练抽样 " + generated.size()
                + " 条；外置包 " + (corpus.valid ? corpus.total + " 条" : "未安装（按需生成）")
                + " → " + (corpusOk ? "通过" : "失败"));

        TrainingPipeline.Outcome outcome = TrainingPipeline.run(store, modelDir, true);
        System.out.println("[训练] " + outcome.message);
        if (outcome.report == null) {
            System.out.println("[FAIL] 训练未产出报告");
            System.exit(1);
        }
        printReport(outcome.report);

        File modelFile = new File(modelDir, TrainingPipeline.MODEL_FILE);
        boolean loaded = InferenceService.load(modelFile);
        System.out.println("[部署] " + (loaded ? InferenceService.note() : "模型加载失败"));
        if (!loaded) System.exit(1);
        System.out.println("[模型] " + modelFile.getAbsolutePath() + "（"
                + modelFile.length() / 1024 + " KB）");

        String[][] cases = {
                {"硅怎么造", "RECIPE"},
                {"塑钢有什么用", "USAGE"},
                {"现在战况如何", "ANALYSIS"},
                {"下一波什么时候来", "COMBAT"},
                {"我有多少铜", "RESOURCE"},
                {"幽灵的射程是多少", "INFO"},
                {"破晓有哪些建筑", "MOD_INTRO"},
                {"你好", "GREETING"},
                {"硅和石墨哪个好", "COMPARISON"},
                {"重置一下", "RESET"},
                {"怎么打幽灵", "STRATEGY"},
                {"今天天气怎么样", "UNKNOWN"},
                {"你能做什么", "HELP"},
        };
        int passed = 0;
        for (String[] c : cases) {
            IntentModel.Prediction p = InferenceService.predict(c[0]);
            boolean ok = p != null && c[1].equals(p.label);
            if (ok) passed++;
            System.out.printf(Locale.ROOT, "  %-6s %-12s → %-10s %.2f  %s%n",
                    ok ? "PASS" : "FAIL", c[0], p == null ? "-" : p.label,
                    p == null ? 0f : p.confidence, ok ? "" : "期望 " + c[1]);
        }
        System.out.println("[推理] 冒烟用例 " + passed + "/" + cases.length);

        // 规则 + 模型融合链路（与游戏内 ResponseEngine 调用的是同一套代码）
        String probe = "帮我看看铜还有多少";
        List<ai.assistant.nlp.IntentRecognizer.Scored> ranked =
                ai.assistant.nlp.IntentRecognizer.rank(probe, false);
        List<ai.assistant.nlp.IntentRecognizer.Scored> blended = ModelPrior.blend(ranked, probe);
        String ruleTop = ranked.isEmpty() ? "-" : ranked.get(0).intent.name();
        String fuseTop = blended.isEmpty() ? "-" : blended.get(0).intent.name();
        List<ai.assistant.nlp.IntentRecognizer.Scored> rescued =
                ModelPrior.blend(new ArrayList<>(), "铜怎么造");
        String rescueTop = rescued.isEmpty() ? "-" : rescued.get(0).intent.name();
        System.out.println("[融合] 规则首选 " + ruleTop + " → 融合首选 " + fuseTop
                + "；规则无命中时模型补位 → " + rescueTop);
        boolean fusionOk = "RECIPE".equals(rescueTop);

        LocalHttpApi api = new LocalHttpApi();
        boolean served = api.start(18963);
        boolean httpOk = false;
        if (served) {
            String health = http("127.0.0.1", api.port(), "GET", "/health", null);
            String predict = http("127.0.0.1", api.port(), "POST", "/predict",
                    "{\"text\":\"铜怎么造\"}");
            Object parsed = null;
            try {
                parsed = Json.parse(predict);
            } catch (RuntimeException ignored) { }
            String label = "";
            if (parsed instanceof Map<?, ?> m) label = String.valueOf(m.get("label"));
            httpOk = health.contains("\"ready\":true") && "RECIPE".equals(label);
            System.out.println("[服务] " + InferenceService.endpoint() + "/predict");
            System.out.println("  GET /health  → " + shorten(health));
            System.out.println("  POST /predict → " + shorten(predict));
            api.stop();
        } else {
            System.out.println("[服务] 端口占用，HTTP 校验跳过");
        }

        // 存储策略与清理回收校验
        File sandbox = new File(aiDir, ".selftest-store");
        Cleanup.deleteTree(sandbox);
        File[] driveRoots = File.listRoots();

        StorageConfig.Resolution denyDrive = driveRoots != null && driveRoots.length > 0
                ? StorageConfig.probe(driveRoots[0], null)
                : StorageConfig.probe(new File("C:\\"), null);
        StorageConfig.Resolution denyTemp = StorageConfig.probe(
                new File(System.getProperty("java.io.tmpdir"), "dawn-ai-probe"), null);
        StorageConfig.Resolution defaultRoot = StorageConfig.probe(sandbox, null);
        File customHome = new File(sandbox, "custom-home");
        StorageConfig.Resolution custom = StorageConfig.probe(sandbox, "root=" + customHome.getAbsolutePath());

        boolean denyOk = denyDrive.mode == StorageConfig.Mode.READ_ONLY
                && denyTemp.mode == StorageConfig.Mode.READ_ONLY;
        boolean defaultOk = defaultRoot.writable()
                && defaultRoot.root.getAbsolutePath().equals(sandbox.getAbsolutePath());
        boolean customOk = custom.writable()
                && custom.root.getAbsolutePath().equals(customHome.getAbsolutePath());

        File cleanProbe = new File(sandbox, "owned");
        cleanProbe.mkdirs();
        Cleanup.markInstalled(cleanProbe);
        boolean owned = Cleanup.looksLikeOurs(cleanProbe);
        boolean removedProbe = Cleanup.deleteTree(sandbox) && !sandbox.exists();
        boolean storageOk = denyOk && defaultOk && customOk && owned && removedProbe;
        System.out.println("[存储] 盘符根拒绝 " + (denyDrive.mode == StorageConfig.Mode.READ_ONLY ? "通过" : "失败")
                + "，临时目录拒绝 " + (denyTemp.mode == StorageConfig.Mode.READ_ONLY ? "通过" : "失败")
                + "，默认根 " + (defaultOk ? "通过" : "失败")
                + "，自定义根 " + (customOk ? "通过" : "失败")
                + "，归属标记 " + (owned ? "通过" : "失败")
                + "，清理回收 " + (removedProbe ? "通过" : "失败"));

        // 成就/科技树节点（type=none）过滤
        int excluded = ContentFilter.scanDirectory(new File(modRoot, "content"));
        boolean filterOk = excluded > 0 && ContentFilter.ignored("梦开始的地方")
                && ContentFilter.ignored("成就");
        System.out.println("[内容过滤] type=none 节点 " + excluded + " 个："
                + ContentFilter.snapshot() + " → " + (filterOk ? "通过" : "失败"));

        // 数据仓：索引旁路 + 保留压缩
        File storeTest = new File(aiDir, ".selftest-store2");
        Cleanup.deleteTree(storeTest);
        RecordStore tempStore = new RecordStore(storeTest);
        List<DataRecord> bulk = new ArrayList<>();
        for (int i = 0; i < 120; i++) {
            DataRecord record = new DataRecord("telemetry", "state", "probe " + i);
            record.ts = 1000 + i;
            record.fields.put("i", String.valueOf(i));
            bulk.add(record);
        }
        tempStore.ingest(bulk);
        int beforeCompact = tempStore.size();
        int dropped = tempStore.compactIfNeeded(20, 10);
        RecordStore reopened = new RecordStore(storeTest);
        boolean storeOk = beforeCompact == 120 && dropped == 100 && reopened.size() == 20
                && new File(storeTest, "index.tsv").isFile();
        Cleanup.deleteTree(storeTest);
        System.out.println("[仓储] 写入 " + beforeCompact + " 条，压缩丢弃 " + dropped
                + " 条，重开索引 " + reopened.size() + " 条 → " + (storeOk ? "通过" : "失败"));

        // 本地资料检索（消费数据湖中的实体/本地化记录）
        RetrievalIndex.build(store);
        List<RetrievalIndex.Hit> hits = RetrievalIndex.search("霜石", 3);
        boolean retrievalOk = RetrievalIndex.ready() && RetrievalIndex.size() > 0 && !hits.isEmpty();
        System.out.println("[资料库] 索引 " + RetrievalIndex.size() + " 条，检索\"霜石\"命中 "
                + hits.size() + " 条 → " + (retrievalOk ? "通过" : "失败"));

        // 向量库：召回率、延迟、持久化
        ai.ml.vector.VectorRepository vectors = RetrievalIndex.repository();
        boolean vectorOk = false;
        double recall = 0;
        long avgMs = 0;
        if (vectors != null) {
            List<ai.ml.vector.VectorStore.Hit> approx = vectors.search("霜石", 5);
            List<ai.ml.vector.VectorStore.Hit> exact = vectors.bruteSearch("霜石", 5);
            int overlap = 0;
            for (ai.ml.vector.VectorStore.Hit a : approx) {
                for (ai.ml.vector.VectorStore.Hit b : exact) {
                    if (a.id.equals(b.id)) overlap++;
                }
            }
            recall = exact.isEmpty() ? 1.0 : overlap / (double) exact.size();
            long startedAt = System.nanoTime();
            for (int i = 0; i < 30; i++) vectors.search("铜怎么造", 5);
            avgMs = Math.round((System.nanoTime() - startedAt) / 1e6 / 30);
            ai.ml.vector.VectorRepository vectorReopened =
                    new ai.ml.vector.VectorRepository(new File(dataDir, "vector"));
            boolean persistOk = vectorReopened.count() == vectors.count();
            vectorOk = vectors.count() >= 100 && recall >= 0.9 && avgMs <= 50 && persistOk;
        }
        System.out.println("[向量库] " + RetrievalIndex.size() + " 条 / 维度 "
                + ai.ml.vector.VectorConfig.dim + " / IVF-" + ai.ml.vector.VectorConfig.nlist
                + "，召回@5 " + Math.round(recall * 100) + "%，平均 " + avgMs + " ms → "
                + (vectorOk ? "通过" : "失败"));

        // 向量接口：/vector/stats 与 /vector/search
        boolean vectorHttpOk = false;
        try {
            LocalHttpApi vectorApi = new LocalHttpApi();
            if (vectorApi.start(18964)) {
                String stats = http("127.0.0.1", vectorApi.port(), "GET", "/vector/stats", null);
                String found = http("127.0.0.1", vectorApi.port(), "GET",
                        "/vector/search?q=" + java.net.URLEncoder.encode("霜石", "UTF-8") + "&k=3", null);
                vectorHttpOk = stats.contains("\"ready\":true") && found.contains("\"score\"");
                vectorApi.stop();
            }
        } catch (Throwable ignored) { }
        System.out.println("[向量API] /vector/stats 与 /vector/search → "
                + (vectorHttpOk ? "通过" : "失败"));

        // 迁移测试：安装外置语料包时，复制到新位置验证相对路径与 CRC
        boolean migrateOk = true;
        if (corpus.valid) {
            File migrateDir = new File(aiDir, ".selftest-migrate");
            Cleanup.deleteTree(migrateDir);
            File migrateData = new File(migrateDir, "data");
            File migrateCorpus = new File(migrateData, "corpus");
            migrateCorpus.mkdirs();
            File sourceCorpus = new File(dataDir, "corpus");
            File[] sourceFiles = sourceCorpus.listFiles();
            boolean copyOk = sourceFiles != null && sourceFiles.length > 0;
            if (copyOk) {
                for (File file : sourceFiles) {
                    try {
                        java.nio.file.Files.copy(file.toPath(),
                                new File(migrateCorpus, file.getName()).toPath(),
                                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    } catch (IOException e) {
                        copyOk = false;
                    }
                }
            }
            CorpusPack.Summary migrated = CorpusPack.verify(migrateData);
            migrateOk = copyOk && migrated.valid && migrated.total == corpus.total;
            Cleanup.deleteTree(migrateDir);
            System.out.println("[迁移] 异地副本 " + migrated.total + " 条校验 → "
                    + (migrateOk ? "通过" : "失败" + (migrated.message.isEmpty() ? "" : "：" + migrated.message)));
        } else {
            System.out.println("[迁移] 未安装外置语料包，跳过搬迁校验（记录仓索引重建已通过）");
        }

        System.out.println();
        System.out.println("结果：" + (passed >= cases.length - 1 && httpOk && fusionOk && storageOk
                && filterOk && storeOk && retrievalOk && corpusOk && migrateOk && vectorOk && vectorHttpOk
                ? "SUCCESS" : "CHECK"));
        System.out.println(InferenceService.status());
        if (!httpOk) {
            System.out.println("[WARN] HTTP 服务校验未通过（不影响游戏内调用）");
        }
    }

    private static void printReport(Trainer.Report rep) {
        System.out.println("  类别 " + rep.classes + " · 维度 " + rep.dim + " · 轮次 " + rep.epochsRun
                + " · 训练 " + rep.trainCount + " / 验证 " + rep.valCount);
        System.out.printf(Locale.ROOT, "  训练准确率 %.3f · 验证准确率 %.3f · 宏平均 F1 %.3f · 末轮损失 %.4f%n",
                rep.trainAccuracy, rep.valAccuracy, rep.macroF1, rep.finalLoss);
        for (Map.Entry<String, double[]> e : rep.perClass.entrySet()) {
            double[] v = e.getValue();
            System.out.printf(Locale.ROOT, "    %-11s P=%.2f R=%.2f F1=%.2f n=%d%n",
                    e.getKey(), v[0], v[1], v[2], (int) v[3]);
        }
    }

    private static int ingestLocalization(File modRoot, RecordStore store) throws IOException {
        List<DataRecord> out = new ArrayList<>();
        File bundles = new File(modRoot, "bundles");
        File[] files = bundles.listFiles();
        if (files != null) {
            Arrays.sort(files);
            for (File f : files) {
                String name = f.getName().toLowerCase(Locale.ROOT);
                if (!name.endsWith(".properties") && !name.endsWith(".hjson")) continue;
                readLines(f, "locale", out);
            }
        }
        File meta = new File(modRoot, "mod.hjson");
        if (meta.isFile()) readLines(meta, "modmeta", out);
        return store.ingest(out);
    }

    private static void readLines(File file, String source, List<DataRecord> out) throws IOException {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            int count = 0;
            while ((line = reader.readLine()) != null && count < 600) {
                String text = RecordStore.clean(line);
                if (text.length() < 2) continue;
                if (text.startsWith("#") || text.startsWith("//")) continue;
                DataRecord r = new DataRecord(source, "corpus", text);
                r.fields.put("file", file.getName());
                out.add(r);
                count++;
            }
        }
    }

    private static String http(String host, int port, String method, String path, String body) throws IOException {
        try (Socket socket = new Socket(host, port)) {
            socket.setSoTimeout(5000);
            OutputStream out = socket.getOutputStream();
            byte[] payload = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
            String request = method + " " + path + " HTTP/1.1\r\n"
                    + "Host: " + host + "\r\n"
                    + "Content-Type: application/json\r\n"
                    + "Content-Length: " + payload.length + "\r\n"
                    + "Connection: close\r\n\r\n";
            out.write(request.getBytes(StandardCharsets.US_ASCII));
            out.write(payload);
            out.flush();

            ByteArrayOutputStream response = new ByteArrayOutputStream();
            InputStream in = socket.getInputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) response.write(buf, 0, n);
            String all = response.toString("UTF-8");
            int idx = all.indexOf("\r\n\r\n");
            return idx >= 0 ? all.substring(idx + 4) : all;
        }
    }

    private static String shorten(String s) {
        return s.length() <= 220 ? s : s.substring(0, 220) + "...";
    }
}
