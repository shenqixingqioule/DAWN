package ai.ml;

import java.util.ArrayList;
import java.util.List;

/**
 * 自举语料：按意图组织的种子问句。
 * 冷启动阶段用它配合规则引擎做弱监督训练，之后由真实交互数据逐步替换。
 */
public final class SeedCorpus {

    private SeedCorpus() {}

    private static final String[] ITEMS = {
            "铜", "铅", "硅", "石墨", "钛", "塑钢", "相织布", "爆炸混合物",
            "巨浪合金", "孢子荚", "硫磺", "废料", "沙子", "玻璃", "铬", "霜石", "镁晶", "废钢"
    };

    private static final String[] UNITS = {"幽灵", "死神", "日蚀", "天蝎", "爬虫", "坦克", "轰炸机", "海蝎"};

    private static final String[] WAVES = {"5", "12", "20", "35"};

    public static List<Sample> samples() {
        List<Sample> out = new ArrayList<>();

        add(out, "RESET",
                "清空对话", "重置一下", "忘记刚才的内容", "从头开始吧", "清空上下文",
                "重新开始", "把记忆清空", "重置记忆", "刚才说的都忘掉", "我们重新来过",
                "reset", "forget everything", "clear the context", "reset chat", "start over");

        add(out, "GREETING",
                "你好", "您好呀", "在吗", "嗨", "早上好", "晚上好", "你好助手", "晚上好呀",
                "你好呀", "嗨喽", "在不在",
                "hey", "hello", "hi there", "good morning", "good evening");

        add(out, "HELP",
                "你能做什么", "帮助", "怎么用你", "有哪些功能", "能问什么", "介绍一下自己",
                "你会什么", "使用说明", "我要怎么提问", "功能列表", "你擅长什么",
                "help", "what can you do", "how to use you", "show me the features", "usage guide");

        add(out, "MOD_INTRO",
                "{m}有哪些建筑", "{m}加了什么内容", "列出所有建筑", "mod建筑列表",
                "{m}有哪些单位", "这个模组添加了什么", "所有建筑都有哪些", "{m}的建筑大全",
                "{m}新增了什么", "这个mod有哪些内容",
                "what buildings does the mod add", "list all mod units", "{m} new blocks");

        add(out, "COMPARISON",
                "{i}和{i2}哪个好", "比较{i}和{i2}", "{i}和{i2}有什么区别", "{i}还是{i2}更强",
                "{i} vs {i2}", "{i}和{i2}该选哪个", "对比一下{i}和{i2}", "{i}与{i2}哪个更划算",
                "{i}和{i2}哪个更值得造", "同样是{i}和{i2}哪个优先",
                "silicon vs graphite", "compare plastanium and titanium", "which is better surge alloy or phase fabric");

        add(out, "RECIPE",
                "{i}怎么造", "{i}的配方是什么", "制造{i}需要什么材料", "怎么做{i}",
                "{i}是怎么生产出来的", "获得{i}的方法", "{i}要什么原料", "生产{i}用什么设备",
                "{i}需要哪些材料", "怎么获得{i}", "从哪里弄{i}", "{i}的合成路线",
                "how to craft silicon", "recipe for plastanium", "how do I make graphite");

        add(out, "USAGE",
                "{i}有什么用", "{i}用来干嘛", "{i}的用途是什么", "{i}能造什么",
                "{i}用在哪里", "{i}消耗到哪里", "说说{i}的用途", "{i}能生产什么",
                "{i}有什么作用", "{i}可以拿来做啥", "{i}的使用场景",
                "what is silicon used for", "what does plastanium do", "why do I need graphite");

        add(out, "STRATEGY",
                "怎么打{u}", "{u}怎么应付", "第{n}波怎么守", "防守策略是什么",
                "给点战术建议", "{u}有什么弱点", "如何击败{u}", "怎么防住空军",
                "用什么阵容打{u}", "遇到{u}该怎么办", "怎么布置防线",
                "how to counter the revenant", "defend wave 15", "best defense strategy");

        add(out, "ANALYSIS",
                "分析一下局势", "现在的战况怎么样", "帮我看看该做什么", "接下来怎么办",
                "给我一点建议", "评估一下我的防线", "我现在的处境如何", "整体局势分析",
                "我该优先做什么", "帮我复盘一下",
                "how is my base doing", "analyze my situation", "give me advice");

        add(out, "COMBAT",
                "下一波什么时候来", "还有多少敌人", "波次倒计时", "现在敌人在哪",
                "防守压力大吗", "这一波强不强", "敌人从哪边来", "下一波是空中单位吗",
                "这一波有几个敌人", "敌军还剩多少",
                "when is the next wave", "how many enemies are left", "is the next wave air");

        add(out, "RESOURCE",
                "我有多少{i}", "{i}还剩多少", "核心资源总览", "库存还够吗",
                "缺不缺{i}", "我的{i}够不够", "现在有多少资源", "核心里的资源还有多少",
                "{i}还有几个", "报一下库存",
                "how much copper do I have", "core inventory", "do I have enough silicon for 10 processors");

        add(out, "INFO",
                "{i}的属性", "{u}有多少血", "{u}的射程是多少", "{i}是什么",
                "{u}护甲多少", "{u}速度多快", "{i}的数据面板", "{u}的属性数值",
                "{i}的介绍", "{u}生命值多少", "{i}基础数据",
                "what are the stats of the revenant", "silicon properties", "unit health and armor");

        add(out, "UNKNOWN",
                "今天天气怎么样", "讲个笑话", "你喜欢什么颜色", "写一首诗",
                "一加一等于几", "股票明天会涨吗", "推荐一部电影", "帮我翻译一句话",
                "帮我订个外卖", "明天会下雨吗", "推荐一款手机", "给我讲个故事",
                "算一下一百二十三乘四五六", "世界上最高的山是什么",
                "what is the weather today", "tell me a joke", "write me a poem", "sing a song",
                "book a flight for me", "who is the president");

        return out;
    }

    private static void add(List<Sample> out, String label, String... templates) {
        for (String tpl : templates) {
            int variants = 1;
            if (tpl.contains("{i}") || tpl.contains("{i2}")) variants = Math.max(variants, 5);
            if (tpl.contains("{u}")) variants = Math.max(variants, 4);
            if (tpl.contains("{n}")) variants = Math.max(variants, 4);
            for (int v = 0; v < variants; v++) {
                String text = tpl
                        .replace("{i2}", ITEMS[(v * 7 + 11) % ITEMS.length])
                        .replace("{i}", ITEMS[(v * 5 + 3) % ITEMS.length])
                        .replace("{u}", UNITS[(v * 3) % UNITS.length])
                        .replace("{n}", WAVES[v % WAVES.length])
                        .replace("{m}", "破晓");
                out.add(new Sample(text, label));
            }
        }
    }
}
