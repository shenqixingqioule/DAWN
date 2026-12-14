package ai.ml;

/**
 * 文本特征化：字符 n-gram 哈希（hashing trick）。
 * 固定维度、无需词表，天然适配中英混排与未登录词。
 */
public final class FeatureHasher {

    /** 特征方案版本；任何改动都必须递增，避免与旧模型权重错配。 */
    public static final int VERSION = 2;
    public static final int DEFAULT_DIM = 768;

    private FeatureHasher() {}

    public static float[] hash(String text, int dim) {
        int d = Math.max(8, dim);
        float[] v = new float[d];
        String t = text == null ? "" : text.trim();
        int n = t.length();

        for (int i = 0; i < n; i++) {
            char c = t.charAt(i);
            if (isSpace(c)) continue;
            // 中文单字区分度低，权重压低；双/三字组合才是主要信号
            add(v, fnv(t, i, 1, 0x11), 0.35f);
            if (i + 1 < n && !isSpace(t.charAt(i + 1))) {
                add(v, fnv(t, i, 2, 0x23), 1.1f);
                if (i + 2 < n && !isSpace(t.charAt(i + 2))) {
                    add(v, fnv(t, i, 3, 0x37), 0.8f);
                }
            }
        }

        // 拉丁词整体特征，避免英文被逐字符切碎
        int start = -1;
        for (int i = 0; i <= n; i++) {
            boolean word = i < n && isLatin(t.charAt(i));
            if (word) {
                if (start < 0) start = i;
            } else if (start >= 0) {
                add(v, fnv(t, start, i - start, 0x51), 1.2f);
                start = -1;
            }
        }

        return l2(v);
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r';
    }

    private static boolean isLatin(char c) {
        return c < 0x2E80 && Character.isLetterOrDigit(c);
    }

    private static int fnv(String s, int from, int len, int salt) {
        int h = 0x811C9DC5 ^ (len * 0x9E3779B1) ^ salt;
        for (int i = 0; i < len; i++) {
            h ^= s.charAt(from + i);
            h *= 0x01000193;
        }
        h ^= h >>> 15;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        return h;
    }

    private static void add(float[] v, int hash) {
        add(v, hash, 1f);
    }

    private static void add(float[] v, int hash, float weight) {
        int idx = (hash & 0x7FFFFFFF) % v.length;
        float sign = (hash & 0x40000000) == 0 ? 1f : -1f;
        v[idx] += weight * sign;
    }

    private static float[] l2(float[] v) {
        double sum = 0;
        for (float x : v) sum += x * x;
        if (sum <= 1e-12) return v;
        float inv = (float) (1.0 / Math.sqrt(sum));
        for (int i = 0; i < v.length; i++) v[i] *= inv;
        return v;
    }
}
