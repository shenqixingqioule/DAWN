/*
 * Decompiled with CFR 0.152.
 */
package ai.assistant.nlp;

import java.util.HashMap;
import java.util.Map;

public final class I18n {
    private static Lang current = Lang.ZH;
    private static final Map<String, String[]> dict = new HashMap<String, String[]>();

    private static void put(String string, String string2, String string3) {
        dict.put(string, new String[]{string2, string3});
    }

    public static void setLang(Lang lang) {
        if (lang != null) {
            current = lang;
        }
    }

    public static Lang getLang() {
        return current;
    }

    public static String t(String string, Object ... objectArray) {
        String[] stringArray = dict.get(string);
        if (stringArray == null) {
            return string;
        }
        String string2 = stringArray[current == Lang.ZH ? 0 : 1];
        if (objectArray != null && objectArray.length > 0) {
            for (int i = 0; i < objectArray.length; ++i) {
                string2 = string2.replace("{" + i + "}", String.valueOf(objectArray[i]));
            }
        }
        return string2;
    }

    static {
        I18n.put("reply.notInGame", "\u8bf7\u60a8\u5148\u8fdb\u5165\u5730\u56fe\uff0c\u6211\u624d\u80fd\u4e3a\u60a8\u63d0\u4f9b\u6218\u672f\u60c5\u62a5\u3002", "Please enter a map first so I can provide tactical intel.");
        I18n.put("reply.empty", "\u8bf7\u8bf4\u51fa\u60a8\u7684\u95ee\u9898\u3002", "Please ask a question.");
        I18n.put("reply.reset", "\u4e0a\u4e0b\u6587\u8bb0\u5fc6\u5df2\u6e05\u7a7a\uff0c\u6211\u4eec\u53ef\u4ee5\u91cd\u65b0\u5f00\u59cb\u3002", "Context cleared. Let's start fresh.");
        I18n.put("reply.exception", "AI \u5904\u7406\u65f6\u53d1\u751f\u5f02\u5e38\uff0c\u8bf7\u7a0d\u540e\u518d\u8bd5\u3002", "AI encountered an error, please try again later.");
        I18n.put("greeting.reply", "\u4f60\u597d\uff01\u6211\u662f\u7834\u6653\u6218\u672f\u52a9\u624b\u3002\u6211\u53ef\u4ee5\u67e5\u8be2\u7269\u54c1\u3010\u914d\u65b9\u3011\u3001\u3010\u7528\u9014\u3011\u3001\u3010\u5e93\u5b58\u3011\uff0c\u5206\u6790\u5f53\u524d\u3010\u6218\u51b5\u3011\uff0c\u7ed9\u51fa\u3010\u9632\u5b88\u5efa\u8bae\u3011\u3001\u3010Mod \u5efa\u7b51\u5217\u8868\u3011\uff0c\u6216\u505a\u3010\u5bf9\u6bd4\u3011\u3002", "Hello! I'm the Dawn tactical assistant. I can look up item [recipes], [usages], [stock], analyze the [situation], give [defense advice], list [mod buildings], or make [comparisons].");
        I18n.put("help.reply", "\u6211\u80fd\u505a\u8fd9\u4e9b\u4e8b\uff1a\n- \u67e5\u8be2\u7269\u54c1\uff1a\"\u7845\u600e\u4e48\u9020\"\u3001\"\u5851\u94a2\u6709\u4ec0\u4e48\u7528\"\n- \u5e93\u5b58\uff1a\"\u6211\u6709\u591a\u5c11\u94dc\"\u3001\"\u6838\u5fc3\u8d44\u6e90\"\n- \u6218\u51b5\uff1a\"\u73b0\u5728\u4ec0\u4e48\u60c5\u51b5\"\u3001\"\u4e0b\u4e00\u6ce2\u4ec0\u4e48\u65f6\u5019\"\n- \u6218\u672f\uff1a\"\u600e\u4e48\u9632\u5b88\"\u3001\"\u5e7d\u7075\u600e\u4e48\u6253\"\n- \u5bf9\u6bd4\uff1a\"\u7845\u548c\u77f3\u58a8\u54ea\u4e2a\u597d\"\n- \u6570\u503c\uff1a\"\u6211\u7684\u7845\u591f\u9020 10 \u4e2a\u5904\u7406\u5668\u5417\"\n- Mod\uff1a\"\u7834\u6653\u6709\u54ea\u4e9b\u5efa\u7b51\"\u3001\"\u5217\u51fa\u6240\u6709 mod \u5efa\u7b51\"\n\u8f93\u5165\"\u91cd\u7f6e\"\u53ef\u6e05\u7a7a\u4e0a\u4e0b\u6587\u3002", "I can do the following:\n- Items: \"How to make silicon\", \"What is plastanium used for\"\n- Stock: \"How much copper do I have\"\n- Status: \"What's the situation\", \"When is the next wave\"\n- Tactics: \"How to defend\", \"How to counter the Revenant\"\n- Compare: \"Silicon vs graphite\"\n- Numbers: \"Do I have enough silicon to build 10 processors\"\n- Mods: \"What buildings does Dawn add\", \"List all mod buildings\"\nType \"reset\" to clear context.");
        I18n.put("clarify.header", "\u68c0\u6d4b\u5230\u60a8\u63d0\u5230\u4e86 [{0}]\u3002\u60a8\u60f3\u4e86\u89e3\u5b83\u7684\uff1a", "You mentioned [{0}]. What would you like to know?");
        I18n.put("clarify.option.recipe", "- \u914d\u65b9\uff08\u600e\u4e48\u9020\uff09", "- Recipe (how to craft)");
        I18n.put("clarify.option.usage", "- \u7528\u9014\uff08\u6709\u4ec0\u4e48\u7528\uff09", "- Usage");
        I18n.put("clarify.option.stock", "- \u5e93\u5b58\uff08\u6211\u6709\u591a\u5c11\uff09", "- Stock");
        I18n.put("clarify.option.info", "- \u5c5e\u6027\u6570\u636e", "- Stats");
        I18n.put("clarify.footer", "\u8bf7\u56de\u590d\u5bf9\u5e94\u5173\u952e\u8bcd\u3002", "Please reply with the corresponding keyword.");
        I18n.put("recipe.title.item", "\u3010{0} \u00b7 \u914d\u65b9\u3011", "[{0} \u00b7 Recipe]");
        I18n.put("recipe.title.block", "\u3010{0} \u00b7 \u5efa\u9020\u9700\u6c42\u3011", "[{0} \u00b7 Build Cost]");
        I18n.put("recipe.title.unit", "\u3010{0} \u00b7 \u5236\u9020\u9700\u6c42\u3011", "[{0} \u00b7 Production Cost]");
        I18n.put("recipe.noData.item", "\u8fd9\u662f\u57fa\u7840\u8d44\u6e90\uff0c\u76f4\u63a5\u4ece\u5730\u56fe\u5f00\u91c7\u6216\u7531\u7cbe\u70bc\u8bbe\u5907\u4ea7\u51fa\u7684\u4e2d\u95f4\u4ea7\u7269\u3002", "This is a base resource, mined directly or produced by refining.");
        I18n.put("recipe.noData.block", "\u6682\u65e0\u6570\u636e\uff08\u53ef\u80fd\u4e0d\u901a\u8fc7\u5e38\u89c4\u65b9\u5f0f\u751f\u4ea7\uff09\u3002", "No data (may not be produced by regular means).");
        I18n.put("recipe.device", "\u751f\u4ea7\u8bbe\u5907\uff1a{0}", "Producer: {0}");
        I18n.put("recipe.factory", "\u5236\u9020\u8bbe\u5907\uff1a{0}", "Factory: {0}");
        I18n.put("recipe.needName", "\u8bf7\u63d0\u4f9b\u5177\u4f53\u7269\u54c1\u540d\u79f0\uff08\u5982\uff1a\u7845\u3001\u5851\u94a2\u3001\u5904\u7406\u5668\uff09\u3002", "Please provide an item name (e.g. silicon, plastanium, processor).");
        I18n.put("usage.title", "\u3010{0} \u00b7 \u7528\u9014\u3011", "[{0} \u00b7 Usage]");
        I18n.put("usage.none", "[{0}] \u6682\u65e0\u7528\u9014\u6570\u636e\uff08\u53ef\u80fd\u672a\u88ab\u4efb\u4f55\u539f\u7248\u6216 Mod \u5efa\u7b51/\u5355\u4f4d\u4f7f\u7528\uff09\u3002", "[{0}] has no recorded usage (not used by any vanilla or mod building/unit).");
        I18n.put("usage.more", "... \u7b49\u5171 {0} \u9879", "... and {0} more");
        I18n.put("usage.needName", "\u8bf7\u63d0\u4f9b\u60a8\u60f3\u67e5\u8be2\u7528\u9014\u7684\u7269\u54c1\u540d\u79f0\u3002", "Please provide an item name to query usage.");
        I18n.put("resource.title", "\u3010\u6838\u5fc3\u5e93\u5b58\u3011", "[Core Inventory]");
        I18n.put("resource.empty", "\u6838\u5fc3\u4e3a\u7a7a\u3002", "The core is empty.");
        I18n.put("resource.noPlayer", "\u65e0\u6cd5\u83b7\u53d6\u73a9\u5bb6\u4fe1\u606f\u3002", "Cannot retrieve player info.");
        I18n.put("resource.noCore", "\u8b66\u544a\uff1a\u6838\u5fc3\u5df2\u88ab\u6467\u6bc1\uff0c\u65e0\u6cd5\u83b7\u53d6\u8d44\u6e90\uff01", "Warning: core destroyed, cannot access resources.");
        I18n.put("resource.stockItem", "[{0}] \u5e93\u5b58\uff1a{1} / {2} {3}", "[{0}] Stock: {1} / {2} {3}");
        I18n.put("resource.status.exhausted", "\u3010\u8017\u5c3d\u3011", "[Exhausted]");
        I18n.put("resource.status.low", "\u3010\u4f4e\u3011", "[Low]");
        I18n.put("resource.status.ok", "\u3010\u5145\u8db3\u3011", "[OK]");
        I18n.put("resource.gap.ok", "\u3010{0}\u3011\u5145\u8db3\uff1a\u9700\u8981 {1}\uff0c\u73b0\u6709 {2}\uff0c\u5269\u4f59 {3}\u3002", "[{0}] Enough: need {1}, have {2}, surplus {3}.");
        I18n.put("resource.gap.short", "\u3010{0}\u3011\u77ed\u7f3a {1}\uff1a\u9700\u8981 {2}\uff0c\u4ec5\u6709 {3}\u3002\u4f18\u5148\u8865\u5145\u91c7\u96c6\u6216\u51b6\u70bc\u3002", "[{0}] Short by {1}: need {2}, have only {3}. Expand mining or smelting.");
        I18n.put("analysis.title", "\u3010\u667a\u80fd\u6218\u672f\u5206\u6790\u3011", "[Smart Tactical Analysis]");
        I18n.put("analysis.warn.silicon", "\u7845\u50a8\u91cf\u4f4e\u4e8e 10\uff0c\u9ad8\u7ea7\u70ae\u5854/\u5de5\u5382\u5c06\u505c\u6446\uff0c\u8bf7\u7acb\u5373\u6269\u4ea7\u3002", "Silicon below 10, advanced turrets/factories will stall. Expand production now.");
        I18n.put("analysis.warn.plast", "\u672a\u53d1\u73b0\u5851\u94a2\uff0c\u540e\u671f\u9632\u5fa1\u4e0e\u9ad8\u7ea7\u5355\u4f4d\u5c06\u53d7\u9650\u3002", "No plastanium found. Late-game defense and advanced units will be limited.");
        I18n.put("analysis.warn.titanium", "\u949b\u50a8\u91cf\u504f\u4f4e\uff0c\u53ef\u80fd\u5f71\u54cd\u9ad8\u7ea7\u5efa\u7b51\u4e0e\u5355\u4f4d\u5236\u9020\u3002", "Titanium is low, may affect advanced structures and units.");
        I18n.put("analysis.warn.unitCap", "\u5355\u4f4d\u6570\u91cf\u5df2\u8fbe\u4e0a\u9650\uff0c\u591a\u4f59\u8d44\u6e90\u53ef\u5347\u7ea7\u70ae\u5854\u6216\u751f\u4ea7\u5f39\u836f\u3002", "Unit cap reached. Spend surplus resources on turrets or ammo.");
        I18n.put("analysis.warn.noUnits", "\u4f60\u6ca1\u6709\u53ef\u63a7\u5355\u4f4d\uff0c\u9632\u7ebf\u4e00\u65e6\u88ab\u7a81\u7834\u5c06\u65e0\u673a\u52a8\u652f\u63f4\u3002", "You have no units. If the line breaks there will be no mobile support.");
        I18n.put("strategy.title.unit", "\u3010\u9488\u5bf9 {0} \u7684\u6218\u672f\u3011", "[Tactics against {0}]");
        I18n.put("strategy.unit.flying1", "- \u5b83\u662f\u7a7a\u4e2d\u5355\u4f4d\uff0c\u4f18\u5148\u7528\u9f50\u5c04\u70ae/\u6c14\u65cb\u70ae/\u6307\u6325\u4e2d\u5fc3\u62e6\u622a\u3002", "- It's air. Intercept with Salvo/Cyclone/Command Center.");
        I18n.put("strategy.unit.flying2", "- \u786e\u4fdd\u9632\u7a7a\u706b\u529b\u8986\u76d6\u6240\u6709\u53ef\u80fd\u822a\u7ebf\u3002", "- Ensure AA covers all approach vectors.");
        I18n.put("strategy.unit.ground1", "- \u5b83\u662f\u5730\u9762\u5355\u4f4d\uff0c\u5229\u7528\u5730\u5f62\u548c\u5851\u94a2\u5899\u963b\u6321\uff0c\u914d\u5408\u9f50\u5c04\u70ae\u96c6\u706b\u3002", "- Ground unit. Use terrain and plastanium walls with Salvo focus-fire.");
        I18n.put("strategy.unit.ground2", "- \u82e5\u5176\u62a4\u7532\u8f83\u9ad8\uff0c\u4f18\u5148\u90e8\u7f72\u7a7f\u7532\u5f39\u6216\u7194\u6bc1\u70ae\u3002", "- If heavily armored, use armor-piercing ammo or Meltdown.");
        I18n.put("strategy.unit.range", "- \u5176\u5c04\u7a0b\u7ea6 {0}\uff0c\u8bf7\u5728\u5176\u5c04\u7a0b\u5916\u5e03\u7f6e\u9632\u5fa1\u3002", "- Its range is about {0}. Place defenses outside it.");
        I18n.put("info.title", "\u3010{0} \u00b7 {1}\u3011", "[{0} \u00b7 {1}]");
        I18n.put("info.desc", "\u7b80\u4ecb\uff1a{0}", "Description: {0}");
        I18n.put("info.cost", "\u5efa\u9020/\u5236\u9020\u9700\u6c42\uff1a{0}", "Build/Production cost: {0}");
        I18n.put("info.needName", "\u8bf7\u63d0\u4f9b\u5177\u4f53\u5b9e\u4f53\u540d\u79f0\u3002", "Please provide an entity name.");
        I18n.put("comparison.needTwo", "\u8bf7\u63d0\u4f9b\u8981\u5bf9\u6bd4\u7684\u4e24\u4e2a\u5b9e\u4f53\u540d\u79f0\u3002", "Please provide two entities to compare.");
        I18n.put("comparison.same", "\u4e0d\u80fd\u5bf9\u6bd4\u540c\u4e00\u4e2a\u4e1c\u897f\u3002", "Cannot compare the same entity.");
        I18n.put("comparison.title", "\u3010{0}\u3011 vs \u3010{1}\u3011", "[{0}] vs [{1}]");
        I18n.put("comparison.diff", "- {0}\uff1a{1} / {2}", "- {0}: {1} / {2}");
        I18n.put("comparison.eq", "- \u4e24\u8005\u516c\u5f00\u5c5e\u6027\u57fa\u672c\u4e00\u81f4\u3002", "- Public stats are basically the same.");
        I18n.put("comparison.cost.title", "\u5efa\u9020/\u5236\u9020\u9700\u6c42\uff1a", "Build/Production cost:");
        I18n.put("combat.title", "\u3010\u6218\u51b5\u3011", "[Situation]");
        I18n.put("combat.wave", "- \u6ce2\u6b21\uff1a{0}", "- Wave: {0}");
        I18n.put("combat.nextWave", "- \u4e0b\u4e00\u6ce2\uff1a{0} \u79d2", "- Next wave: {0}s");
        I18n.put("combat.enemies", "- \u654c\u65b9\u5355\u4f4d\uff1a{0}", "- Enemy units: {0}");
        I18n.put("combat.friendly", "- \u6211\u65b9\u5355\u4f4d\uff1a{0} / {1}", "- Friendly units: {0} / {1}");
        I18n.put("threat.summary", "\u5f53\u524d\u6ce2\u6b21 {0}\uff0c\u5730\u56fe\u4e0a\u654c\u65b9\u5355\u4f4d {1} \u4e2a\u3002", "Wave {0}, {1} hostile units on the map.");
        I18n.put("threat.composition", "\u5a01\u80c1\u6784\u6210\uff1a", "Composition: ");
        I18n.put("threat.level", "\u7efc\u5408\u5a01\u80c1\u7b49\u7ea7\uff1a{0}\u3002", "Overall threat level: {0}.");
        I18n.put("threat.level.low", "\u4f4e", "Low");
        I18n.put("threat.level.med", "\u4e2d", "Medium");
        I18n.put("threat.level.high", "\u9ad8", "High");
        I18n.put("threat.level.extreme", "\u6781\u9ad8", "Extreme");
        I18n.put("threat.flying", "\u26a0 \u68c0\u6d4b\u5230\u7a7a\u4e2d\u5355\u4f4d\uff0c\u8bf7\u786e\u4fdd\u9632\u7a7a\u706b\u529b\u8986\u76d6\u3002", "\u26a0 Air units detected. Ensure AA coverage.");
        I18n.put("threat.armored", "\u26a0 \u68c0\u6d4b\u5230\u91cd\u7532\u5355\u4f4d\uff0c\u8bf7\u51c6\u5907\u7a7f\u7532/\u9ad8\u4f24\u5bb3\u6b66\u5668\u3002", "\u26a0 Heavy armor detected. Prepare armor-piercing / high-damage weapons.");
        I18n.put("defense.title", "\u3010\u9632\u5b88\u5efa\u8bae\u3011", "[Defense Advice]");
        I18n.put("defense.early1", "- \u65e9\u671f\uff1a\u53cc\u7ba1\u70ae\uff08Duo\uff09+ \u5206\u6563\u70ae\uff08Scatter\uff09\u8db3\u591f\u3002", "- Early: Duo + Scatter are enough.");
        I18n.put("defense.early2", "- \u5c3d\u5feb\u5efa\u7acb\u94dc/\u94c5\u5f00\u91c7\u7ebf\u3002", "- Establish copper/lead mining quickly.");
        I18n.put("defense.mid1", "- \u4e2d\u671f\uff1a\u5347\u7ea7\u9f50\u5c04\u70ae\uff08Salvo\uff09\u3001\u6ce2\u6d6a\u70ae\uff08Wave\uff09\u3002", "- Mid: upgrade to Salvo, Wave.");
        I18n.put("defense.mid2", "- \u8865\u5145\u7ef4\u4fee\u70b9\uff08Repair Point\uff09\uff0c\u5f00\u59cb\u751f\u4ea7\u7845/\u949b\u3002", "- Add Repair Points, start silicon/titanium production.");
        I18n.put("defense.late1", "- \u540e\u671f\uff1a\u5851\u94a2\u5899\u3001\u76f8\u7ec7\u5e03\u5899\u3001\u5e7d\u7075\u70ae\uff08Spectre\uff09\u3001\u7194\u6bc1\u70ae\uff08Meltdown\uff09\u3002", "- Late: plastanium/phase walls, Spectre, Meltdown.");
        I18n.put("defense.late2", "- \u4fdd\u8bc1\u5f39\u836f\u4f9b\u5e94\uff0c\u90e8\u7f72 T3+ \u5355\u4f4d\u673a\u52a8\u652f\u63f4\u3002", "- Keep ammo supply, deploy T3+ mobile support.");
        I18n.put("defense.flying", "- \u26a0 \u6709\u7a7a\u4e2d\u5355\u4f4d\uff1a\u52a0\u88c5\u9f50\u5c04\u70ae/\u6c14\u65cb\u70ae/\u6307\u6325\u4e2d\u5fc3\u3002", "- \u26a0 Air units present: add Salvo/Cyclone/Command Center.");
        I18n.put("stock.title", "\u3010\u5e93\u5b58\u5065\u5eb7\u5ea6\u3011", "[Inventory Health]");
        I18n.put("stock.ok", " \u826f\u597d\u3002", " Good.");
        I18n.put("stock.warn", "- {0} \u4f4e\u4e8e\u5b89\u5168\u7ebf ({1}/{2})", "- {0} below safety line ({1}/{2})");
        I18n.put("stock.noCore", "\u6838\u5fc3\u4e0d\u5b58\u5728\u3002", "Core not found.");
        I18n.put("fallback.1", "\u6211\u6ca1\u80fd\u5b8c\u5168\u7406\u89e3\u60a8\u7684\u95ee\u9898\u3002\u8bf7\u5177\u4f53\u8bf4\u660e\u7269\u54c1\u3001\u5355\u4f4d\u6216\u5efa\u7b51\u7684\u540d\u79f0\uff0c\u4f8b\u5982\uff1a\"\u7845\u600e\u4e48\u9020\"\u3001\"\u5e7d\u7075\u7684\u5c04\u7a0b\"\u3001\"\u73b0\u5728\u6218\u51b5\u5982\u4f55\"\u3002", "I didn't quite understand. Please specify an item, unit, or building, e.g. \"how to make silicon\", \"Revenant range\", \"what's the situation\".");
        I18n.put("fallback.2", "\u4f5c\u4e3a\u6218\u672f AI\uff0c\u6211\u719f\u77e5\u539f\u7248\u548c Mod \u7684\u5b9e\u4f53\u6570\u636e\u3002\u60a8\u53ef\u4ee5\u95ee\u6211\u67d0\u6837\u4e1c\u897f\u7684\u3010\u7528\u9014\u3011\u3001\u3010\u914d\u65b9\u3011\u3001\u3010\u5c5e\u6027\u3011\uff0c\u6216\u95ee\u3010\u6218\u51b5\u3011\u4e0e\u3010\u9632\u5b88\u5efa\u8bae\u3011\u3002", "As a tactical AI, I know all vanilla and mod entity data. Ask about [usage], [recipe], [stats], or [situation] and [defense advice].");
        I18n.put("fallback.3", "\u6362\u4e2a\u8bf4\u6cd5\u8bd5\u8bd5\uff1f\u4f8b\u5982\uff1a\"\u5851\u94a2\u6709\u4ec0\u4e48\u7528\"\u3001\"\u6211\u6709\u591a\u5c11\u949b\"\u3001\"\u600e\u4e48\u9632\u5b88\u7b2c 20 \u6ce2\"\u3002", "Try rephrasing, e.g. \"what is plastanium for\", \"how much titanium do I have\", \"how to defend wave 20\".");
        I18n.put("fallback.followup", "\u6211\u6ca1\u5b8c\u5168\u7406\u89e3\u3002\u5982\u679c\u60a8\u662f\u5728\u8ffd\u95ee\u521a\u521a\u63d0\u5230\u7684\u4e8b\u7269\uff0c\u53ef\u4ee5\u8865\u5145\u5173\u952e\u8bcd\uff08\u5982\"\u914d\u65b9\"\u3001\"\u7528\u9014\"\u3001\"\u5e93\u5b58\"\uff09\u3002", "I didn't fully understand. If you're following up on the previous topic, add a keyword like [recipe], [usage], [stock].");
        I18n.put("mod.none.title", "\u3010Mod \u5efa\u7b51\u3011", "[Mod Buildings]");
        I18n.put("mod.none.desc", "\u5f53\u524d\u6ca1\u6709\u52a0\u8f7d\u4efb\u4f55\u5e26\u5efa\u7b51\u7684 Mod\u3002", "No mods with buildings are loaded.");
        I18n.put("mod.list.title", "\u3010Mod \u5efa\u7b51\u603b\u89c8\u3011", "[Mod Buildings Overview]");
        I18n.put("mod.list.item", "- {0}\uff1a{1} \u4e2a\u5efa\u7b51", "- {0}: {1} buildings");
        I18n.put("mod.list.hint", "\u60f3\u67e5\u770b\u67d0\u4e2a Mod \u7684\u8be6\u7ec6\u5efa\u7b51\u5217\u8868\uff0c\u8bf7\u8bf4\u51fa\u5b83\u7684\u540d\u5b57\uff08\u5982\"\u7834\u6653\u6709\u54ea\u4e9b\u5efa\u7b51\"\uff09\u3002", "Say a mod's name to see its building list (e.g. \"what buildings does Dawn add\").");
        I18n.put("mod.detail.title", "\u3010{0} \u00b7 \u5171 {1} \u4e2a\u5efa\u7b51\u3011", "[{0} \u00b7 {1} buildings]");
        I18n.put("mod.detail.item", "- {0}\uff08{1}\uff0cHP {2}\uff0c\u9700\u6c42\uff1a{3}\uff09", "- {0} ({1}, HP {2}, cost: {3})");
        I18n.put("mod.detail.more", "... \u8fd8\u6709 {0} \u4e2a", "... {0} more");
    }

    public static enum Lang {
        ZH,
        EN;

    }
}

