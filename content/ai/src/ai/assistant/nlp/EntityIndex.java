package ai.assistant.nlp;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 实体倒排索引：用字符 1/2-gram 生成候选集，避免每次提问都线性扫描全部实体。
 * 索引在实体库加载完成后构建一次，查询只做候选打分。
 */
public final class EntityIndex {

    private static volatile Map<String, int[]> postings = new HashMap<>();
    private static volatile GameEntity[] all = new GameEntity[0];
    private static volatile boolean built;

    private EntityIndex() {}

    public static synchronized void build() {
        List<GameEntity> list = EntityDatabase.entities;
        GameEntity[] arr = list.toArray(new GameEntity[0]);
        Map<String, List<Integer>> temp = new HashMap<>();

        for (int i = 0; i < arr.length; i++) {
            GameEntity entity = arr[i];
            String name = entity.name == null ? "" : entity.name.toLowerCase(Locale.ROOT);
            String id = entity.id == null ? "" : entity.id.toLowerCase(Locale.ROOT);
            Set<String> grams = new HashSet<>(grams(name + " " + id));
            for (String gram : grams) {
                temp.computeIfAbsent(gram, k -> new ArrayList<>()).add(i);
            }
        }

        Map<String, int[]> map = new HashMap<>(temp.size() * 2);
        for (Map.Entry<String, List<Integer>> entry : temp.entrySet()) {
            List<Integer> list2 = entry.getValue();
            int[] ids = new int[list2.size()];
            for (int i = 0; i < ids.length; i++) ids[i] = list2.get(i);
            map.put(entry.getKey(), ids);
        }
        all = arr;
        postings = map;
        built = true;
    }

    public static boolean ready() {
        return built;
    }

    public static int size() {
        return all.length;
    }

    /** 返回与查询共享 n-gram 的候选实体，按命中数降序，数量有上限。 */
    public static List<GameEntity> candidates(String text, int limit) {
        if (!built) build();
        GameEntity[] arr = all;
        Map<String, int[]> index = postings;
        if (arr.length == 0 || text == null || text.isEmpty()) return new ArrayList<>();

        int[] counts = new int[arr.length];
        for (String gram : grams(text)) {
            int[] posting = index.get(gram);
            if (posting == null) continue;
            for (int id : posting) counts[id]++;
        }

        List<Integer> hit = new ArrayList<>();
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] > 0) hit.add(i);
        }
        hit.sort((a, b) -> Integer.compare(counts[b], counts[a]));

        int take = Math.min(Math.max(1, limit), hit.size());
        List<GameEntity> out = new ArrayList<>(take);
        for (int i = 0; i < take; i++) out.add(arr[hit.get(i)]);
        return out;
    }

    static List<String> grams(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        String t = text.toLowerCase(Locale.ROOT).trim();
        int n = t.length();
        for (int i = 0; i < n; i++) {
            char c = t.charAt(i);
            if (Character.isWhitespace(c)) continue;
            out.add(String.valueOf(c));
            if (i + 1 < n && !Character.isWhitespace(t.charAt(i + 1))) {
                out.add(t.substring(i, i + 2));
            }
        }
        return out;
    }
}
