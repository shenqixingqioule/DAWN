package ai.ml.vector;

import ai.ml.Json;
import ai.ml.RecordStore;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 向量迁移工具：把现有数据仓内容嵌入并写入向量库。
 *
 * 用法：
 *   java -cp . ai.ml.vector.VectorMigration [--data ai/data] [--vector ai/data/vector] [--query 霜石]
 */
public final class VectorMigration {

    public static void main(String[] args) {
        File dataDir = new File("ai/data");
        File vectorDir = null;
        String query = "霜石";
        boolean rebuild = false;

        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--data":
                    if (i + 1 < args.length) dataDir = new File(args[++i]);
                    break;
                case "--vector":
                    if (i + 1 < args.length) vectorDir = new File(args[++i]);
                    break;
                case "--query":
                    if (i + 1 < args.length) query = args[++i];
                    break;
                case "--rebuild":
                    rebuild = true;
                    break;
                default:
                    break;
            }
        }
        if (vectorDir == null) vectorDir = new File(dataDir, "vector");

        System.out.println("== 向量迁移 ==");
        System.out.println("数据仓: " + dataDir.getAbsolutePath());
        System.out.println("向量库: " + vectorDir.getAbsolutePath());

        try {
            RecordStore store = new RecordStore(dataDir);
            if (rebuild) {
                File[] files = vectorDir.listFiles();
                if (files != null) {
                    for (File file : files) {
                        if (file.isFile()) file.delete();
                    }
                }
            }
            VectorRepository repo = new VectorRepository(vectorDir);
            int before = repo.count();
            int after = repo.syncFrom(store);
            System.out.println("迁移前 " + before + " 条，迁移后 " + after + " 条");

            Map<String, Object> stats = new LinkedHashMap<>(repo.stats());
            System.out.println("统计: " + Json.write(stats));

            List<VectorStore.Hit> hits = repo.search(query, 3);
            System.out.println("示例检索「" + query + "」：");
            for (VectorStore.Hit hit : hits) {
                System.out.printf("  %.3f  %s%n", hit.score, snippet(hit.text));
            }
        } catch (Throwable t) {
            System.out.println("迁移失败: " + t);
            System.exit(1);
        }
    }

    private static String snippet(String text) {
        if (text == null) return "";
        String value = text.replace('\n', ' ').trim();
        return value.length() <= 70 ? value : value.substring(0, 70) + "…";
    }
}
