/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  mindustry.Vars
 *  mindustry.type.Item
 */
package ai.assistant.nlp;

import ai.assistant.nlp.IntentHandler;
import mindustry.Vars;
import mindustry.type.Item;

public class ContextManager {
    public static Item lastItem = null;
    public static String lastIntent = "";

    public static Item extractItem(String string) {
        for (Item item2 : Vars.content.items()) {
            if (!string.contains(item2.localizedName) && !string.contains(item2.name)) continue;
            return item2;
        }
        if (string.contains("\u77ff")) {
            if (string.contains("\u94dc")) {
                return (Item)Vars.content.items().find(item -> item.name.equals("copper"));
            }
            if (string.contains("\u94c5")) {
                return (Item)Vars.content.items().find(item -> item.name.equals("lead"));
            }
            if (string.contains("\u949b")) {
                return (Item)Vars.content.items().find(item -> item.name.equals("titanium"));
            }
        }
        return null;
    }

    public static String process(String string) {
        Item item;
        Object object = string.toLowerCase().trim();
        if ((((String)object).contains("\u5b83") || ((String)object).contains("\u8fd9\u4e2a") || ((String)object).equals("\u600e\u4e48\u9020") || ((String)object).equals("\u6709\u4ec0\u4e48\u7528")) && lastItem != null) {
            object = ContextManager.lastItem.localizedName + (String)object;
        }
        if ((item = ContextManager.extractItem((String)object)) != null) {
            lastItem = item;
        }
        if (ContextManager.matches((String)object, "\u600e\u4e48\u9020", "\u914d\u65b9", "\u5408\u6210", "\u5982\u4f55\u83b7\u5f97", "\u54ea\u91cc\u751f\u4ea7", "\u8981\u4ec0\u4e48\u6750\u6599")) {
            lastIntent = "recipe";
            return IntentHandler.handleRecipe(item);
        }
        if (ContextManager.matches((String)object, "\u6709\u4ec0\u4e48\u7528", "\u5e72\u561b\u7684", "\u7528\u9014", "\u80fd\u9020\u4ec0\u4e48", "\u6d88\u8017")) {
            lastIntent = "usage";
            return IntentHandler.handleUsage(item);
        }
        if (ContextManager.matches((String)object, "\u5e93\u5b58", "\u6709\u591a\u5c11", "\u8d44\u6e90", "\u7f3a", "\u6838\u5fc3")) {
            lastIntent = "resource";
            return IntentHandler.handleResource(item);
        }
        if (ContextManager.matches((String)object, "\u6ce2\u6b21", "\u654c\u4eba", "\u9632\u5b88", "\u602a\u7269", "\u5012\u8ba1\u65f6")) {
            lastIntent = "combat";
            return IntentHandler.handleCombat();
        }
        if (ContextManager.matches((String)object, "\u5206\u6790", "\u5c40\u52bf", "\u60c5\u51b5", "\u6218\u51b5", "\u5efa\u8bae", "\u5e2e\u6211", "\u600e\u4e48\u529e")) {
            lastIntent = "analysis";
            return IntentHandler.handleAnalysis();
        }
        if (ContextManager.matches((String)object, "\u4f60\u597d", "\u4f60\u662f\u8c01", "hi", "hello")) {
            return "\u6211\u662f\u60a8\u7684\u6218\u672f AI \u52a9\u624b\u3002\u6211\u53ef\u4ee5\u67e5\u8be2\u5168\u6e38\u620f\u4efb\u4f55\u7269\u54c1\u7684\u914d\u65b9\u3001\u7528\u9014\uff0c\u5206\u6790\u5f53\u524d\u6218\u51b5\uff0c\u6216\u67e5\u8be2\u8d44\u6e90\u5e93\u5b58\u3002";
        }
        if (item != null) {
            return "\u68c0\u6d4b\u5230\u60a8\u63d0\u5230\u4e86 [" + item.localizedName + "]\u3002\u60a8\u662f\u60f3\u67e5\u8be2\u5b83\u7684\u3010\u5e93\u5b58\u3011\u3001\u3010\u914d\u65b9\u3011\u8fd8\u662f\u3010\u7528\u9014\u3011\uff1f";
        }
        return "\u62b1\u6b49\uff0c\u7531\u4e8e\u6ca1\u6709\u63a5\u5165\u5916\u7f51\u5927\u6a21\u578b\uff0c\u6211\u53ea\u80fd\u56de\u7b54\u4e0e\u6e38\u620f\u673a\u5236\u76f8\u5173\u7684\u95ee\u9898\u3002\u60a8\u53ef\u4ee5\u95ee\u6211\uff1a'\u7845\u6709\u4ec0\u4e48\u7528'\u3001'\u5851\u94a2\u600e\u4e48\u9020'\u3001'\u73b0\u5728\u7684\u6218\u51b5\u5982\u4f55'\u3002";
    }

    private static boolean matches(String string, String ... stringArray) {
        for (String string2 : stringArray) {
            if (!string.contains(string2)) continue;
            return true;
        }
        return false;
    }
}

