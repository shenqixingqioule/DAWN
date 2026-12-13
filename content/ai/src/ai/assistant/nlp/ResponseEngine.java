package ai.assistant.nlp;

import ai.assistant.LocalAI;
import ai.ml.ModelPrior;
import mindustry.Vars;
import mindustry.gen.Groups;
import mindustry.type.Item;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ResponseEngine {
    private static final Pattern NUM_PATTERN = Pattern.compile("(\\d+)");

    public static String process(String rawInput) {
        if (rawInput == null || rawInput.trim().isEmpty()) return I18n.t("reply.empty");

        I18n.setLang(LanguageDetector.detect(rawInput));

        String normalized = TextNormalizer.normalize(rawInput);
        if (normalized.isEmpty()) return I18n.t("reply.empty");

        String resolved = ConversationContext.resolvePronouns(normalized);

        List<IntentRecognizer.Scored> prelim = IntentRecognizer.rank(resolved, false);
        Intent prelimTop = IntentRecognizer.top(prelim);
        if (prelimTop == Intent.RESET) {
            LocalAI.clearContext();
            return I18n.t("reply.reset");
        }

        List<GameEntity> entities = TextMatcher.findAllEntities(resolved);

        if (entities.isEmpty() && ConversationContext.hasPendingClarify()) {
            GameEntity pending = ConversationContext.getPendingClarifyEntity();
            if (pending != null) {
                entities.add(pending);
                ConversationContext.incClarifyTurn();
            }
        }

        // 多轮追问：没有点名实体时继承上一轮实体（例如"那配方呢"）
        if (entities.isEmpty() && ConversationContext.getLastEntity() != null
                && isFollowUp(prelimTop)) {
            entities.add(ConversationContext.getLastEntity());
        }

        // 规则打分（可解释）+ 模型概率先验
        List<IntentRecognizer.Scored> ruleIntents =
                IntentRecognizer.rank(resolved, !entities.isEmpty());
        List<IntentRecognizer.Scored> intents = ModelPrior.blend(ruleIntents, resolved);
        Intent top = IntentRecognizer.top(intents);
        boolean confident = IntentRecognizer.confident(intents);

        // 只有「规则独立判定、足够自信、且最终结论与规则一致」的样本才允许回流训练，
        // 避免把模型自身的猜测当作真值反复学习（自蒸馏漂移）。
        Intent ruleTop = IntentRecognizer.top(ruleIntents);
        boolean trusted = ruleTop != Intent.UNKNOWN
                && ruleTop == top
                && !ruleIntents.isEmpty()
                && IntentRecognizer.confident(ruleIntents)
                && ruleIntents.get(0).score >= 2.0f;

        if (top == Intent.GREETING) {
            String ans = I18n.t("greeting.reply");
            ConversationContext.record(rawInput, ans, null, Intent.GREETING);
            ConversationContext.setLearnLabel(Intent.GREETING.name());
            return ans;
        }
        if (top == Intent.HELP) {
            String ans = I18n.t("help.reply");
            ConversationContext.record(rawInput, ans, null, Intent.HELP);
            ConversationContext.setLearnLabel(Intent.HELP.name());
            return ans;
        }

        String answer;
        if (top == Intent.MOD_INTRO) {
            answer = handleModIntro(resolved);
        } else if (top == Intent.UNKNOWN || !confident) {
            answer = handleAmbiguous(resolved, entities);
        } else {
            answer = dispatch(resolved, entities, top);
        }

        GameEntity primary = entities.isEmpty() ? null : entities.get(0);
        ConversationContext.record(rawInput, answer, primary, top);
        ConversationContext.setLearnLabel(trusted ? top.name() : "");
        return answer;
    }

    private static boolean isFollowUp(Intent intent) {
        return intent == Intent.RECIPE || intent == Intent.USAGE || intent == Intent.INFO
                || intent == Intent.STRATEGY || intent == Intent.RESOURCE;
    }

    private static String dispatch(String text, List<GameEntity> entities, Intent intent) {
        GameEntity primary = entities.isEmpty() ? null : entities.get(0);
        switch (intent) {
            case RECIPE:     return handleRecipe(primary);
            case USAGE:      return handleUsage(primary);
            case RESOURCE:   return handleResource(text, primary);
            case COMBAT:     return Reasoner.threatReport() + "\n" + basicStatus();
            case ANALYSIS:   return handleAnalysis();
            case STRATEGY:   return handleStrategy(primary);
            case INFO:       return handleInfo(primary);
            case COMPARISON: return handleComparison(entities);
            case MOD_INTRO:  return handleModIntro(text);
            default:         return fallback(text);
        }
    }

    private static String handleAmbiguous(String text, List<GameEntity> entities) {
        if (entities.isEmpty()) return fallback(text);
        GameEntity e = entities.get(0);
        ConversationContext.requestClarify(e);
        AnswerComposer c = new AnswerComposer();
        c.header(I18n.t("clarify.header", e.name));
        c.line(I18n.t("clarify.option.recipe"));
        c.line(I18n.t("clarify.option.usage"));
        c.line(I18n.t("clarify.option.stock"));
        c.line(I18n.t("clarify.option.info"));
        c.line(I18n.t("clarify.footer"));
        return c.build();
    }

    private static String handleRecipe(GameEntity e) {
        if (e == null) return I18n.t("recipe.needName");
        AnswerComposer c = new AnswerComposer();
        String titleKey = "物品".equals(e.type) ? "recipe.title.item"
                : "建筑".equals(e.type) ? "recipe.title.block" : "recipe.title.unit";
        c.header(I18n.t(titleKey, e.name));

        if (e.buildCosts.isEmpty()) {
            c.line(I18n.t("物品".equals(e.type) ? "recipe.noData.item" : "recipe.noData.block"));
        } else {
            e.buildCosts.forEach((id, amt) -> {
                Item item = Vars.content.items().find(i -> i.name.equals(id));
                if (item != null) c.line("- " + item.localizedName + " × " + amt);
            });
        }
        if (e.stats.containsKey("生产设备")) c.line(I18n.t("recipe.device", e.stats.get("生产设备")));
        if (e.stats.containsKey("制造设备")) c.line(I18n.t("recipe.factory", e.stats.get("制造设备")));
        return c.build();
    }

    private static String handleUsage(GameEntity e) {
        if (e == null) return I18n.t("usage.needName");
        if (e.usedIn.isEmpty()) return I18n.t("usage.none", e.name);
        AnswerComposer c = new AnswerComposer();
        c.header(I18n.t("usage.title", e.name));
        int limit = Math.min(e.usedIn.size(), 10);
        for (int i = 0; i < limit; i++) c.line("- " + e.usedIn.get(i));
        if (e.usedIn.size() > limit) c.line(I18n.t("usage.more", e.usedIn.size() - limit));
        return c.build();
    }

    private static String handleResource(String text, GameEntity e) {
        if (Vars.player == null) return I18n.t("resource.noPlayer");
        var core = Vars.player.team().core();
        if (core == null) return I18n.t("resource.noCore");

        Item target = null;
        if (e != null && "物品".equals(e.type)) {
            target = Vars.content.items().find(i -> i.name.equals(e.id));
        }
        if (target == null) target = ConversationContext.getLastItem();

        Integer need = extractNumber(text);

        if (target != null) {
            if (need != null) return Reasoner.stockGap(target, need);
            return basicItemStock(target);
        }

        AnswerComposer c = new AnswerComposer();
        c.header(I18n.t("resource.title"));
        boolean any = false;
        for (Item item : Vars.content.items()) {
            int amt = core.items.get(item);
            if (amt > 0) {
                c.line("- " + item.localizedName + ": " + amt + " / " + core.getMaximumAccepted(item));
                any = true;
            }
        }
        if (!any) c.line(I18n.t("resource.empty"));
        return c.build();
    }

    private static String basicItemStock(Item item) {
        var core = Vars.player.team().core();
        int amt = core.items.get(item);
        int cap = core.getMaximumAccepted(item);
        String status;
        if (amt == 0) status = I18n.t("resource.status.exhausted");
        else if (amt < cap * 0.2f) status = I18n.t("resource.status.low");
        else status = I18n.t("resource.status.ok");
        return I18n.t("resource.stockItem", item.localizedName, amt, cap, status);
    }

    private static String handleAnalysis() {
        AnswerComposer c = new AnswerComposer();
        c.header(I18n.t("analysis.title"));

        var core = Vars.player.team().core();
        if (core != null) {
            int wave = Vars.state.wave;
            Item silicon = Vars.content.items().find(i -> i.name.equals("silicon"));
            Item plast = Vars.content.items().find(i -> i.name.equals("plastanium"));
            Item titanium = Vars.content.items().find(i -> i.name.equals("titanium"));
            if (wave > 10 && silicon != null && core.items.get(silicon) < 10) {
                c.warn(I18n.t("analysis.warn.silicon"));
            }
            if (wave > 20 && plast != null && core.items.get(plast) == 0) {
                c.warn(I18n.t("analysis.warn.plast"));
            }
            if (wave > 15 && titanium != null && core.items.get(titanium) < 20) {
                c.warn(I18n.t("analysis.warn.titanium"));
            }
        }

        int units = Vars.player.team().data().units.size;
        if (units >= Vars.state.rules.unitCap) {
            c.warn(I18n.t("analysis.warn.unitCap"));
        } else if (units == 0 && Vars.state.wave > 5) {
            c.warn(I18n.t("analysis.warn.noUnits"));
        }

        c.line(Reasoner.stockpileHealth());
        c.line(Reasoner.threatReport());
        return c.build();
    }

    private static String handleStrategy(GameEntity e) {
        if (e != null && "单位".equals(e.type)) {
            AnswerComposer c = new AnswerComposer();
            c.header(I18n.t("strategy.title.unit", e.name));
            boolean flying = "是".equals(e.stats.get("飞行"));
            if (flying) {
                c.line(I18n.t("strategy.unit.flying1"));
                c.line(I18n.t("strategy.unit.flying2"));
            } else {
                c.line(I18n.t("strategy.unit.ground1"));
                c.line(I18n.t("strategy.unit.ground2"));
            }
            String range = e.stats.get("射程");
            if (range != null) c.line(I18n.t("strategy.unit.range", range));
            return c.build();
        }
        return Reasoner.recommendDefense();
    }

    private static String handleInfo(GameEntity e) {
        if (e == null) return I18n.t("info.needName");
        AnswerComposer c = new AnswerComposer();
        c.header(I18n.t("info.title", e.name, e.type));
        if (e.description != null && !e.description.isBlank()) {
            c.line(I18n.t("info.desc", e.description));
        }
        for (var entry : e.stats.entrySet()) {
            c.line("- " + entry.getKey() + ": " + entry.getValue());
        }
        if (!e.buildCosts.isEmpty()) {
            c.line(I18n.t("info.cost", formatCosts(e.buildCosts)));
        }
        return c.build();
    }

    private static String handleComparison(List<GameEntity> entities) {
        if (entities.size() < 2) {
            GameEntity last = ConversationContext.getLastEntity();
            if (last != null && entities.stream().noneMatch(x -> x.id.equals(last.id))) {
                entities.add(last);
            }
        }
        if (entities.size() < 2) return I18n.t("comparison.needTwo");
        GameEntity a = entities.get(0), b = entities.get(1);
        if (a.id.equals(b.id)) return I18n.t("comparison.same");

        AnswerComposer c = new AnswerComposer();
        c.header(I18n.t("comparison.title", a.name, b.name));

        Set<String> keys = new LinkedHashSet<>();
        keys.addAll(a.stats.keySet());
        keys.addAll(b.stats.keySet());
        boolean hasDiff = false;
        for (String k : keys) {
            String va = a.stats.getOrDefault(k, "—");
            String vb = b.stats.getOrDefault(k, "—");
            if (!va.equals(vb)) {
                c.line(I18n.t("comparison.diff", k, va, vb));
                hasDiff = true;
            }
        }
        if (!hasDiff) c.line(I18n.t("comparison.eq"));

        if (!a.buildCosts.isEmpty() || !b.buildCosts.isEmpty()) {
            c.line(I18n.t("comparison.cost.title"));
            c.line("  - " + a.name + ": " + formatCosts(a.buildCosts));
            c.line("  - " + b.name + ": " + formatCosts(b.buildCosts));
        }
        return c.build();
    }

    private static String handleModIntro(String text) {
        AnswerComposer c = new AnswerComposer();
        Set<String> modNames = EntityDatabase.listModNames();

        if (modNames.isEmpty()) {
            c.header(I18n.t("mod.none.title"));
            c.line(I18n.t("mod.none.desc"));
            return c.build();
        }

        String matched = null;
        String lower = text.toLowerCase();
        for (String m : modNames) {
            if (lower.contains(m.toLowerCase())) { matched = m; break; }
        }
        if (matched == null && modNames.size() == 1) {
            matched = modNames.iterator().next();
        }

        if (matched == null) {
            c.header(I18n.t("mod.list.title"));
            for (String m : modNames) {
                c.line(I18n.t("mod.list.item", m, EntityDatabase.getModBuildings(m).size()));
            }
            c.line(I18n.t("mod.list.hint"));
            return c.build();
        }

        List<GameEntity> buildings = EntityDatabase.getModBuildings(matched);
        c.header(I18n.t("mod.detail.title", matched, buildings.size()));

        int limit = Math.min(buildings.size(), 15);
        for (int i = 0; i < limit; i++) {
            GameEntity e = buildings.get(i);
            c.line(I18n.t("mod.detail.item",
                    e.name,
                    e.stats.getOrDefault("尺寸", "?"),
                    e.stats.getOrDefault("生命值", "?"),
                    formatCosts(e.buildCosts)));
        }
        if (buildings.size() > limit) {
            c.line(I18n.t("mod.detail.more", buildings.size() - limit));
        }
        return c.build();
    }

    private static Integer extractNumber(String text) {
        Matcher m = NUM_PATTERN.matcher(text);
        if (m.find()) {
            try { return Integer.parseInt(m.group(1)); }
            catch (Exception ignored) { }
        }
        return null;
    }

    private static String formatCosts(java.util.Map<String, Integer> costs) {
        if (costs == null || costs.isEmpty()) return "—";
        StringBuilder sb = new StringBuilder();
        costs.forEach((id, amt) -> {
            Item item = Vars.content.items().find(i -> i.name.equals(id));
            if (item != null) sb.append(item.localizedName).append("×").append(amt).append(" ");
        });
        return sb.toString().trim();
    }

    private static String basicStatus() {
        StringBuilder sb = new StringBuilder(I18n.t("combat.title")).append("\n");
        sb.append(I18n.t("combat.wave", Vars.state.wave)).append("\n");
        if (Vars.state.rules.waves) {
            sb.append(I18n.t("combat.nextWave",
                    String.format("%.1f", Vars.state.wavetime / 60f))).append("\n");
        }
        int enemies = Groups.unit.count(u -> u.team != Vars.player.team() && u.isValid());
        sb.append(I18n.t("combat.enemies", enemies)).append("\n");
        sb.append(I18n.t("combat.friendly",
                Vars.player.team().data().units.size, Vars.state.rules.unitCap)).append("\n");
        return sb.toString();
    }

    private static String fallback(String input) {
        // 规则与模型都拿不准时，用本地资料检索兜底
        String retrieved = ai.ml.AiPipeline.retrieve(input);
        if (retrieved != null) return retrieved;

        Intent last = ConversationContext.getLastIntent();
        if (last != Intent.UNKNOWN && last != Intent.RESET && last != Intent.GREETING) {
            return I18n.t("fallback.followup");
        }
        long h = Math.abs((long) input.hashCode());
        int idx = (int) (h % 3) + 1;
        return I18n.t("fallback." + idx);
    }
}
