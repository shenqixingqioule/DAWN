package ai.ml;

import ai.assistant.nlp.Intent;
import ai.assistant.nlp.TextNormalizer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 语料工厂：按意图模板与实体池确定性合成样本。
 *
 * 模组内只携带这份生成逻辑（几十 KB），十万级语料按需生成，
 * 训练时在内存里即时抽样，避免把大文件塞进模组包。
 */
public final class SampleFactory {

    public static final int CAP_PER_INTENT = 30000;
    public static final int TRAIN_PER_LABEL = 200;

    private static final String[] PREFIXES = {
            "", "请问", "想问一下", "帮我看下", "麻烦告诉我", "那个", "嗯", "话说",
            "再问下", "顺便问下", "我问问", "打扰一下", "请教一下", "帮忙查下",
            "能告诉我", "大佬", "老哥", "兄弟", "问个问题", "我想知道"
    };

    private static final String[] SUFFIXES = {"", "谢谢", "可以吗", "拜托了", "麻烦了"};

    private static final String[] ITEMS = {
            "铜", "铅", "硅", "石墨", "钛", "钍", "塑钢", "相织布", "巨浪合金",
            "爆炸混合物", "硫磺", "孢子荚", "废料", "沙子", "玻璃", "铍", "钨",
            "碳化物", "裂变物质", "致密合金", "氧化物", "霜石", "镁晶", "铬", "废钢", "废铁"
    };

    private static final String[] BLOCKS = {
            "传送带", "钛传送带", "装甲传送带", "交叉器", "路由器", "分类器", "卸载器",
            "机械钻", "气压钻", "激光钻", "爆破钻", "水泵", "石墨压机", "硅冶炼厂",
            "塑钢压缩机", "相织布编织机", "巨浪冶炼厂", "冷冻液混合器", "内燃发电机",
            "热能发电机", "蒸汽发电机", "太阳能板", "电池", "电力节点", "双管炮",
            "齐射炮", "气旋炮", "幽灵炮", "熔毁炮", "长矛炮", "电弧炮", "铜墙",
            "钛墙", "塑钢墙", "相织布墙", "核心", "单位工厂", "维修点", "质量驱动器", "逻辑处理器"
    };

    private static final String[] UNITS = {
            "匕首", "狼牙棒", "堡垒", "权杖", "统治", "新星", "脉冲星", "类星体",
            "船帆座", "乌鸦座", "爬虫", "蛛形", "旋涡", "蛛王", "毒素蛛", "耀斑",
            "地平线", "天顶", "半影", "日蚀", "单色", "多色", "巨型", "四轴", "海蝎", "轰炸机"
    };

    private static final Map<String, String[]> PATTERNS = new LinkedHashMap<>();

    static {
        PATTERNS.put("RESET", new String[]{
                "清空对话", "重置一下", "忘记刚才的内容", "从头开始吧",
                "清空上下文", "把记忆清空", "重新开始", "我们重新来过"
        });
        PATTERNS.put("GREETING", new String[]{
                "你好", "您好", "在吗", "嗨", "早上好", "晚上好", "你好助手", "嗨喽"
        });
        PATTERNS.put("HELP", new String[]{
                "你能做什么", "帮助", "怎么用你", "有哪些功能",
                "能问什么", "介绍一下自己", "你会什么", "使用说明"
        });
        PATTERNS.put("MOD_INTRO", new String[]{
                "破晓有哪些建筑", "破晓加了什么内容", "列出所有建筑", "mod建筑列表",
                "破晓有哪些单位", "这个模组添加了什么", "所有建筑都有哪些"
        });
        PATTERNS.put("ANALYSIS", new String[]{
                "分析一下局势", "现在的战况怎么样", "帮我看看该做什么", "接下来怎么办",
                "给我一点建议", "评估一下我的防线", "我现在的处境如何"
        });
        PATTERNS.put("COMBAT", new String[]{
                "下一波什么时候来", "还有多少敌人", "波次倒计时",
                "现在敌人在哪", "防守压力大吗", "这一波强不强"
        });
        PATTERNS.put("UNKNOWN", new String[]{
                "今天天气怎么样", "讲个笑话", "你喜欢什么颜色", "写一首诗",
                "一加一等于几", "股票明天会涨吗", "推荐一部电影"
        });
        PATTERNS.put("RECIPE", new String[]{
                "%s怎么造", "%s的配方是什么", "制造%s需要什么材料", "怎么做%s",
                "%s是怎么生产出来的", "获得%s的方法", "%s要什么原料",
                "生产%s用什么设备", "%s需要哪些材料"
        });
        PATTERNS.put("USAGE", new String[]{
                "%s有什么用", "%s用来干嘛", "%s的用途是什么",
                "%s能造什么", "%s用在哪里", "%s的作用是什么", "%s可以拿来做啥"
        });
        PATTERNS.put("INFO", new String[]{
                "%s的属性", "%s是什么", "%s的数据面板", "%s的介绍", "%s的基础数值"
        });
        PATTERNS.put("RESOURCE", new String[]{
                "我有多少%s", "%s还剩多少", "缺不缺%s",
                "%s的库存有多少", "核心还有多少%s"
        });
        PATTERNS.put("STRATEGY", new String[]{
                "怎么打%s", "%s怎么应付", "%s有什么弱点", "如何击败%s", "用什么阵容打%s"
        });
        PATTERNS.put("COMPARISON", new String[]{
                "%s和%s哪个好", "比较%s和%s", "%s和%s有什么区别",
                "%s还是%s更强", "%s vs %s", "对比%s和%s"
        });
    }

