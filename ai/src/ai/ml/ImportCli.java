package ai.ml;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 训练数据导入工具（离线，不依赖游戏运行时）。
 *
 * 用法：java -cp . ai.ml.ImportCli &lt;样本文件&gt; [--data 数据目录] [--label 默认意图]
 * 文件格式（UTF-8，每行一条）：
 *   意图 TAB 文本
 *   或 文本 TAB 意图
 *   或 用 | 分隔；配合 --label 时整行都视为文本
 *   # 开头的行与空行会被忽略
 */
public final class ImportCli {

    private ImportCli() {}

    public static void main(String[] args) throws Exception {
        File source = null;
        File dataDir = new File("ai/data");
        String defaultLabel = null;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("--data".equals(arg) && i + 1 < args.length) {
                dataDir = new File(args[++i]);
            } else if ("--label".equals(arg) && i + 1 < args.length) {
                defaultLabel = normalizeLabel(args[++i]);
            } else if (source == null) {
                source = new File(arg);
            }
        }

        if (source == null || !source.isFile()) {
            System.out.println("[FAIL] 找不到输入文件: " + (source == null ? "(未指定)" : source));
            usage();
            System.exit(2);
        }
        if (defaultLabel != null && !DatasetBuilder.validLabel(defaultLabel)) {
            System.out.println("[FAIL] --label 不是合法意图: " + defaultLabel);
            printLabels();
            System.exit(2);
        }

        RecordStore store = new RecordStore(dataDir);
        int before = store.size();

        List<DataRecord> records = new ArrayList<>();
        int lines = 0;
        int invalid = 0;
        int blank = 0;

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(source), StandardCharsets.UTF_8))) {
            String raw;
            while ((raw = reader.readLine()) != null) {
                lines++;
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) {
                    blank++;
                    continue;
                }

                String label = defaultLabel;
                String text = line;

                int split = line.indexOf('\t');
                if (split < 0) split = line.indexOf('|');
                if (split > 0) {
                    String first = line.substring(0, split).trim();
                    String second = line.substring(split + 1).trim();
                    String firstLabel = normalizeLabel(first);
                    String secondLabel = normalizeLabel(second);
                    if (DatasetBuilder.validLabel(firstLabel)) {
                        label = firstLabel;
                        text = second;
                    } else if (DatasetBuilder.validLabel(secondLabel)) {
                        label = secondLabel;
                        text = first;
                    }
                }

                if (label == null || !DatasetBuilder.validLabel(label) || text.length() < 2) {
                    invalid++;
                    continue;
                }

                DataRecord record = new DataRecord("manual", "interaction", text);
                record.label = label;
                records.add(record);
            }
        }

        int added = store.ingest(records);
        int duplicate = records.size() - added;

        System.out.println("[导入] 文件: " + source.getAbsolutePath());
        System.out.println("  共 " + lines + " 行：有效 " + records.size()
                + " 条，新增 " + added + " 条，重复 " + duplicate
                + " 条，无效 " + invalid + " 条，空行/注释 " + blank + " 条");
        System.out.println("  数据仓: " + dataDir.getAbsolutePath() + "，现有 " + store.size()
                + " 条（此前 " + before + "）");
        System.out.println("下一步: java -cp . ai.ml.SelfTest   （重新训练并导出模型）");
    }

    private static String normalizeLabel(String raw) {
        if (raw == null) return null;
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    private static void usage() {
        System.out.println("用法: java -cp . ai.ml.ImportCli <样本文件> [--data 数据目录] [--label 默认意图]");
        System.out.println("格式: 意图<TAB>文本   或   文本<TAB>意图   或   文本|意图");
        System.out.println("示例: RECIPE\t铍矿怎么造");
        printLabels();
    }

    private static void printLabels() {
        System.out.print("可用意图: ");
        StringBuilder sb = new StringBuilder();
        for (ai.assistant.nlp.Intent intent : ai.assistant.nlp.Intent.values()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(intent.name());
        }
        System.out.println(sb);
    }
}
