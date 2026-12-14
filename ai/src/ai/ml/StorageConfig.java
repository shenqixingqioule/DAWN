package ai.ml;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * 统一存储位置解析与校验。
 *
 * 优先级：启动参数 -Ddawn.ai.home &gt; 环境变量 DAWN_AI_HOME &gt; ai/paths.properties &gt; 模组目录/ai
 * 硬性拒绝：盘符根目录、系统临时目录、Windows / SystemRoot / ProgramData / Program Files。
 * 目录不可写（例如模组以压缩包安装）时自动降级为只读内存模式，全程不落任何磁盘文件。
 */
public final class StorageConfig {

    public static final String PROP = "dawn.ai.home";
    public static final String ENV = "DAWN_AI_HOME";
    public static final String CONFIG = "paths.properties";

    public enum Mode { PERSISTENT, READ_ONLY }

    private static File root;
    private static Mode mode = Mode.READ_ONLY;
    private static String origin = "尚未初始化";
    private static String warning = "";
    private static boolean resolved;

    private StorageConfig() {}

    /** 解析结果，便于在不改变全局状态的情况下做校验与自检。 */
    public static final class Resolution {
        public final File root;
        public final Mode mode;
        public final String origin;
        public final String warning;

        Resolution(File root, Mode mode, String origin, String warning) {
            this.root = root;
            this.mode = mode;
            this.origin = origin;
            this.warning = warning;
        }

        public boolean writable() {
            return mode == Mode.PERSISTENT;
        }
    }

    public static synchronized void resolve(File modAiDir, String configText) {
        if (resolved) return;
        resolved = true;
        Resolution resolution = probe(modAiDir, configText);
        root = resolution.root;
        mode = resolution.mode;
        origin = resolution.origin;
        warning = resolution.warning;
    }

    /** 纯解析：按优先级确定根目录并校验，不修改全局状态。 */
    public static Resolution probe(File modAiDir, String configText) {
        File candidate = null;
        String source = null;

        String prop = System.getProperty(PROP);
        if (prop != null && !prop.trim().isEmpty()) {
            candidate = new File(prop.trim());
            source = "启动参数 -D" + PROP;
        }
        if (candidate == null) {
            String env = System.getenv(ENV);
            if (env != null && !env.trim().isEmpty()) {
                candidate = new File(env.trim());
                source = "环境变量 " + ENV;
            }
        }
        if (candidate == null) {
            String configured = readConfig(configText, modAiDir);
            if (configured != null) {
                candidate = new File(configured);
                source = CONFIG;
            }
        }
        if (candidate == null) {
            candidate = modAiDir;
            source = "默认（模组目录）";
        }

        if (!candidate.isAbsolute() && modAiDir != null) {
            candidate = new File(modAiDir, candidate.getPath());
        }
        candidate = candidate.getAbsoluteFile();

        if (forbidden(candidate)) {
            return new Resolution(candidate, Mode.READ_ONLY,
                    source + " · 路径被拒绝",
                    "配置的目录位于系统位置或盘符根目录，已拒绝写入并切换到只读内存模式");
        }
        if (!ensureWritable(candidate)) {
            return new Resolution(candidate, Mode.READ_ONLY,
                    source + " · 不可写",
                    "模组可能以压缩包形式安装，已切换到只读内存模式（不产生任何磁盘文件）");
        }
        return new Resolution(candidate, Mode.PERSISTENT, source, "");
    }

    public static File root() {
        return root;
    }

    public static File dataDir() {
        return root == null ? null : new File(root, "data");
    }

    public static File modelDir() {
        return root == null ? null : new File(root, "model");
    }

    public static Mode mode() {
        return mode;
    }

    public static boolean writable() {
        return mode == Mode.PERSISTENT;
    }

    public static String origin() {
        return origin;
    }

    public static String warning() {
        return warning;
    }

    public static String describe() {
        if (root == null) return "存储未初始化";
        return (mode == Mode.PERSISTENT ? "持久模式" : "只读内存模式")
                + " · " + root.getAbsolutePath() + " · " + origin;
    }

    /** 盘符根目录与系统位置一律拒绝。 */
    public static boolean forbidden(File path) {
        if (path == null) return true;
        File abs = path.getAbsoluteFile();
        if (abs.getParentFile() == null) return true;

        String target = normalize(abs);
        String[] denied = {
                System.getProperty("java.io.tmpdir"),
                System.getenv("WINDIR"),
                System.getenv("SystemRoot"),
                System.getenv("ProgramData"),
                System.getenv("ProgramFiles"),
                System.getenv("ProgramFiles(x86)")
        };
        for (String dir : denied) {
            if (dir == null || dir.trim().isEmpty()) continue;
            String deniedPath = normalize(new File(dir));
            if (target.equals(deniedPath) || target.startsWith(deniedPath + File.separator)) {
                return true;
            }
        }
        return false;
    }

    private static String normalize(File f) {
        return f.getAbsoluteFile().getPath().toLowerCase(Locale.ROOT);
    }

    private static boolean ensureWritable(File dir) {
        if (!dir.isDirectory() && !dir.mkdirs()) return false;
        File probe = new File(dir, ".probe");
        try (FileOutputStream out = new FileOutputStream(probe)) {
            out.write(1);
        } catch (Exception e) {
            return false;
        }
        if (!probe.delete()) probe.deleteOnExit();
        return true;
    }

    private static String readConfig(String text, File dir) {
        if (text == null && dir != null) {
            File f = new File(dir, CONFIG);
            if (f.isFile()) {
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(
                        new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line).append('\n');
                } catch (Exception e) {
                    return null;
                }
                text = sb.toString();
            }
        }
        if (text == null) return null;
        for (String raw : text.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue;
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String key = line.substring(0, eq).trim();
            String value = line.substring(eq + 1).trim();
            if (value.isEmpty()) continue;
            if ("root".equalsIgnoreCase(key)) return value;
        }
        return null;
    }
}
