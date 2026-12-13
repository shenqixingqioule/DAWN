package ai.ml;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.GZIPInputStream;

/**
 * 语料包读取与校验（dawn-corpus/1）。
 *
 * 设计目标：
 * - 可迁移：全部使用相对路径与 UTF-8 无 BOM 文本，复制 ai/ 目录即可搬到其他设备；
 * - 可校验：每个分片记录行数与 CRC32，迁移后可验证完整性；
 * - 低内存：训练时按标签步长抽样流式读取，不把十万级语料全部载入堆内存。
 */
public final class CorpusPack {

    public static final String SCHEMA = "dawn-corpus/1";
    public static final String DIR = "corpus";
    public static final String META = "meta.json";

    public static final class Summary {
        public boolean valid;
        public int total;
        public int intents;
        public int qa;
        public int shards;
        public String message = "";
        public final Map<String, Integer> byLabel = new LinkedHashMap<>();
    }

    private CorpusPack() {}

    public static File dir(File dataDir) {
        return new File(dataDir, DIR);
    }

    public static Summary verify(File dataDir) {
        Summary summary = new Summary();
        File dir = dir(dataDir);
        File metaFile = new File(dir, META);
        if (!metaFile.isFile()) {
            summary.message = "未找到语料包: " + metaFile;
            return summary;
        }
        Map<String, Object> meta = readMap(metaFile);
        if (meta == null || !SCHEMA.equals(String.valueOf(meta.get("schema")))) {
            summary.message = "语料包格式不匹配";
            return summary;
        }

        summary.total = intOf(meta.get("total"));
        summary.intents = intOf(meta.get("intentCount"));
        summary.qa = intOf(meta.get("qaCount"));
        if (meta.get("byLabel") instanceof Map<?, ?> labels) {
            for (Map.Entry<?, ?> entry : labels.entrySet()) {
                summary.byLabel.put(String.valueOf(entry.getKey()),
                        entry.getValue() instanceof Number n ? n.intValue() : 0);
            }
        }

        List<String> problems = new ArrayList<>();
        int totalLines = 0;
        if (meta.get("shards") instanceof List<?> shards) {
            summary.shards = shards.size();
            for (Object item : shards) {
                if (!(item instanceof Map<?, ?> shard)) continue;
                String name = String.valueOf(shard.get("file"));
                int lines = intOf(shard.get("lines"));
                long expectCrc = longOf(shard.get("crc32"));
                File file = new File(dir, name);
                if (!file.isFile()) {
                    problems.add("缺少分片 " + name);
                    continue;
                }
                long actualCrc = crc32(file);
                if (actualCrc != expectCrc) problems.add("校验失败 " + name);
                totalLines += lines;
            }
        } else {
            problems.add("meta 缺少 shards");
        }

        if (totalLines != summary.total) {
            problems.add("行数不一致 meta=" + summary.total + " 实际=" + totalLines);
        }
        summary.valid = problems.isEmpty();
        summary.message = summary.valid ? "语料包完整" : String.join("；", problems);
        return summary;
    }

    /**
     * 按标签等距抽样，返回不超过 maxPerLabel 条的每条标签样本。
     * 流式读取，内存占用只与抽样规模相关。
     */
    public static List<Sample> sample(File dataDir, int maxPerLabel) {
        List<Sample> out = new ArrayList<>();
        File dir = dir(dataDir);
        File metaFile = new File(dir, META);
        if (!metaFile.isFile() || maxPerLabel <= 0) return out;

        Map<String, Object> meta = readMap(metaFile);
        if (meta == null || !(meta.get("shards") instanceof List<?> shards)) return out;

        Map<String, Integer> totals = new HashMap<>();
        if (meta.get("byLabel") instanceof Map<?, ?> labels) {
            for (Map.Entry<?, ?> entry : labels.entrySet()) {
                totals.put(String.valueOf(entry.getKey()),
                        entry.getValue() instanceof Number n ? n.intValue() : 0);
            }
        }
        Map<String, Integer> strides = new HashMap<>();
        for (Map.Entry<String, Integer> entry : totals.entrySet()) {
            int count = entry.getValue();
            strides.put(entry.getKey(), Math.max(1, (count + maxPerLabel - 1) / maxPerLabel));
        }

        Map<String, Integer> seen = new HashMap<>();
        Map<String, Integer> kept = new HashMap<>();

        for (Object item : shards) {
            if (!(item instanceof Map<?, ?> shard)) continue;
            File file = new File(dir, String.valueOf(shard.get("file")));
            if (!file.isFile()) continue;
            try (InputStream raw = new FileInputStream(file);
                 InputStream stream = file.getName().endsWith(".gz")
                         ? new GZIPInputStream(raw) : raw;
                 BufferedReader reader = new BufferedReader(
                         new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.indexOf("\"kind\":\"intent\"") < 0) continue;
                    Map<String, Object> map = parse(line);
                    if (map == null) continue;
                    String label = String.valueOf(map.get("label"));
                    String text = String.valueOf(map.get("text"));
                    if (label.isEmpty() || text.length() < 2) continue;
                    if (!DatasetBuilder.validLabel(label)) continue;

                    int seenCount = seen.merge(label, 1, Integer::sum);
                    int stride = strides.getOrDefault(label, 1);
                    if (seenCount % stride != 0) continue;
                    if (kept.getOrDefault(label, 0) >= maxPerLabel) continue;
                    kept.merge(label, 1, Integer::sum);
                    out.add(new Sample(text, label));
                }
            } catch (IOException ignored) { }
        }
        return out;
    }

    public static void writeMeta(File dir, Map<String, Object> meta) {
        if (!dir.exists()) dir.mkdirs();
        try (java.io.Writer writer = new java.io.OutputStreamWriter(
                new java.io.FileOutputStream(new File(dir, META)), StandardCharsets.UTF_8)) {
            writer.write(Json.write(meta));
        } catch (IOException ignored) { }
    }

    private static Map<String, Object> readMap(File file) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            char[] buffer = new char[4096];
            int n;
            while ((n = reader.read(buffer)) > 0) sb.append(buffer, 0, n);
            Object parsed = Json.parse(sb.toString());
            if (parsed instanceof Map<?, ?> map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> typed = (Map<String, Object>) map;
                return typed;
            }
        } catch (Exception ignored) { }
        return null;
    }

    private static Map<String, Object> parse(String line) {
        try {
            Object parsed = Json.parse(line);
            if (parsed instanceof Map<?, ?> map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> typed = (Map<String, Object>) map;
                return typed;
            }
        } catch (RuntimeException ignored) { }
        return null;
    }

    private static int intOf(Object o) {
        return o instanceof Number n ? n.intValue() : 0;
    }

    private static long longOf(Object o) {
        return o instanceof Number n ? n.longValue() : 0L;
    }

    private static long crc32(File file) {
        CRC32 crc = new CRC32();
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0) crc.update(buffer, 0, n);
        } catch (IOException e) {
            return -1;
        }
        return crc.getValue();
    }
}
