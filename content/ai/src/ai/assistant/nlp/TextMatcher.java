package ai.assistant.nlp;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class TextMatcher {

    private static final int CANDIDATE_LIMIT = 200;

    public static List<GameEntity> findAllEntities(String text) {
        List<GameEntity> found = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String clean = text.toLowerCase().trim();

        // 精确/包含匹配只在倒排索引给出的候选集上做，避免全量扫描
        for (GameEntity e : EntityIndex.candidates(clean, CANDIDATE_LIMIT)) {
            String local = e.name.toLowerCase();
            String id = e.id.toLowerCase();
            if (clean.contains(local) || clean.contains(id)) {
                if (seen.add(e.id)) found.add(e);
            }
        }

        for (var entry : SynonymDictionary.allAliases().entrySet()) {
            if (clean.contains(entry.getKey())) {
                GameEntity e = EntityDatabase.findEntityById(entry.getValue());
                if (e != null && seen.add(e.id)) found.add(e);
            }
        }

        if (found.size() < 2 && clean.length() >= 3) {
            for (GameEntity e : EntityIndex.candidates(clean, CANDIDATE_LIMIT * 2)) {
                if (seen.contains(e.id)) continue;
                if (e.name.length() >= 2
                        && FuzzyMatcher.fuzzyContains(clean, e.name.toLowerCase())) {
                    if (seen.add(e.id)) found.add(e);
                }
            }
        }

        found.sort((a, b) -> Integer.compare(b.name.length(), a.name.length()));

        GameEntity last = ConversationContext.getLastEntity();
        if (last != null && !found.isEmpty()) {
            found.sort((a, b) -> {
                if (a.id.equals(last.id)) return -1;
                if (b.id.equals(last.id)) return 1;
                return 0;
            });
        }

        return found;
    }
}
