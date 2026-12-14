/*
 * Decompiled with CFR 0.152.
 */
package ai.assistant.nlp;

public enum Intent {
    RESET(3.0f, "\u6e05\u7a7a", "\u91cd\u7f6e", "\u5fd8\u8bb0", "\u4ece\u5934", "\u91cd\u65b0\u5f00\u59cb", "reset"),
    GREETING(2.0f, "\u4f60\u597d", "\u60a8\u597d", "hi", "hello", "\u5728\u5417", "\u55e8", "\u65e9\u4e0a\u597d", "\u665a\u4e0a\u597d", "hey"),
    HELP(1.6f, "\u5e2e\u52a9", "help", "\u4f1a\u4ec0\u4e48", "\u80fd\u95ee\u4ec0\u4e48", "\u600e\u4e48\u7528", "\u529f\u80fd", "\u4ecb\u7ecd", "\u80fd\u505a\u4ec0\u4e48"),
    MOD_INTRO(1.5f, "mod", "\u6a21\u7ec4", "\u6709\u54ea\u4e9b\u5efa\u7b51", "\u52a0\u4e86\u4ec0\u4e48", "\u6dfb\u52a0\u4e86\u4ec0\u4e48", "\u5efa\u7b51\u5217\u8868", "mod\u5efa\u7b51", "\u54ea\u4e9b\u5efa\u7b51", "\u6709\u4ec0\u4e48\u5efa\u7b51", "\u6240\u6709\u5efa\u7b51", "\u5217\u51fa", "\u5efa\u7b51\u5927\u5168", "units", "buildings", "add"),
    COMPARISON(1.4f, "\u5bf9\u6bd4", "\u6bd4\u8f83", "\u54ea\u4e2a\u597d", "\u54ea\u4e2a\u5f3a", "\u8c01\u66f4", "\u76f8\u6bd4", "\u6709\u4ec0\u4e48\u533a\u522b", "vs", "\u8fd8\u662f"),
    RECIPE(1.2f, "\u600e\u4e48\u9020", "\u914d\u65b9", "\u5408\u6210", "\u5236\u9020", "\u751f\u4ea7", "\u6750\u6599", "\u9700\u8981\u4ec0\u4e48", "\u8981\u4ec0\u4e48", "\u600e\u4e48\u83b7\u5f97", "\u5982\u4f55\u83b7\u5f97", "\u54ea\u6765", "\u5236\u4f5c", "\u751f\u4ea7\u8bbe\u5907", "\u4ea7\u51fa", "craft", "recipe", "cost"),
    USAGE(1.2f, "\u6709\u4ec0\u4e48\u7528", "\u7528\u9014", "\u5e72\u561b", "\u5e72\u561b\u7684", "\u80fd\u505a\u4ec0\u4e48", "\u7528\u6765", "\u7528\u5728\u54ea", "\u6d88\u8017", "\u80fd\u9020", "used for"),
    STRATEGY(1.2f, "\u600e\u4e48\u6253", "\u653b\u7565", "\u6218\u672f", "\u6253\u6cd5", "\u5e94\u5bf9", "\u514b\u5236", "\u6253\u4e0d\u8fc7", "\u9635\u578b", "\u600e\u4e48\u9632\u5b88", "\u5982\u4f55\u51fb\u8d25"),
    ANALYSIS(1.1f, "\u5206\u6790", "\u5c40\u52bf", "\u60c5\u51b5", "\u6218\u51b5", "\u5efa\u8bae", "\u5e2e\u6211", "\u600e\u4e48\u529e", "\u5e94\u8be5", "\u63a5\u4e0b\u6765", "\u600e\u4e48\u6837", "\u8bc4\u4f30", "situation", "advice", "analyze"),
    COMBAT(1.1f, "\u6ce2\u6b21", "\u4e0b\u4e00\u6ce2", "\u5012\u8ba1\u65f6", "\u654c\u4eba", "\u602a\u7269", "\u9632\u5b88", "\u8fdb\u653b", "\u6765\u4e86", "\u6ce2\u6570", "wave"),
    RESOURCE(1.0f, "\u5e93\u5b58", "\u6709\u591a\u5c11", "\u5269", "\u7f3a", "\u50a8\u91cf", "\u73b0\u6709", "\u6570\u91cf", "\u591a\u5c11", "\u591f", "\u8d44\u6e90", "\u5b58\u91cf", "stock", "have", "much"),
    INFO(0.9f, "\u5c5e\u6027", "\u6570\u636e", "\u591a\u5c11\u8840", "\u8840\u91cf", "\u751f\u547d", "\u62a4\u7532", "\u5c04\u7a0b", "\u4f24\u5bb3", "\u901f\u5ea6", "\u662f\u4ec0\u4e48", "stats"),
    UNKNOWN(0.0f, new String[0]);

    public final float weight;
    public final String[] keywords;

    private Intent(float f, String ... stringArray) {
        this.weight = f;
        this.keywords = stringArray;
    }
}

