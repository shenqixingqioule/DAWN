/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  arc.struct.Seq
 *  mindustry.Vars
 *  mindustry.gen.Groups
 *  mindustry.type.Item
 *  mindustry.world.blocks.storage.CoreBlock$CoreBuild
 */
package ai.assistant.nlp;

import ai.assistant.nlp.KnowledgeBase;
import arc.struct.Seq;
import mindustry.Vars;
import mindustry.gen.Groups;
import mindustry.type.Item;
import mindustry.world.blocks.storage.CoreBlock;

public class IntentHandler {
    public static String handleRecipe(Item item) {
        if (item == null) {
            return "\u8bf7\u63d0\u4f9b\u60a8\u60f3\u67e5\u8be2\u914d\u65b9\u7684\u5177\u4f53\u7269\u54c1\u540d\u79f0\uff08\u5982\uff1a\u7845\u3001\u5851\u94a2\uff09\u3002";
        }
        Seq<String> seq = KnowledgeBase.itemRecipes.get(item);
        if (seq == null || seq.isEmpty()) {
            return "[" + item.localizedName + "] \u901a\u5e38\u662f\u57fa\u7840\u8d44\u6e90\uff0c\u76f4\u63a5\u4ece\u5730\u56fe\u4e0a\u5f00\u91c7\uff0c\u4e0d\u9700\u8981\u5408\u6210\u914d\u65b9\u3002";
        }
        StringBuilder stringBuilder = new StringBuilder("\u3010" + item.localizedName + " \u7684\u914d\u65b9\u3011\n");
        for (String string : seq) {
            stringBuilder.append("- ").append(string).append("\n");
        }
        return stringBuilder.toString();
    }

    public static String handleUsage(Item item) {
        if (item == null) {
            return "\u8bf7\u63d0\u4f9b\u60a8\u60f3\u67e5\u8be2\u7528\u9014\u7684\u5177\u4f53\u7269\u54c1\u540d\u79f0\u3002";
        }
        Seq<String> seq = KnowledgeBase.itemUsages.get(item);
        if (seq == null || seq.isEmpty()) {
            return "[" + item.localizedName + "] \u4f3c\u4e4e\u6ca1\u6709\u7528\u4e8e\u5efa\u9020\u4efb\u4f55\u539f\u7248\u6216 Mod \u7684\u6838\u5fc3\u5efa\u7b51/\u5355\u4f4d\u3002";
        }
        StringBuilder stringBuilder = new StringBuilder("\u3010" + item.localizedName + " \u7684\u4e3b\u8981\u7528\u9014\u3011\n");
        int n = Math.min(seq.size, 8);
        for (int i = 0; i < n; ++i) {
            stringBuilder.append("- ").append((String)seq.get(i)).append("\n");
        }
        if (seq.size > n) {
            stringBuilder.append("... \u7b49\u5171 ").append(seq.size).append(" \u9879\u7528\u9014\u3002");
        }
        return stringBuilder.toString();
    }

    public static String handleResource(Item item) {
        CoreBlock.CoreBuild coreBuild = Vars.player.team().core();
        if (coreBuild == null) {
            return "\u8b66\u544a\uff1a\u6838\u5fc3\u5df2\u88ab\u6467\u6bc1\uff0c\u65e0\u6cd5\u83b7\u53d6\u8d44\u6e90\uff01";
        }
        if (item != null) {
            int n = coreBuild.items.get(item);
            int n2 = coreBuild.getMaximumAccepted(item);
            String string = n == 0 ? "\u3010\u4e25\u91cd\u8b66\u544a\uff1a\u5df2\u8017\u5c3d\u3011" : ((float)n < (float)n2 * 0.2f ? "\u3010\u4f4e\u5e93\u5b58\u3011" : "\u3010\u5145\u8db3\u3011");
            return "\u8d44\u6e90\u62a5\u544a\uff1a" + item.localizedName + " \u5f53\u524d\u5e93\u5b58 " + n + " / " + n2 + " " + string;
        }
        StringBuilder stringBuilder = new StringBuilder("\u3010\u6838\u5fc3\u603b\u89c8\u3011\n");
        for (Item item2 : Vars.content.items()) {
            int n = coreBuild.items.get(item2);
            if (n <= 0) continue;
            stringBuilder.append(item2.localizedName).append(": ").append(n).append("  ");
        }
        return stringBuilder.toString();
    }