    private SampleFactory() {}

    /** 训练用：每个意图等距生成 perLabel 条，总量约 perLabel × 13。 */
    public static List<Sample> trainingSample(int perLabel) {
        List<List<Sample>> buckets = new ArrayList<>();
        for (Intent intent : Intent.values()) {
            buckets.add(generate(intent.name(), perLabel));
        }
        List<Sample> out = new ArrayList<>();
        int cursor = 0;
        boolean progressed = true;
        while (progressed) {
            progressed = false;
            for (List<Sample> bucket : buckets) {
                if (cursor < bucket.size()) {
                    out.add(bucket.get(cursor));
                    progressed = true;
                }
            }
            cursor++;
        }
        return out;
    }

    /** 估算可生成的总量（不写盘），用于自检与容量说明。 */
    public static int fullSize(int target) {
        List<List<Sample>> buckets = new ArrayList<>();
        for (Intent intent : Intent.values()) {
            buckets.add(generate(intent.name(), CAP_PER_INTENT));
        }
        int count = 0;
        int cursor = 0;
        while (count < target) {
            boolean progressed = false;
            for (List<Sample> bucket : buckets) {
                if (cursor < bucket.size()) {
                    count++;
                    progressed = true;
                    if (count >= target) break;
                }
            }
            if (!progressed) break;
            cursor++;
        }
        return count;
    }

    public static List<Sample> generate(String label, int cap) {
        List<Sample> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String[] patterns = PATTERNS.get(label);
        if (patterns == null) return out;

        if ("COMPARISON".equals(label)) {
            List<String> pool = new ArrayList<>();
            pool.addAll(Arrays.asList(ITEMS));
            pool.addAll(Arrays.asList(BLOCKS));
            outer:
            for (String prefix : PREFIXES) {
                for (String suffix : SUFFIXES) {
                    for (String pattern : patterns) {
                        for (int i = 0; i < pool.size(); i++) {
                            for (int j = i + 1; j < pool.size(); j++) {
                                String text = prefix + fill2(pattern, pool.get(i), pool.get(j)) + suffix;
                                if (offer(out, seen, text, label) && out.size() >= cap) break outer;
                            }
                        }
                    }
                }
            }
            return out;
        }

        String[] pool = poolFor(label);
        outer:
        for (String prefix : PREFIXES) {
            for (String suffix : SUFFIXES) {
                for (String pattern : patterns) {
                    for (String entity : pool) {
                        String text = prefix + fill(pattern, entity) + suffix;
                        if (offer(out, seen, text, label) && out.size() >= cap) break outer;
                    }
                }
            }
        }
        return out;
    }

    private static String[] poolFor(String label) {
        switch (label) {
            case "RECIPE":
            case "USAGE":
            case "RESOURCE":
            case "COMPARISON": {
                List<String> pool = new ArrayList<>();
                pool.addAll(Arrays.asList(ITEMS));
                pool.addAll(Arrays.asList(BLOCKS));
                return pool.toArray(new String[0]);
            }
            case "INFO": {
                List<String> pool = new ArrayList<>();
                pool.addAll(Arrays.asList(ITEMS));
                pool.addAll(Arrays.asList(BLOCKS));
                pool.addAll(Arrays.asList(UNITS));
                return pool.toArray(new String[0]);
            }
            case "STRATEGY":
                return UNITS;
            default:
                return new String[]{""};
        }
    }

    private static boolean offer(List<Sample> out, Set<String> seen, String text, String label) {
        String normalized = TextNormalizer.normalize(text);
        if (normalized.length() < 2 || normalized.length() > 80) return false;
        if (!seen.add(normalized)) return false;
        out.add(new Sample(normalized, label));
        return true;
    }

    private static String fill(String pattern, String entity) {
        return pattern.replace("%s", entity);
    }

    private static String fill2(String pattern, String first, String second) {
        int index = pattern.indexOf("%s");
        if (index < 0) return pattern;
        return pattern.substring(0, index) + first
                + pattern.substring(index + 2).replaceFirst("%s", second);
    }
}
