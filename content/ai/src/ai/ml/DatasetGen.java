package ai.ml;

import ai.assistant.nlp.Intent;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.GZIPOutputStream;

/**
 * 语料导出器：把 SampleFactory 的合成结果写成可迁移语料包。
 *
 * 模组默认不携带大语料，需要离线数据集时再执行：
 *   java -cp . ai.ml.DatasetGen --target 100000 [--out <目录>] [--no-gzip]
 * 默认输出 gzip 分片（intent-*.jsonl.gz），体积约为纯文本的四分之一。
 */
public final class DatasetGen {

    private static final int SHARD_LINES = 20000;

    private DatasetGen() {}

    public static void main(String[] args) throws Exception {
        int target = 100000;
        File outDir = new File("ai/data/corpus");
        long seed = 20261213L;
        boolean gzip = true;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--target":
                    if (i + 1 < args.length) target = Integer.parseInt(args[++i]);
                    break;
                case "--out":
                    if (i + 1 < args.length) outDir = new File(args[++i]);
                    break;
                case "--seed":
                    if (i + 1 < args.length) seed = Long.parseLong(args[++i]);
                    break;
                case "--no-gzip":
                    gzip = false;
                    break;
                case "--gzip":
                    gzip = true;
                    break;
                default:
                    break;
            }
        }

        System.out.println("== 破晓语料导出 ==");
        System.out.println("目标条数: " + target + "，输出: " + outDir.getAbsolutePath()
                + "，压缩: " + (gzip ? "开启" : "关闭"));

        List<List<Sample>> buckets = new ArrayList<>();
        for (Intent intent : Intent.values()) {
            buckets.add(SampleFactory.generate(intent.name(), SampleFactory.CAP_PER_INTENT));
        }

        List<Sample> picked = new ArrayList<>();
        int cursor = 0;
        while (picked.size() < target) {
            boolean progressed = false;
            for (List<Sample> bucket : buckets) {
                if (cursor < bucket.size()) {
                    picked.add(bucket.get(cursor));
                    progressed = true;
                    if (picked.size() >= target) break;
                }
            }
            if (!progressed) break;
            cursor++;
        }

        Map<String, Integer> byLabel = new LinkedHashMap<>();
        for (Sample sample : picked) {
            byLabel.merge(sample.label, 1, Integer::sum);
        }
        List<QaItem> qa = generateQa(new File("ai/data/knowledge/mindustry-zh.jsonl"));

        if (!outDir.exists() && !outDir.mkdirs()) {
            System.out.println("[FAIL] 无法创建输出目录");
            System.exit(1);
        }
        File[] old = outDir.listFiles();
        if (old != null) {
            for (File file : old) {
                if (file.getName().endsWith(".jsonl") || file.getName().endsWith(".jsonl.gz")) {
                    file.delete();
                }
            }
        }

        List<Map<String, Object>> shards = new ArrayList<>();
        int shardIndex = 1;
        for (int from = 0; from < picked.size(); from += SHARD_LINES) {
            int to = Math.min(picked.size(), from + SHARD_LINES);
            String name = String.format("intent-%04d.jsonl", shardIndex++);
            shards.add(writeShard(outDir, name, picked.subList(from, to), gzip));
        }
        if (!qa.isEmpty()) {
            shards.add(writeQaShard(outDir, "qa-0001.jsonl", qa, gzip));
        }

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("schema", CorpusPack.SCHEMA);
        meta.put("generator", "DatasetGen/2");
        meta.put("generatedAt", System.currentTimeMillis());
        meta.put("seed", seed);
        meta.put("featureVersion", FeatureHasher.VERSION);
        meta.put("target", target);
        meta.put("total", picked.size() + qa.size());
        meta.put("intentCount", picked.size());
        meta.put("qaCount", qa.size());
        meta.put("byLabel", byLabel);
        Map<String, Object> byKind = new LinkedHashMap<>();
        byKind.put("intent", picked.size());
        byKind.put("qa", qa.size());
        meta.put("byKind", byKind);
        meta.put("compressed", gzip);
        meta.put("shards", shards);
        meta.put("knowledge", "../knowledge/mindustry-zh.jsonl");
        meta.put("note", "可选导出包；模组默认运行时不依赖它，训练时按需在内存合成。");
        CorpusPack.writeMeta(outDir, meta);

        long bytes = 0;
        File[] written = outDir.listFiles();
        if (written != null) for (File file : written) bytes += file.length();

        System.out.println("[生成] 意图样本 " + picked.size() + " 条，知识问答 " + qa.size()
                + " 条，合计 " + (picked.size() + qa.size()) + " 条");
        System.out.println("[分布] " + byLabel);
        System.out.println("[分片] " + shards.size() + " 个，占用 "
                + String.format("%.2f MB", bytes / 1024.0 / 1024.0));
        System.out.println("[清单] " + new File(outDir, CorpusPack.META).getAbsolutePath());
    }

    private static List<QaItem> generateQa(File knowledgeFile) {
        List<QaItem> out = new ArrayList<>();
        if (!knowledgeFile.isFile()) {
            System.out.println("[提示] 未找到知识库: " + knowledgeFile);
            return out;
        }
        String[] forms = {"%s是什么", "请解释一下%s", "关于%s有什么要点", "%s怎么理解"};
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(knowledgeFile), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) continue;
                Object parsed;
                try {
                    parsed = Json.parse(line);
                } catch (RuntimeException e) {
                    continue;
                }
                if (!(parsed instanceof Map<?, ?> map)) continue;
                String title = String.valueOf(map.get("title"));
                String text = String.valueOf(map.get("text"));
                if (title.isEmpty() || text.isEmpty()) continue;
                String source = String.valueOf(map.get("source"));
                String category = String.valueOf(map.get("category"));
                for (String form : forms) {
                    out.add(new QaItem(String.format(form, title), text, source, category));
                }
            }
        } catch (IOException e) {
            System.out.println("[提示] 读取知识库失败: " + e.getMessage());
        }
        return out;
    }

    private static final class QaItem {
        final String question;
        final String answer;
        final String source;
        final String category;

        QaItem(String question, String answer, String source, String category) {
            this.question = question;
            this.answer = answer;
            this.source = source;
            this.category = category;
        }
    }

    private static Map<String, Object> writeShard(File dir, String name, List<Sample> samples, boolean gzip) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int lines = 0;
        for (Sample sample : samples) {
            Map<String, Object> record = new LinkedHashMap<>();
            record.put("id", DataRecord.makeId("gen", sample.label, sample.text));
            record.put("kind", "intent");
            record.put("text", sample.text);
            record.put("label", sample.label);
            record.put("tier", "synthetic");
            record.put("lang", "zh");
            byte[] line = (Json.write(record) + "\n").getBytes(StandardCharsets.UTF_8);
            buffer.write(line, 0, line.length);
            lines++;
        }
        return finishShard(dir, name, buffer, lines, gzip);
    }

    private static Map<String, Object> writeQaShard(File dir, String name, List<QaItem> items, boolean gzip) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int lines = 0;
        for (QaItem item : items) {
            Map<String, Object> record = new LinkedHashMap<>();
            record.put("id", DataRecord.makeId("qa", item.question, item.answer));
            record.put("kind", "qa");
            record.put("text", item.question);
            record.put("answer", item.answer);
            record.put("category", item.category);
            record.put("source", item.source);
            record.put("tier", "knowledge");
            record.put("lang", "zh");
            byte[] line = (Json.write(record) + "\n").getBytes(StandardCharsets.UTF_8);
            buffer.write(line, 0, line.length);
            lines++;
        }
        return finishShard(dir, name, buffer, lines, gzip);
    }

    private static Map<String, Object> finishShard(File dir, String name, ByteArrayOutputStream buffer,
                                                   int lines, boolean gzip) {
        byte[] raw = buffer.toByteArray();
        byte[] stored = raw;
        String fileName = name;
        if (gzip) {
            try {
                ByteArrayOutputStream zipped = new ByteArrayOutputStream();
                try (GZIPOutputStream out = new GZIPOutputStream(zipped)) {
                    out.write(raw);
                }
                stored = zipped.toByteArray();
                fileName = name + ".gz";
            } catch (IOException ignored) { }
        }
        try (OutputStream out = new FileOutputStream(new File(dir, fileName))) {
            out.write(stored);
        } catch (IOException e) {
            System.out.println("[FAIL] 写入分片失败: " + fileName);
            System.exit(1);
        }
        CRC32 crc = new CRC32();
        crc.update(stored);
        Map<String, Object> shard = new LinkedHashMap<>();
        shard.put("file", fileName);
        shard.put("lines", lines);
        shard.put("bytes", stored.length);
        shard.put("crc32", crc.getValue());
        return shard;
    }
}
