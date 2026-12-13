package ai.ml.vector;

import ai.assistant.nlp.TextNormalizer;

/**
 * 哈希嵌入模型：字符 1/2/3-gram 加词元哈希到固定维度，再做 L2 归一化。
 * 完全离线、确定性、无第三方依赖，适合在游戏内置环境运行。
 */
public final class HashEmbedder {

    public static final int VERSION = 1;

    private final int dim;

    public HashEmbedder(int dim) {
        this.dim = dim;
    }

    public int dim() {
        return dim;
    }

    public float[] embed(String text) {
        float[] vector = new float[dim];
        String normalized = TextNormalizer.normalize(text == null ? "" : text);
        if (normalized.isEmpty()) return vector;

        int n = normalized.length();
        for (int i = 0; i < n; i++) {
            char c = normalized.charAt(i);
            if (Character.isWhitespace(c)) continue;
            add(vector, "u:" + c, 1.0f);
            if (i + 1 < n && !Character.isWhitespace(normalized.charAt(i + 1))) {
                add(vector, "b:" + normalized.substring(i, i + 2), 1.4f);
            }
            if (i + 2 < n && !Character.isWhitespace(normalized.charAt(i + 1))
                    && !Character.isWhitespace(normalized.charAt(i + 2))) {
                add(vector, "t:" + normalized.substring(i, i + 3), 1.8f);
            }
        }

        int start = -1;
        for (int i = 0; i <= n; i++) {
            boolean word = i < n && isAsciiWord(normalized.charAt(i));
            if (word && start < 0) start = i;
            if (!word && start >= 0) {
                if (i - start >= 2) add(vector, "w:" + normalized.substring(start, i), 2.2f);
                start = -1;
            }
        }
        return normalize(vector);
    }

    public static float[] normalize(float[] vector) {
        double sum = 0;
        for (float v : vector) sum += v * v;
        if (sum <= 1e-9) return vector;
        float inv = (float) (1.0 / Math.sqrt(sum));
        for (int i = 0; i < vector.length; i++) vector[i] *= inv;
        return vector;
    }

    private void add(float[] vector, String feature, float weight) {
        int hash = fnv(feature);
        int index = (hash & 0x7fffffff) % dim;
        float sign = ((hash >>> 30) & 1) == 0 ? 1.0f : -1.0f;
        vector[index] += sign * weight;
    }

    private static boolean isAsciiWord(char c) {
        return (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
    }

    private static int fnv(String text) {
        int hash = 0x811c9dc5;
        for (int i = 0; i < text.length(); i++) {
            hash ^= text.charAt(i);
            hash *= 0x01000193;
        }
        return hash;
    }

    public static long textHash(String text) {
        int hash = fnv(text == null ? "" : text);
        return hash & 0xffffffffL;
    }
}
