package ai.ml;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 标准化数据记录（v1）。
 * 所有采集源（游戏内容/本地化文本/运行时状态/交互日志）统一落成这一种结构。
 */
public final class DataRecord {

    public static final String SCHEMA = "dawn-record/1";

    public String id = "";
    public String source = "";
    public String kind = "";
    public String text = "";
    public String label = "";
    public String entityType = "";
    public String entityId = "";
    public long ts = System.currentTimeMillis();
    public final Map<String, String> fields = new LinkedHashMap<>();

    public DataRecord() {}

    public DataRecord(String source, String kind, String text) {
        this.source = source == null ? "" : source;
        this.kind = kind == null ? "" : kind;
        this.text = text == null ? "" : text;
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("schema", SCHEMA);
        m.put("id", id);
        m.put("source", source);
        m.put("kind", kind);
        m.put("ts", ts);
        m.put("text", text);
        m.put("label", label);
        m.put("entityType", entityType);
        m.put("entityId", entityId);
        m.put("fields", fields);
        return Json.write(m);
    }

    public static DataRecord parse(String line) {
        if (line == null || line.isBlank()) return null;
        Object parsed;
        try {
            parsed = Json.parse(line);
        } catch (RuntimeException e) {
            return null;
        }
        if (!(parsed instanceof Map<?, ?> m)) return null;
        if (!SCHEMA.equals(str(m.get("schema")))) return null;

        DataRecord r = new DataRecord();
        r.id = str(m.get("id"));
        r.source = str(m.get("source"));
        r.kind = str(m.get("kind"));
        r.text = str(m.get("text"));
        r.label = str(m.get("label"));
        r.entityType = str(m.get("entityType"));
        r.entityId = str(m.get("entityId"));
        if (m.get("ts") instanceof Number n) r.ts = n.longValue();
        if (m.get("fields") instanceof Map<?, ?> f) {
            for (Map.Entry<?, ?> e : f.entrySet()) {
                r.fields.put(String.valueOf(e.getKey()), str(e.getValue()));
            }
        }
        return r;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    public static String makeId(String... parts) {
        long h = 0xcbf29ce484222325L;
        for (String p : parts) {
            if (p == null) {
                h ^= 0x1f;
                h *= 0x100000001b3L;
                continue;
            }
            for (int i = 0; i < p.length(); i++) {
                h ^= p.charAt(i);
                h *= 0x100000001b3L;
            }
            h ^= 0x1e;
            h *= 0x100000001b3L;
        }
        return "r" + Long.toHexString(h);
    }
}
