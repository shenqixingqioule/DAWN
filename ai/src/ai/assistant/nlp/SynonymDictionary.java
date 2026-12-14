/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  mindustry.Vars
 *  mindustry.type.Item
 */
package ai.assistant.nlp;

import java.util.HashMap;
import java.util.Map;
import mindustry.Vars;
import mindustry.type.Item;

public final class SynonymDictionary {
    private static final Map<String, String> alias = new HashMap<String, String>();
    private static boolean built = false;

    public static synchronized void build() {
        if (built) {
            return;
        }
        built = true;
        SynonymDictionary.put("\u94dc\u77ff", "copper");
        SynonymDictionary.put("\u94dc", "copper");
        SynonymDictionary.put("\u94c5\u77ff", "lead");
        SynonymDictionary.put("\u94c5", "lead");
        SynonymDictionary.put("\u7164\u77ff", "coal");
        SynonymDictionary.put("\u7164", "coal");
        SynonymDictionary.put("\u949b\u77ff", "titanium");
        SynonymDictionary.put("\u949b", "titanium");
        SynonymDictionary.put("\u948d", "thorium");
        SynonymDictionary.put("\u948d\u77ff", "thorium");
        SynonymDictionary.put("\u5e9f\u6599", "scrap");
        SynonymDictionary.put("\u5783\u573e", "scrap");
        SynonymDictionary.put("\u6c99", "sand");
        SynonymDictionary.put("\u6c99\u5b50", "sand");
        SynonymDictionary.put("\u94a2\u5316\u73bb\u7483", "metaglass");
        SynonymDictionary.put("\u73bb\u7483", "metaglass");
        SynonymDictionary.put("\u77f3\u58a8", "graphite");
        SynonymDictionary.put("\u7845", "silicon");
        SynonymDictionary.put("\u7845\u77ff", "silicon");
        SynonymDictionary.put("\u5851\u94a2", "plastanium");
        SynonymDictionary.put("\u5851\u80f6", "plastanium");
        SynonymDictionary.put("\u76f8\u7ec7\u5e03", "phase-fabric");
        SynonymDictionary.put("\u76f8\u4f4d", "phase-fabric");
        SynonymDictionary.put("\u76f8\u7ec7\u7269", "phase-fabric");
        SynonymDictionary.put("\u7206\u70b8\u6df7\u5408\u7269", "blast-compound");
        SynonymDictionary.put("\u7206\u70b8", "blast-compound");
        SynonymDictionary.put("\u7206\u6df7", "blast-compound");
        SynonymDictionary.put("\u5de8\u6d6a\u5408\u91d1", "surge-alloy");
        SynonymDictionary.put("\u5408\u91d1", "surge-alloy");
        SynonymDictionary.put("\u5b62\u5b50\u835a", "spore-pod");
        SynonymDictionary.put("\u5b62\u5b50", "spore-pod");
        SynonymDictionary.put("\u786b\u78fa", "pyratite");
        SynonymDictionary.put("\u71c3\u70e7\u5242", "pyratite");
        SynonymDictionary.put("\u81f4\u5bc6\u5408\u91d1", "dense-alloy");
        SynonymDictionary.put("\u88c2\u53d8\u7269\u8d28", "fissile-matter");
        SynonymDictionary.put("\u88c2\u53d8", "fissile-matter");
        SynonymDictionary.put("\u78b3\u5316\u7269", "carbide");
        SynonymDictionary.put("\u94a8", "tungsten");
        SynonymDictionary.put("\u94a8\u77ff", "tungsten");
        SynonymDictionary.put("\u94cd", "beryllium");
        SynonymDictionary.put("\u77f3\u58a8\u70ef", "graphite");
        SynonymDictionary.put("\u77ff\u77f3", "\u77ff");
        SynonymDictionary.put("\u5b58\u91cf", "\u5e93\u5b58");
        SynonymDictionary.put("\u50a8\u91cf", "\u5e93\u5b58");
    }

    private static void put(String string, String string2) {
        alias.put(string.toLowerCase(), string2.toLowerCase());
    }

    public static Map<String, String> allAliases() {
        return alias;
    }

    public static String canonical(String string) {
        if (string == null) {
            return null;
        }
        String string2 = string.toLowerCase().trim();
        return alias.getOrDefault(string2, string2);
    }

    public static Item resolveItem(String string) {
        String string2 = SynonymDictionary.canonical(string);
        return (Item)Vars.content.items().find(item -> item.name.equals(string2));
    }
}

