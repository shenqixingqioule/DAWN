package ai.ml.vector;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * 向量库配置：开发、测试、生产共用同一份 ai/vector.properties。
 */
public final class VectorConfig {

    public static final String FILE = "vector.properties";

    public static int dim = 256;
    public static int nlist = 16;
    public static int nprobe = 4;
    public static float minScore = 0.30f;
    public static String metric = "cosine";
    public static int maxText = 400;

    private static boolean loaded;

    private VectorConfig() {}

    public static synchronized void load(File vectorDir) {
        if (loaded) return;
        loaded = true;
        File file = locate(vectorDir);
        if (file == null || !file.isFile()) return;
        Properties p = new Properties();
        try (InputStreamReader reader = new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8)) {
            p.load(reader);
        } catch (IOException ignored) {
            return;
        }
        dim = clamp(intOf(p, "dim", dim), 32, 1024);
        nlist = clamp(intOf(p, "nlist", nlist), 1, 4096);
        nprobe = clamp(intOf(p, "nprobe", nprobe), 1, nlist);
        metric = p.getProperty("metric", metric).trim();
        maxText = clamp(intOf(p, "maxText", maxText), 32, 4000);
        try {
            minScore = Float.parseFloat(p.getProperty("minScore", String.valueOf(minScore)).trim());
        } catch (NumberFormatException ignored) { }
    }

    private static File locate(File vectorDir) {
        File current = vectorDir;
        for (int i = 0; i < 4 && current != null; i++) {
            File candidate = new File(current, FILE);
            if (candidate.isFile()) return candidate;
            current = current.getParentFile();
        }
        return null;
    }

    private static int intOf(Properties p, String key, int fallback) {
        try {
            return Integer.parseInt(p.getProperty(key, String.valueOf(fallback)).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    /** 测试用：允许在同一个 JVM 中重新加载。 */
    public static synchronized void reset() {
        loaded = false;
        dim = 256;
        nlist = 16;
        nprobe = 4;
        minScore = 0.30f;
        metric = "cosine";
        maxText = 400;
    }
}
