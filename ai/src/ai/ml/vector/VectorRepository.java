package ai.ml.vector;

import ai.ml.DataRecord;
import ai.ml.RecordStore;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 向量数据访问层：业务侧只依赖这一层，不直接接触文件格式。
 *
 * 当前实现为嵌入式 IVF 向量库；如果将来切换到 Qdrant/Milvus，
 * 只需替换本类实现，RetrievalIndex 与调用方无需改动。
 */
public final class VectorRepository {

    private final File dir;
    private final HashEmbedder embedder;
    private final VectorStore store;

    public VectorRepository(File dir) {
        VectorConfig.load(dir);
        this.dir = dir;
        this.embedder = new HashEmbedder(VectorConfig.dim);
        this.store = new VectorStore(dir, VectorConfig.dim, VectorConfig.nlist, VectorConfig.nprobe);
        this.store.open();
    }

    public int count() {
        return store.size();
    }

    public Map<String, Object> stats() {
        Map<String, Object> map = new LinkedHashMap<>(store.stats());
        map.put("path", dir.getAbsolutePath());
        map.put("minScore", VectorConfig.minScore);
        return map;
    }

    /** 把数据仓里的实体/知识文本同步进向量库（增量优先，结构变化时整体重建）。 */
    public synchronized int syncFrom(RecordStore records) {
        if (records == null) return store.size();

        Map<String, DataRecord> desired = new LinkedHashMap<>();
        for (DataRecord record : records.readAll()) {
            if (!searchable(record)) continue;
            desired.put(record.id, record);
        }

        boolean rebuild = store.size() != desired.size();
        if (!rebuild) {
            for (VectorStore.Entry entry : store.entries()) {
                DataRecord record = desired.get(entry.id);
                if (record == null || HashEmbedder.textHash(textOf(record)) != entry.hash) {
                    rebuild = true;
                    break;
                }
            }
        }

        if (rebuild) {
            List<VectorStore.Pending> all = new ArrayList<>(desired.size());
            for (DataRecord record : desired.values()) all.add(pending(record));
            store.replaceAll(all);
        } else {
            List<VectorStore.Pending> missing = new ArrayList<>();
            for (DataRecord record : desired.values()) {
                if (store.entry(record.id) == null) missing.add(pending(record));
            }
            if (!missing.isEmpty()) store.upsert(missing);
        }
        return store.size();
    }

    public List<VectorStore.Hit> search(String query, int limit) {
        return store.search(embedder.embed(query), limit);
    }

    public List<VectorStore.Hit> bruteSearch(String query, int limit) {
        return store.bruteSearch(embedder.embed(query), limit);
    }

    public VectorStore store() {
        return store;
    }

    private VectorStore.Pending pending(DataRecord record) {
        String text = textOf(record);
        return new VectorStore.Pending(record.id, text, record.label, record.kind,
                record.source, embedder.embed(text));
    }

    private static String textOf(DataRecord record) {
        String text = record.text == null ? "" : record.text;
        if (text.length() > VectorConfig.maxText) text = text.substring(0, VectorConfig.maxText);
        return text;
    }

    private static boolean searchable(DataRecord record) {
        if (record == null || record.text == null) return false;
        if (!"entity".equals(record.kind) && !"corpus".equals(record.kind)) return false;
        return record.text.trim().length() >= 2;
    }
}
