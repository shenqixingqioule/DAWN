package ai.ml.vector;

import ai.ml.Json;
import ai.ml.vector.VectorStore.Entry;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.RandomAccessFile;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.zip.CRC32;

/**
 * 嵌入式向量库（纯 JDK）：
 * - vectors.bin 存 float32 向量，元数据写 vectors.jsonl；
 * - IVF-Flat 倒排索引（k-means 聚类）持久化到 index.bin；
 * - 查询时只探测 nprobe 个簇，按余弦相似度返回 Top-K。
 *
 * 设计目标是"无需额外服务、离线可用"，同时保持与外部向量库一致的
 * 写入/检索语义，便于以后替换实现。
 */
public final class VectorStore {

    public static final String SCHEMA = "dawn-vector/1";
    private static final int MAGIC = 0x44565831; // DVX1

    public static final class Entry {
        public String id;
        public String text;
        public String label;
        public String kind;
        public String source;
        public int pos;
        public long hash;
    }

    public static final class Pending {
        public final String id;
        public final String text;
        public final String label;
        public final String kind;
        public final String source;
        public final float[] vector;

        public Pending(String id, String text, String label, String kind, String source, float[] vector) {
            this.id = id;
            this.text = text;
            this.label = label;
            this.kind = kind;
            this.source = source;
            this.vector = vector;
        }
    }

    public static final class Hit {
        public final String id;
        public final String text;
        public final String label;
        public final float score;

        public Hit(String id, String text, String label, float score) {
            this.id = id;
            this.text = text;
            this.label = label;
            this.score = score;
        }
    }

    private final File dir;
    private final File vectorFile;
    private final File metaFile;
    private final File indexFile;
    private final File manifestFile;
    private final int dim;
    private final int configuredNlist;
    private final int nprobe;

    private final List<Entry> entries = new ArrayList<>();
    private final Map<String, Integer> byId = new HashMap<>();

    private float[][] centroids = new float[0][];
    private int[][] lists = new int[0][];
    private int activeNlist;

    private RandomAccessFile raf;
    private FileChannel channel;
    private MappedByteBuffer buffer;

    private long crcValue;