    public static String handleCombat() {
        StringBuilder stringBuilder = new StringBuilder("\u3010\u6218\u51b5\u7b80\u62a5\u3011\n\u5f53\u524d\u6ce2\u6b21: ").append(Vars.state.wave).append("\n");
        if (Vars.state.rules.waves) {
            stringBuilder.append("\u4e0b\u4e00\u6ce2\u5012\u8ba1\u65f6: ").append(String.format("%.1f", Float.valueOf(Vars.state.wavetime / 60.0f))).append(" \u79d2\n");
        }
        int n = Groups.unit.count(unit -> unit.team != Vars.player.team() && unit.isValid());
        stringBuilder.append("\u5730\u56fe\u654c\u4eba\u6570\u91cf: ").append(n).append("\n");
        if (n > 0) {
            stringBuilder.append("\u8b66\u544a\uff1a\u5df2\u63a5\u654c\uff0c\u8bf7\u68c0\u67e5\u9632\u7ebf\uff01");
        }
        return stringBuilder.toString();
    }

    public static String handleAnalysis() {
        int n;
        Item item2;
        StringBuilder stringBuilder = new StringBuilder("\u3010\u667a\u80fd\u6218\u672f\u5206\u6790\u3011\n");
        CoreBlock.CoreBuild coreBuild = Vars.player.team().core();
        if (Vars.state.wave > 10 && (item2 = (Item)Vars.content.items().find(item -> item.name.equals("silicon"))) != null && coreBuild != null && coreBuild.items.get(item2) < 10) {
            stringBuilder.append("- \u4e25\u91cd\u9690\u60a3\uff1a\u7845\u50a8\u91cf\u4f4e\u4e8e 10\uff01\u4f60\u7684\u9ad8\u7ea7\u70ae\u5854\u548c\u5de5\u5382\u5373\u5c06\u505c\u6446\uff0c\u8bf7\u7acb\u523b\u6269\u5927\u7845\u4ea7\u80fd\u3002\n");
        }
        if (Vars.state.wave > 20 && (item2 = (Item)Vars.content.items().find(item -> item.name.equals("plastanium"))) != null && coreBuild != null && coreBuild.items.get(item2) == 0) {
            stringBuilder.append("- \u540e\u671f\u8b66\u544a\uff1a\u672a\u53d1\u73b0\u5851\u94a2\u3002\u9762\u5bf9\u9ad8\u7ea7\u654c\u4eba\uff0c\u4f60\u9700\u8981\u5851\u94a2\u6765\u5efa\u9020\u66f4\u575a\u56fa\u7684\u5899\u548c\u9ad8\u7ea7\u5355\u4f4d\u3002\n");
        }
        if ((n = Vars.player.team().data().units.size) >= Vars.state.rules.unitCap) {
            stringBuilder.append("- \u5175\u529b\u6ea2\u51fa\uff1a\u5f53\u524d\u5355\u4f4d\u6570\u91cf\u5df2\u8fbe\u4e0a\u9650\uff0c\u591a\u4f59\u7684\u8d44\u6e90\u53ef\u4ee5\u7528\u4e8e\u5347\u7ea7\u70ae\u5854\u6216\u751f\u4ea7\u5f39\u836f\u3002\n");
        } else if (n == 0 && Vars.state.wave > 5) {
            stringBuilder.append("- \u519b\u961f\u7a7a\u865a\uff1a\u4f60\u6ca1\u6709\u4efb\u4f55\u5355\u4f4d\u3002\u5982\u679c\u9632\u7ebf\u88ab\u7a81\u7834\uff0c\u5c06\u6ca1\u6709\u673a\u52a8\u90e8\u961f\u8fdb\u884c\u652f\u63f4\u3002\n");
        }
        if (stringBuilder.length() == 13) {
            stringBuilder.append("\u5c40\u52bf\u7a33\u5b9a\u3002\u8d44\u6e90\u914d\u6bd4\u5408\u7406\uff0c\u9632\u7ebf\u5065\u5168\uff0c\u7ee7\u7eed\u4fdd\u6301\u3002");
        }
        return stringBuilder.toString();
    }
}

