package ai.ml;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.CRC32;

/**
 * 标准化数据仓：清洗、去重、追加写入 JSONL，并维护索引与清单。
 *
 * - 启动只读 index.tsv（每行 source/kind/id），不再全量解析 JSONL；
 * - CRC32 增量维护，写入时不再重复扫描整个文件；
 * - 支持按来源保留策略压缩（遥测/交互各设上限），避免文件无限增长。
 */
public final class RecordStore {

    private final File root;
    private final File dataFile;
    private final File manifestFile;
    private final File indexFile;

    private final Set<String> ids = new HashSet<>();
    private final Map<String, Integer> sources = new TreeMap<>();
    private final CRC32 crc = new CRC32();

    private String modelName = "";
    private double modelAccuracy = 0;
    private int corruptLines = 0;

    public RecordStore(File dir) {
        this.root = dir;
        if (!root.exists() && !root.mkdirs()) {
            throw new IllegalStateException("无法创建数据目录: " + dir);
        }
        this.dataFile = new File(root, "records.jsonl");
        this.manifestFile = new File(root, "manifest.json");
        this.indexFile = new File(root, "index.tsv");
        load();
    }

    private void load() {
        if (!dataFile.isFile()) return;
        if (indexFile.isFile() && indexFile.length() > 0) {
            readIndex();
        } else {
            parseData();
        }
        hashFile();
    }