    public VectorStore(File dir, int dim, int nlist, int nprobe) {
        this.dir = dir;
        this.vectorFile = new File(dir, "vectors.bin");
        this.metaFile = new File(dir, "vectors.jsonl");
        this.indexFile = new File(dir, "index.bin");
        this.manifestFile = new File(dir, "manifest.json");
        this.dim = dim;
        this.configuredNlist = Math.max(1, nlist);
        this.nprobe = Math.max(1, Math.min(nprobe, nlist));
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IllegalStateException("无法创建向量目录: " + dir);
        }
    }

    public synchronized void open() {
        loadMeta();
        remap();
        if (!loadIndex()) rebuildIndex();
        writeManifest();
    }

    public synchronized int size() {
        return entries.size();
    }

    public int dim() {
        return dim;
    }

    public synchronized Map<String, Object> stats() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("backend", "embedded-ivf");
        out.put("schema", SCHEMA);
        out.put("count", entries.size());
        out.put("dim", dim);
        out.put("nlist", activeNlist);
        out.put("nprobe", nprobe);
        out.put("embedVersion", HashEmbedder.VERSION);
        out.put("metric", "cosine");
        out.put("bytes", vectorFile.isFile() ? vectorFile.length() : 0L);
        out.put("crc32", crcValue);
        return out;
    }

    public synchronized int upsert(List<Pending> items) {
        if (items == null || items.isEmpty()) return 0;
        closeBuffer();
        List<Entry> added = new ArrayList<>();
        try (BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(vectorFile, true))) {
            for (Pending item : items) {
                if (item == null || item.vector == null || item.vector.length != dim) continue;
                if (item.id == null || item.id.isEmpty() || byId.containsKey(item.id)) continue;
                int pos = entries.size();
                out.write(floatsToBytes(item.vector));
                Entry entry = new Entry();
                entry.id = item.id;
                entry.text = item.text;
                entry.label = item.label;
                entry.kind = item.kind;
                entry.source = item.source;
                entry.pos = pos;
                entry.hash = HashEmbedder.textHash(item.text);
                entries.add(entry);
                byId.put(entry.id, entries.size() - 1);
                added.add(entry);
            }
        } catch (IOException e) {
            return 0;
        }
        if (added.isEmpty()) return 0;
        appendMeta(added);
        remap();
        rebuildIndex();
        writeManifest();
        return added.size();
    }

    /** 用新数据集整体替换（迁移/重建用）。 */
    public synchronized void replaceAll(List<Pending> items) {
        List<Entry> fresh = new ArrayList<>();
        File tmpVec = new File(dir, "vectors.bin.part");
        File tmpMeta = new File(dir, "vectors.jsonl.part");
        closeBuffer();
        try (BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(tmpVec));
             Writer writer = new OutputStreamWriter(new FileOutputStream(tmpMeta), StandardCharsets.UTF_8)) {
            for (Pending item : items) {
                if (item == null || item.vector == null || item.vector.length != dim) continue;
                if (item.id == null || item.id.isEmpty()) continue;
                int pos = fresh.size();
                out.write(floatsToBytes(item.vector));
                Entry entry = new Entry();
                entry.id = item.id;
                entry.text = item.text;
                entry.label = item.label;
                entry.kind = item.kind;
                entry.source = item.source;
                entry.pos = pos;
                entry.hash = HashEmbedder.textHash(item.text);
                fresh.add(entry);
                writer.write(metaJson(entry));
                writer.write('\n');
            }
        } catch (IOException e) {
            tmpVec.delete();
            tmpMeta.delete();
            return;
        }
        if (!move(tmpVec, vectorFile) || !move(tmpMeta, metaFile)) return;

        entries.clear();
        entries.addAll(fresh);
        byId.clear();
        for (int i = 0; i < entries.size(); i++) byId.put(entries.get(i).id, i);
        remap();
        rebuildIndex();
        writeManifest();
    }

    /** 只保留给定 id，用于同步删除。 */
    public synchronized void retain(Collection<String> keepIds) {
        Set<String> keep = new HashSet<>(keepIds);
        List<Pending> kept = new ArrayList<>();
        for (Entry entry : entries) {
            if (!keep.contains(entry.id)) continue;
            float[] vector = readVector(entry.pos);
            kept.add(new Pending(entry.id, entry.text, entry.label, entry.kind, entry.source, vector));
        }
        replaceAll(kept);
    }

    public synchronized List<Hit> search(float[] query, int topK) {
        List<Hit> out = new ArrayList<>();
        if (entries.isEmpty() || query == null || query.length != dim) return out;

        int probe = Math.min(nprobe, lists.length);
        int[] chosen = topCentroids(query, probe);

        int limit = Math.max(1, topK);
        PriorityQueue<Hit> heap = new PriorityQueue<>(limit + 1, (a, b) -> Float.compare(a.score, b.score));

        for (int list : chosen) {
            if (list < 0 || list >= lists.length) continue;
            for (int pos : lists[list]) {
                if (pos < 0 || pos >= entries.size()) continue;
                float score = dot(query, pos);
                if (heap.size() < limit) {
                    heap.offer(toHit(pos, score));
                } else if (score > heap.peek().score) {
                    heap.poll();
                    heap.offer(toHit(pos, score));
                }
            }
        }
        while (!heap.isEmpty()) out.add(heap.poll());
        out.sort((a, b) -> Float.compare(b.score, a.score));
        return out;
    }

    /** 暴力检索，用于召回率校验。 */
    public synchronized List<Hit> bruteSearch(float[] query, int topK) {
        List<Hit> all = new ArrayList<>();
        if (entries.isEmpty() || query == null) return all;
        for (int pos = 0; pos < entries.size(); pos++) {
            all.add(toHit(pos, dot(query, pos)));
        }
        all.sort((a, b) -> Float.compare(b.score, a.score));
        return new ArrayList<>(all.subList(0, Math.min(topK, all.size())));
    }

    public synchronized List<Entry> entries() {
        return new ArrayList<>(entries);
    }

    public synchronized Entry entry(String id) {
        Integer index = byId.get(id);
        return index == null ? null : entries.get(index);
    }

    private Hit toHit(int pos, float score) {
        Entry entry = entries.get(pos);
        return new Hit(entry.id, entry.text, entry.label, score);
    }

    private int[] topCentroids(float[] query, int count) {
        int n = Math.min(count, centroids.length);
        int[] chosen = new int[Math.max(0, n)];
        boolean[] used = new boolean[centroids.length];
        for (int k = 0; k < n; k++) {
            int best = -1;
            float bestScore = -2f;
            for (int i = 0; i < centroids.length; i++) {
                if (used[i]) continue;
                float score = dotArrays(query, centroids[i]);
                if (score > bestScore) {
                    bestScore = score;
                    best = i;
                }
            }
            if (best < 0) break;
            used[best] = true;
            chosen[k] = best;
        }
        return chosen;
    }

    private float dot(float[] query, int pos) {
        if (buffer == null) return 0;
        int base = pos * dim * 4;
        if (base < 0 || base + dim * 4 > buffer.capacity()) return 0;
        float sum = 0;
        for (int i = 0; i < dim; i++) sum += query[i] * buffer.getFloat(base + i * 4);
        return sum;
    }

    private static float dotArrays(float[] a, float[] b) {
        float sum = 0;
        for (int i = 0; i < a.length && i < b.length; i++) sum += a[i] * b[i];
        return sum;
    }

    private float[] readVector(int pos) {
        float[] out = new float[dim];
        if (buffer == null) return out;
        int base = pos * dim * 4;
        if (base < 0 || base + dim * 4 > buffer.capacity()) return out;
        for (int i = 0; i < dim; i++) out[i] = buffer.getFloat(base + i * 4);
        return out;
    }

    private void rebuildIndex() {
        int n = entries.size();
        if (n == 0) {
            centroids = new float[0][];
            lists = new int[0][];
            activeNlist = 0;
            writeIndex();
            return;
        }
        int k = Math.max(1, Math.min(configuredNlist, n));
        k = Math.max(1, Math.min(k, (int) Math.round(Math.sqrt(n)) + 1));
        activeNlist = k;

        float[][] cents = new float[k][dim];
        for (int c = 0; c < k; c++) {
            int pos = (int) ((long) c * n / k);
            cents[c] = readVector(Math.min(pos, n - 1));
            if (dotSelf(cents[c]) < 1e-6) cents[c][c % dim] = 1f;
            HashEmbedder.normalize(cents[c]);
        }

        for (int iteration = 0; iteration < 8; iteration++) {
            float[][] sums = new float[k][dim];
            int[] counts = new int[k];
            for (int pos = 0; pos < n; pos++) {
                float[] vector = readVector(pos);
                int best = 0;
                float bestScore = -2f;
                for (int c = 0; c < k; c++) {
                    float score = dotArrays(vector, cents[c]);
                    if (score > bestScore) {
                        bestScore = score;
                        best = c;
                    }
                }
                counts[best]++;
                float[] sum = sums[best];
                for (int i = 0; i < dim; i++) sum[i] += vector[i];
            }
            for (int c = 0; c < k; c++) {
                if (counts[c] == 0) continue;
                for (int i = 0; i < dim; i++) cents[c][i] = sums[c][i] / counts[c];
                HashEmbedder.normalize(cents[c]);
            }
        }

        List<List<Integer>> buckets = new ArrayList<>();
        for (int c = 0; c < k; c++) buckets.add(new ArrayList<>());
        for (int pos = 0; pos < n; pos++) {
            float[] vector = readVector(pos);
            int best = 0;
            float bestScore = -2f;
            for (int c = 0; c < k; c++) {
                float score = dotArrays(vector, cents[c]);
                if (score > bestScore) {
                    bestScore = score;
                    best = c;
                }
            }
            buckets.get(best).add(pos);
        }

        centroids = cents;
        lists = new int[k][];
        for (int c = 0; c < k; c++) {
            List<Integer> bucket = buckets.get(c);
            int[] ids = new int[bucket.size()];
            for (int i = 0; i < ids.length; i++) ids[i] = bucket.get(i);
            lists[c] = ids;
        }
        writeIndex();
    }

    private void writeIndex() {
        File tmp = new File(dir, "index.bin.part");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
            out.writeInt(MAGIC);
            out.writeInt(dim);
            out.writeInt(centroids.length);
            out.writeInt(nprobe);
            out.writeInt(entries.size());
            for (float[] centroid : centroids) {
                for (float value : centroid) out.writeFloat(value);
            }
            for (int[] list : lists) {
                out.writeInt(list.length);
                for (int id : list) out.writeInt(id);
            }
        } catch (IOException e) {
            tmp.delete();
            return;
        }
        move(tmp, indexFile);
    }

    private boolean loadIndex() {
        if (!indexFile.isFile()) return false;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(indexFile)))) {
            int magic = in.readInt();
            int fileDim = in.readInt();
            int nlistFile = in.readInt();
            in.readInt();
            int n = in.readInt();
            if (magic != MAGIC || fileDim != dim || n != entries.size()) return false;
            float[][] cents = new float[nlistFile][dim];
            for (int c = 0; c < nlistFile; c++) {
                for (int i = 0; i < dim; i++) cents[c][i] = in.readFloat();
            }
            int[][] buckets = new int[nlistFile][];
            for (int c = 0; c < nlistFile; c++) {
                int size = in.readInt();
                if (size < 0 || size > entries.size()) return false;
                int[] ids = new int[size];
                for (int i = 0; i < size; i++) ids[i] = in.readInt();
                buckets[c] = ids;
            }
            centroids = cents;
            lists = buckets;
            activeNlist = nlistFile;
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private void loadMeta() {
        entries.clear();
        byId.clear();
        if (!metaFile.isFile()) return;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(metaFile), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) continue;
                Object parsed = Json.parse(line);
                if (!(parsed instanceof Map<?, ?> map)) continue;
                Entry entry = new Entry();
                entry.id = str(map.get("id"));
                entry.text = str(map.get("text"));
                entry.label = str(map.get("label"));
                entry.kind = str(map.get("kind"));
                entry.source = str(map.get("source"));
                entry.pos = intOf(map.get("pos"));
                entry.hash = longOf(map.get("hash"));
                if (entry.id.isEmpty()) continue;
                byId.put(entry.id, entries.size());
                entries.add(entry);
            }
        } catch (IOException ignored) { }
    }

    private void appendMeta(List<Entry> added) {
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(metaFile, true), StandardCharsets.UTF_8)) {
            for (Entry entry : added) {
                writer.write(metaJson(entry));
                writer.write('\n');
            }
        } catch (IOException ignored) { }
    }

    private static String metaJson(Entry entry) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", entry.id);
        map.put("text", entry.text);
        map.put("label", entry.label);
        map.put("kind", entry.kind);
        map.put("source", entry.source);
        map.put("pos", entry.pos);
        map.put("hash", entry.hash);
        return Json.write(map);
    }

    private void remap() {
        closeBuffer();
        if (!vectorFile.isFile() || vectorFile.length() == 0) return;
        try {
            raf = new RandomAccessFile(vectorFile, "r");
            channel = raf.getChannel();
            buffer = channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size());
            buffer.order(ByteOrder.LITTLE_ENDIAN);
        } catch (IOException e) {
            closeBuffer();
        }
    }

    private void closeBuffer() {
        try { if (channel != null) channel.close(); } catch (IOException ignored) { }
        try { if (raf != null) raf.close(); } catch (IOException ignored) { }
        channel = null;
        raf = null;
        buffer = null;
    }

    private static byte[] floatsToBytes(float[] values) {
        ByteBuffer buffer = ByteBuffer.allocate(values.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float value : values) buffer.putFloat(value);
        return buffer.array();
    }

    private static boolean move(File from, File to) {
        try {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private void writeManifest() {
        crcValue = crc32(vectorFile);
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("schema", SCHEMA);
        map.put("embedVersion", HashEmbedder.VERSION);
        map.put("dim", dim);
        map.put("metric", "cosine");
        map.put("count", entries.size());
        map.put("nlist", activeNlist);
        map.put("nprobe", nprobe);
        map.put("builtAt", System.currentTimeMillis());
        map.put("bytes", vectorFile.isFile() ? vectorFile.length() : 0L);
        map.put("crc32", crcValue);
        File tmp = new File(dir, "manifest.json.tmp");
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
            writer.write(Json.write(map));
        } catch (IOException ignored) {
            return;
        }
        move(tmp, manifestFile);
    }

    private static long crc32(File file) {
        if (!file.isFile()) return 0;
        CRC32 crc = new CRC32();
        try (BufferedInputStream in = new BufferedInputStream(new FileInputStream(file))) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) > 0) crc.update(buffer, 0, n);
        } catch (IOException e) {
            return 0;
        }
        return crc.getValue();
    }

    private static float dotSelf(float[] vector) {
        float sum = 0;
        for (float value : vector) sum += value * value;
        return sum;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static int intOf(Object o) {
        return o instanceof Number n ? n.intValue() : 0;
    }

    private static long longOf(Object o) {
        return o instanceof Number n ? n.longValue() : 0L;
    }
}
