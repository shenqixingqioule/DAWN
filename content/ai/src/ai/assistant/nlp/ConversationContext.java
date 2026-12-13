package ai.assistant.nlp;

import ai.assistant.LocalAI;
import mindustry.Vars;
import mindustry.type.Item;

import java.util.LinkedList;

public final class ConversationContext {
    public static class Turn {
        public final String user;
        public final String ai;
        public final GameEntity entity;
        public final Intent intent;
        public final long time = System.currentTimeMillis();
        public Turn(String user, String ai, GameEntity entity, Intent intent) {
            this.user = user; this.ai = ai; this.entity = entity; this.intent = intent;
        }
    }

    private static final int MAX_HISTORY = 20;
    private static final LinkedList<Turn> history = new LinkedList<>();
    private static GameEntity lastEntity;
    private static Item lastItem;
    private static Intent lastIntent = Intent.UNKNOWN;

    private static GameEntity pendingClarifyEntity = null;
    private static int clarifyTurns = 0;

    /** 仅当规则判定足够可信时才写入，用于训练数据回流；空串表示本轮不可学习。 */
    private static String learnLabel = "";

    public static GameEntity getLastEntity() { return lastEntity; }
    public static Item getLastItem() { return lastItem; }
    public static Intent getLastIntent() { return lastIntent; }
    public static LinkedList<Turn> history() { return history; }

    public static String getLearnLabel() { return learnLabel; }
    public static void setLearnLabel(String label) { learnLabel = label == null ? "" : label; }

    public static String resolvePronouns(String text) {
        String lower = text.toLowerCase();
        boolean hasPron = lower.contains("它") || lower.contains("这个")
                || lower.contains("那个") || lower.contains("这玩意");
        if (!hasPron) return text;
        if (lastEntity != null) {
            return text.replaceFirst("它|这个|那个|这玩意", lastEntity.name);
        }
        if (lastItem != null) {
            return text.replaceFirst("它|这个|那个|这玩意", lastItem.localizedName);
        }
        return text;
    }

    public static boolean hasPendingClarify() {
        return pendingClarifyEntity != null && clarifyTurns < 3;
    }
    public static GameEntity getPendingClarifyEntity() { return pendingClarifyEntity; }
    public static void requestClarify(GameEntity e) {
        pendingClarifyEntity = e;
        clarifyTurns = 0;
    }
    public static void clearPendingClarify() {
        pendingClarifyEntity = null;
        clarifyTurns = 0;
    }
    public static void incClarifyTurn() { clarifyTurns++; }

    public static void record(String user, String ai, GameEntity entity, Intent intent) {
        history.addLast(new Turn(user, ai, entity, intent));
        while (history.size() > MAX_HISTORY) history.removeFirst();

        if (entity != null) {
            lastEntity = entity;
            LocalAI.lastEntity = entity;
            if ("物品".equals(entity.type)) {
                lastItem = Vars.content.items().find(i -> i.name.equals(entity.id));
            }
        }
        lastIntent = intent;

        if (intent != Intent.UNKNOWN && intent != Intent.RESET) {
            if (entity != null && !entity.id.equals(
                    pendingClarifyEntity == null ? "" : pendingClarifyEntity.id)) {
                clearPendingClarify();
            }
        }
    }

    public static void reset() {
        history.clear();
        lastEntity = null;
        lastItem = null;
        lastIntent = Intent.UNKNOWN;
        pendingClarifyEntity = null;
        clarifyTurns = 0;
        learnLabel = "";
        LocalAI.lastEntity = null;
    }
}