    private void readIndex() {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(indexFile), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split("\t");
                if (parts.length < 3) {
                    corruptLines++;
                    continue;
                }
                if (ids.add(parts[2])) sources.merge(parts[0], 1, Integer::sum);
            }
        } catch (IOException ignored) { }
    }

    /** 兼容旧数据：没有索引时全量解析一次并补写索引。 */
    private void parseData() {
        StringBuilder index = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(dataFile), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                DataRecord record = DataRecord.parse(line);
                if (record == null) {
                    corruptLines++;
                    continue;
                }
                if (ids.add(record.id)) {
                    sources.merge(record.source, 1, Integer::sum);
                    index.append(record.source).append('\t')
                            .append(record.kind).append('\t')
                            .append(record.id).append('\n');
                }
            }
        } catch (IOException ignored) { }
        writeText(indexFile, index.toString());
    }

    private void hashFile() {
        if (!dataFile.isFile()) return;
        try (InputStream in = new BufferedInputStream(new FileInputStream(dataFile))) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0) crc.update(buffer, 0, n);
        } catch (IOException ignored) { }
    }

    public synchronized int ingest(List<DataRecord> input) {
        if (input == null || input.isEmpty()) return 0;

        List<DataRecord> accepted = new ArrayList<>();
        StringBuilder json = new StringBuilder();
        StringBuilder index = new StringBuilder();

        for (DataRecord record : input) {
            if (!normalize(record)) continue;
            if (!ids.add(record.id)) continue;
            sources.merge(record.source, 1, Integer::sum);
            accepted.add(record);
            json.append(record.toJson()).append('\n');
            index.append(record.source).append('\t')
                    .append(record.kind).append('\t')
                    .append(record.id).append('\n');
        }
        if (accepted.isEmpty()) return 0;

        byte[] payload = json.toString().getBytes(StandardCharsets.UTF_8);
        try (BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(dataFile, true))) {
            out.write(payload);
        } catch (IOException e) {
            for (DataRecord record : accepted) {
                ids.remove(record.id);
                sources.merge(record.source, -1, Integer::sum);
            }
            return 0;
        }
        crc.update(payload);
        appendText(indexFile, index.toString());
        writeManifest();
        return accepted.size();
    }

    private static boolean normalize(DataRecord r) {
        if (r == null) return false;
        r.source = clean(r.source);
        r.kind = clean(r.kind);
        r.text = clean(r.text);
        r.label = clean(r.label);
        r.entityType = clean(r.entityType);
        r.entityId = clean(r.entityId);
        if (r.source.isEmpty() || r.kind.isEmpty()) return false;
        if (r.text.length() > 800) r.text = r.text.substring(0, 800);
        for (Map.Entry<String, String> entry : r.fields.entrySet()) {
            String value = clean(entry.getValue());
            entry.setValue(value.length() > 400 ? value.substring(0, 400) : value);
        }
        if (r.id.isEmpty()) {
            r.id = DataRecord.makeId(r.source, r.kind, r.entityId, r.text, r.label);
        }
        if (r.ts <= 0) r.ts = System.currentTimeMillis();
        return !(r.text.isEmpty() && r.entityId.isEmpty() && r.fields.isEmpty());
    }

    /** 清洗：去控制字符、压缩空白、统一首尾。 */
    public static String clean(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        boolean lastSpace = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x20 || c == 0x7f) c = ' ';
            if (c == ' ' || c == '\t') {
                if (lastSpace || sb.length() == 0) continue;
                lastSpace = true;
                sb.append(' ');
            } else {
                lastSpace = false;
                sb.append(c);
            }
        }
        return sb.toString().trim();
    }

    public synchronized List<DataRecord> readAll() {
        List<DataRecord> out = new ArrayList<>();
        if (!dataFile.isFile()) return out;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(dataFile), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                DataRecord record = DataRecord.parse(line);
                if (record != null) out.add(record);
            }
        } catch (IOException ignored) { }
        return out;
    }

    public synchronized int size() {
        return ids.size();
    }

    public synchronized Map<String, Integer> sourceCounts() {
        Map<String, Integer> copy = new LinkedHashMap<>();
        sources.forEach((key, value) -> {
            if (value > 0) copy.put(key, value);
        });
        return copy;
    }

    /**
     * 按来源保留策略压缩：遥测与交互各保留最近的 N 条，其余永久保留。
     * 超过两倍阈值才触发，避免频繁重写。
     */
    public synchronized int compactIfNeeded(int keepTelemetry, int keepInteractions) {
        List<DataRecord> all = readAll();
        if (all.isEmpty()) return 0;

        List<DataRecord> telemetry = new ArrayList<>();
        List<DataRecord> interactions = new ArrayList<>();
        List<DataRecord> rest = new ArrayList<>();
        for (DataRecord record : all) {
            if ("telemetry".equals(record.source)) telemetry.add(record);
            else if ("interaction".equals(record.source) || "feedback".equals(record.source)) {
                interactions.add(record);
            } else rest.add(record);
        }
        if (telemetry.size() <= keepTelemetry * 2 && interactions.size() <= keepInteractions * 2) {
            return 0;
        }

        telemetry.sort(Comparator.comparingLong((DataRecord r) -> r.ts));
        interactions.sort(Comparator.comparingLong((DataRecord r) -> r.ts));

        List<DataRecord> kept = new ArrayList<>(rest);
        kept.addAll(trim(telemetry, keepTelemetry));
        kept.addAll(trim(interactions, keepInteractions));

        int dropped = all.size() - kept.size();
        if (dropped <= 0) return 0;
        rewrite(kept);
        return dropped;
    }

    private static List<DataRecord> trim(List<DataRecord> sorted, int keep) {
        int from = Math.max(0, sorted.size() - Math.max(0, keep));
        return new ArrayList<>(sorted.subList(from, sorted.size()));
    }

    private void rewrite(List<DataRecord> records) {
        File tmp = new File(dataFile.getPath() + ".part");
        ids.clear();
        sources.clear();
        StringBuilder index = new StringBuilder();
        try (BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(tmp))) {
            for (DataRecord record : records) {
                String line = record.toJson();
                out.write(line.getBytes(StandardCharsets.UTF_8));
                out.write('\n');
                if (ids.add(record.id)) {
                    sources.merge(record.source, 1, Integer::sum);
                    index.append(record.source).append('\t')
                            .append(record.kind).append('\t')
                            .append(record.id).append('\n');
                }
            }
        } catch (IOException e) {
            tmp.delete();
            return;
        }
        try {
            Files.move(tmp.toPath(), dataFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            tmp.delete();
            return;
        }
        writeText(indexFile, index.toString());
        crc.reset();
        hashFile();
        writeManifest();
    }

    public synchronized void markModel(String name, double accuracy) {
        this.modelName = name == null ? "" : name;
        this.modelAccuracy = accuracy;
        writeManifest();
    }

    public synchronized void writeManifest() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("schema", DataRecord.SCHEMA);
        m.put("updatedAt", System.currentTimeMillis());
        m.put("records", ids.size());
        m.put("sources", sourceCounts());
        m.put("dataFile", dataFile.getName());
        m.put("bytes", dataFile.isFile() ? dataFile.length() : 0L);
        m.put("crc32", crc.getValue());
        m.put("corruptLines", corruptLines);
        m.put("model", modelName);
        m.put("modelAccuracy", modelAccuracy);
        atomicWrite(manifestFile, Json.write(m));
    }

    private static void atomicWrite(File target, String content) {
        File tmp = new File(target.getPath() + ".tmp");
        writeText(tmp, content);
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            writeText(target, content);
            if (!tmp.delete()) tmp.deleteOnExit();
        }
    }

    private static void writeText(File file, String content) {
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            writer.write(content);
        } catch (IOException ignored) { }
    }

    private static void appendText(File file, String content) {
        if (content.isEmpty()) return;
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(file, true), StandardCharsets.UTF_8)) {
            writer.write(content);
        } catch (IOException ignored) { }
    }

    public File dir() {
        return root;
    }

    public File dataFile() {
        return dataFile;
    }

    public File manifestFile() {
        return manifestFile;
    }
}
