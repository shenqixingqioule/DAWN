package ai.ml;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 清理与卸载支持：
 * - 启动时清扫临时文件与历史版本残留；
 * - 在数据根目录写入归属标记，卸载脚本据此判断目录是否属于本模组；
 * - 提供运行数据清除能力。
 */
public final class Cleanup {

    /** 归属标记：卸载脚本/清理逻辑只删除带此标记的目录，避免误删用户数据。 */
    public static final String MARKER = ".dawn-ai-root";

    private Cleanup() {}

    /** 清理根目录及 data/model 下的临时/半成品文件。 */
    public static List<String> sweepTempFiles(File root) {
        List<String> removed = new ArrayList<>();
        sweep(root, removed, true);
        return removed;
    }

    private static void sweep(File dir, List<String> removed, boolean top) {
        if (dir == null || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String name = f.getName().toLowerCase(java.util.Locale.ROOT);
            if (f.isFile() && (name.endsWith(".tmp") || name.endsWith(".part"))) {
                if (f.delete()) removed.add(f.getAbsolutePath());
            } else if (f.isDirectory() && top && (name.equals("data") || name.equals("model"))) {
                sweep(f, removed, false);
            }
        }
    }

    /** 清扫旧版本可能写在游戏数据目录或系统临时目录里的残留（仅限本模组数据）。 */
    public static List<String> sweepLegacy(File gameDataDir, File currentRoot) {
        List<String> removed = new ArrayList<>();
        List<File> candidates = new ArrayList<>();
        if (gameDataDir != null) {
            candidates.add(new File(gameDataDir, "dawn-ai"));
            candidates.add(new File(gameDataDir, "dawn-ai-data"));
        }
        String tmp = System.getProperty("java.io.tmpdir");
        if (tmp != null) candidates.add(new File(tmp, "dawn-ai"));

        for (File candidate : candidates) {
            if (candidate == null || !candidate.exists()) continue;
            if (currentRoot != null
                    && candidate.getAbsoluteFile().equals(currentRoot.getAbsoluteFile())) continue;
            if (!looksLikeOurs(candidate)) continue;
            if (deleteTree(candidate)) removed.add(candidate.getAbsolutePath());
        }
        return removed;
    }

    /** 通过归属标记或数据清单确认目录属于本模组。 */
    public static boolean looksLikeOurs(File dir) {
        if (dir == null || !dir.isDirectory()) return false;
        if (new File(dir, MARKER).isFile()) return true;
        File manifest = new File(dir, "manifest.json");
        if (!manifest.isFile()) return false;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(manifest), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[2048];
            int n;
            while ((n = reader.read(buf)) > 0 && sb.length() < 4096) sb.append(buf, 0, n);
            return sb.toString().contains("dawn-record/1");
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean markInstalled(File root) {
        if (root == null || !root.isDirectory()) return false;
        try (Writer writer = new OutputStreamWriter(
                new FileOutputStream(new File(root, MARKER)), StandardCharsets.UTF_8)) {
            writer.write("dawn-ai\nroot=" + root.getAbsolutePath() + "\ncreated="
                    + System.currentTimeMillis() + "\n");
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** 删除采集数据与训练产物（保留随模组预置的模型）。 */
    public static List<String> purgeData(File root) {
        List<String> removed = new ArrayList<>();
        if (root == null) return removed;
        for (String name : new String[]{"data", "cache"}) {
            File dir = new File(root, name);
            if (dir.exists() && deleteTree(dir)) removed.add(name + "/");
        }
        return removed;
    }

    public static boolean deleteTree(File target) {
        if (target == null || !target.exists()) return true;
        if (target.isDirectory()) {
            File[] children = target.listFiles();
            if (children != null) {
                for (File child : children) deleteTree(child);
            }
        }
        return target.delete();
    }
}
