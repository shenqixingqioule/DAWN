package ai.ml;

import arc.files.Fi;
import arc.util.Log;
import mindustry.Vars;
import mindustry.mod.Mods.LoadedMod;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 内容过滤：识别 content 中 type=none 的纯研究/成就节点。
 *
 * 这些节点只用于科技树解锁，不是可放置实体，不应进入实体库、问答与训练数据。
 * 这里只读取它们的 name 作为排除名单，其余字段一律不使用。
 */
public final class ContentFilter {

    private static final Pattern TYPE_NONE =
            Pattern.compile("\"type\"\\s*:\\s*\"none\"", Pattern.CASE_INSENSITIVE);
    private static final Pattern NAME =
            Pattern.compile("\"name\"\\s*:\\s*\"([^\"]+)\"");

    private static final Set<String> ignored = new HashSet<>();
    private static boolean loaded;

    private ContentFilter() {}

    /** 游戏内调用：优先按真实目录扫描，压缩包安装时退回 Fi 遍历。 */
    public static synchronized void load() {
        if (loaded) return;
        loaded = true;
        try {
            LoadedMod mod = Vars.mods.locateMod("破晓");
            if (mod == null) return;
            Fi content = mod.root.child("content");
            if (!content.exists()) return;

            File real = content.file();
            int found;
            if (real != null && real.isDirectory()) {
                found = scanDirectory(real);
            } else {
                int before = ignored.size();
                walkFi(content);
                found = ignored.size() - before;
            }
            if (found > 0) {
                Log.info("[破晓AI] 已排除 " + found + " 个 type=none 节点（成就/科技树，非实体）");
            }
        } catch (Throwable t) {
            Log.err("[破晓AI] 扫描 content 失败", t);
        }
    }

    private static void walkFi(Fi dir) {
        Fi[] children = dir.list();
        if (children == null) return;
        for (Fi child : children) {
            if (child.isDirectory()) {
                walkFi(child);
            } else if (child.name().toLowerCase(Locale.ROOT).endsWith(".json")) {
                try {
                    scanText(child.readString());
                } catch (Throwable ignoredEx) { }
            }
        }
    }

    /** 离线可调用的目录扫描，返回新增的排除项数量。 */
    public static synchronized int scanDirectory(File dir) {
        if (dir == null || !dir.isDirectory()) return 0;
        int before = ignored.size();
        walkFile(dir);
        return ignored.size() - before;
    }

    private static void walkFile(File dir) {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                walkFile(child);
            } else if (child.getName().toLowerCase(Locale.ROOT).endsWith(".json")) {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(new FileInputStream(child), StandardCharsets.UTF_8))) {
                    StringBuilder sb = new StringBuilder();
                    char[] buf = new char[4096];
                    int n;
                    while ((n = reader.read(buf)) > 0) sb.append(buf, 0, n);
                    scanText(sb.toString());
                } catch (Exception ignoredEx) { }
            }
        }
    }

    private static void scanText(String text) {
        if (text == null || text.isEmpty()) return;
        try {
            Object parsed = Json.parse(text);
            if (parsed instanceof Map<?, ?> m) {
                Object type = m.get("type");
                if (type != null && "none".equalsIgnoreCase(String.valueOf(type).trim())) {
                    Object name = m.get("name");
                    if (name != null) add(String.valueOf(name));
                }
                return;
            }
        } catch (RuntimeException ignoredEx) {
            // 非严格 JSON 时走文本兜底
        }
        if (TYPE_NONE.matcher(text).find()) {
            Matcher matcher = NAME.matcher(text);
            if (matcher.find()) add(matcher.group(1));
        }
    }

    private static void add(String name) {
        String key = normalize(name);
        if (!key.isEmpty()) ignored.add(key);
    }

    /** 判断某个方块/单位是否属于被排除的 type=none 节点。 */
    public static boolean ignored(String idOrName) {
        if (idOrName == null || ignored.isEmpty()) return false;
        return ignored.contains(normalize(idOrName));
    }

    public static int size() {
        return ignored.size();
    }

    public static Set<String> snapshot() {
        return new HashSet<>(ignored);
    }

    private static String normalize(String raw) {
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == ' ' || c == '\t' || c == '-' || c == '_') continue;
            sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }
}
