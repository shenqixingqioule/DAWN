package ai.ml;

import ai.ml.vector.VectorConfig;
import ai.ml.vector.VectorRepository;
import ai.ml.vector.VectorStore;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 检索门面：对外 API 与原 TF-IDF 版本保持一致，内部改由向量库承担。
 * 业务侧（ResponseEngine / AiPipeline / HTTP 接口）无需改动调用方式。
 */
public final class RetrievalIndex {

    public static final class Hit {
        public final String text;
        public final String label;
        public final float score;

        public Hit(String text, String label, float score) {
            this.text = text;
            this.label = label;
            this.score = score;
        }
    }

    private static volatile VectorRepository repo;

    private RetrievalIndex() {}

    public static boolean ready() {
        VectorRepository current = repo;
        return current != null && current.count() > 0;
    }

    public static int size() {
        VectorRepository current = repo;
        return current == null ? 0 : current.count();
    }

    public static synchronized void build(RecordStore store) {
        if (store == null) return;
        try {
            VectorRepository next = new VectorRepository(new File(store.dir(), "vector"));
            next.syncFrom(store);
            repo = next;
        } catch (Throwable ignored) {
            // 保留已有索引，检索降级为不可用而不是中断主流程
        }
    }

    public static List<Hit> search(String query, int limit) {
        VectorRepository current = repo;
        if (current == null || query == null || query.trim().isEmpty()) return Collections.emptyList();
        List<VectorStore.Hit> raw = current.search(query, limit);
        List<Hit> out = new ArrayList<>();
        for (VectorStore.Hit hit : raw) {
            if (hit.score < VectorConfig.minScore) continue;
            out.add(new Hit(hit.text, hit.label, hit.score));
        }
        return out;
    }

    public static Map<String, Object> stats() {
        VectorRepository current = repo;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ready", current != null && current.count() > 0);
        if (current != null) out.putAll(current.stats());
        return out;
    }

    public static VectorRepository repository() {
        return repo;
    }
}
