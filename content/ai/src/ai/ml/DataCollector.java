package ai.ml;

import arc.util.Log;
import mindustry.Vars;
import mindustry.gen.Groups;
import mindustry.type.Item;
import mindustry.type.ItemStack;
import mindustry.type.UnitType;
import mindustry.world.blocks.defense.turrets.Turret;
import mindustry.world.blocks.production.GenericCrafter;
import mindustry.world.blocks.units.UnitFactory;
import mindustry.world.consumers.ConsumeItems;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 多源自动采集器：
 * 1) 游戏内容注册表（物品/建筑/单位）
 * 2) 本地化文本（bundles 目录）
 * 3) 运行时状态（波次、敌军编成、核心库存）
 * 4) 玩家交互（问题 + 回复 + 判定到的意图）
 * 采集结果统一经过清洗与标准化后写入数据仓。
 */
public final class DataCollector {

    private DataCollector() {}

    public static int collectContent(RecordStore store) {
        if (store == null || Vars.content == null) return 0;
        ContentFilter.load();
        List<DataRecord> out = new ArrayList<>();
        try {
            for (Item item : Vars.content.items()) {
                DataRecord r = new DataRecord("content", "entity", item.localizedName + " " + item.name);
                r.entityType = "item";
                r.entityId = item.name;
                r.fields.put("localizedName", item.localizedName);
                if (item.description != null) r.fields.put("description", item.description);
                r.fields.put("explosiveness", fmt(item.explosiveness));
                r.fields.put("flammability", fmt(item.flammability));
                r.fields.put("radioactivity", fmt(item.radioactivity));
                if (item.minfo != null && item.minfo.mod != null) r.fields.put("mod", item.minfo.mod.name);
                out.add(r);
            }

            for (var block : Vars.content.blocks()) {
                // 成就/科技树节点（type=none）不是实体，跳过
                if (ContentFilter.ignored(block.name) || ContentFilter.ignored(block.localizedName)) continue;
                DataRecord r = new DataRecord("content", "entity", block.localizedName + " " + block.name);
                r.entityType = "block";
                r.entityId = block.name;
                r.fields.put("localizedName", block.localizedName);
                r.fields.put("health", String.valueOf(block.health));
                r.fields.put("size", block.size + "x" + block.size);
                if (block.description != null) r.fields.put("description", block.description);
                if (block.minfo != null && block.minfo.mod != null) r.fields.put("mod", block.minfo.mod.name);

                if (block.requirements != null && block.requirements.length > 0) {
                    StringBuilder sb = new StringBuilder();
                    for (ItemStack stack : block.requirements) {
                        if (stack.item == null) continue;
                        if (sb.length() > 0) sb.append(", ");
                        sb.append(stack.item.name).append('×').append(stack.amount);
                    }
                    r.fields.put("requirements", sb.toString());
                }

                if (block instanceof Turret turret) {
                    r.fields.put("range", String.valueOf((int) turret.range));
                    r.fields.put("reload", fmt(turret.reload));
                }

                if (block instanceof GenericCrafter crafter) {
                    if (crafter.outputItem != null) {
                        r.fields.put("output", crafter.outputItem.item.name + "×" + crafter.outputItem.amount);
                    } else if (crafter.outputItems != null && crafter.outputItems.length > 0) {
                        StringBuilder sb = new StringBuilder();
                        for (ItemStack stack : crafter.outputItems) {
                            if (sb.length() > 0) sb.append(", ");
                            sb.append(stack.item.name).append('×').append(stack.amount);
                        }
                        r.fields.put("output", sb.toString());
                    }
                    StringBuilder in = new StringBuilder();
                    if (crafter.consumers != null) {
                        for (var consume : crafter.consumers) {
                            if (consume instanceof ConsumeItems ci && ci.items != null) {
                                for (ItemStack stack : ci.items) {
                                    if (stack.item == null) continue;
                                    if (in.length() > 0) in.append(", ");
                                    in.append(stack.item.name).append('×').append(stack.amount);
                                }
                            }
                        }
                    }
                    if (in.length() > 0) r.fields.put("inputs", in.toString());
                }

                if (block instanceof UnitFactory factory && factory.plans != null) {
                    StringBuilder plans = new StringBuilder();
                    for (var plan : factory.plans) {
                        if (plan.unit == null) continue;
                        if (plans.length() > 0) plans.append(", ");
                        plans.append(plan.unit.name);
                    }
                    if (plans.length() > 0) r.fields.put("plans", plans.toString());
                }
                out.add(r);
            }

            for (UnitType unit : Vars.content.units()) {
                DataRecord r = new DataRecord("content", "entity", unit.localizedName + " " + unit.name);
                r.entityType = "unit";
                r.entityId = unit.name;
                r.fields.put("localizedName", unit.localizedName);
                r.fields.put("health", fmt(unit.health));
                r.fields.put("armor", fmt(unit.armor));
                r.fields.put("speed", fmt(unit.speed));
                r.fields.put("range", String.valueOf((int) unit.maxRange));
                r.fields.put("flying", unit.flying ? "true" : "false");
                if (unit.description != null) r.fields.put("description", unit.description);
                if (unit.minfo != null && unit.minfo.mod != null) r.fields.put("mod", unit.minfo.mod.name);
                out.add(r);
            }
        } catch (Throwable t) {
            Log.err("[破晓AI] 内容采集中断", t);
        }
        int added = store.ingest(out);
        Log.info("[破晓AI] 内容采集完成：候选 " + out.size() + " 条，新增 " + added + " 条");
        return added;
    }

    public static int collectLocale(File dir, RecordStore store) {
        if (store == null || dir == null || !dir.isDirectory()) return 0;
        List<DataRecord> out = new ArrayList<>();
        File[] files = dir.listFiles();
        if (files == null) return 0;
        for (File f : files) {
            String name = f.getName().toLowerCase(Locale.ROOT);
            if (!name.endsWith(".properties") && !name.endsWith(".hjson") && !name.endsWith(".json")) continue;
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                String line;
                int count = 0;
                while ((line = reader.readLine()) != null && count < 600) {
                    String text = RecordStore.clean(line);
                    if (text.length() < 2) continue;
                    if (text.startsWith("#") || text.startsWith("//")) continue;
                    DataRecord r = new DataRecord("locale", "corpus", text);
                    r.fields.put("file", f.getName());
                    out.add(r);
                    count++;
                }
            } catch (Exception e) {
                Log.err("[破晓AI] 读取本地化文件失败: " + f.getName(), e);
            }
        }
        int added = store.ingest(out);
        Log.info("[破晓AI] 本地化采集完成：新增 " + added + " 条");
        return added;
    }

    public static int collectTelemetry(RecordStore store) {
        if (store == null) return 0;
        try {
            if (!Vars.state.isGame() || Vars.player == null) return 0;
            long now = System.currentTimeMillis();
            DataRecord r = new DataRecord("telemetry", "state",
                    "波次 " + Vars.state.wave + " 采样 " + (now / 60000L));
            r.fields.put("wave", String.valueOf(Vars.state.wave));
            r.fields.put("map", Vars.state.map == null ? "" : Vars.state.map.name());
            r.fields.put("waveEta", String.valueOf(Math.round(Vars.state.wavetime / 60f)));
            r.fields.put("friendly", String.valueOf(Vars.player.team().data().units.size));
            r.fields.put("unitCap", String.valueOf(Vars.state.rules.unitCap));

            int enemies = Groups.unit.count(u -> u.team != Vars.player.team() && u.isValid());
            r.fields.put("enemies", String.valueOf(enemies));

            var core = Vars.player.team().core();
            if (core != null) {
                StringBuilder sb = new StringBuilder();
                for (Item item : Vars.content.items()) {
                    int amount = core.items.get(item);
                    if (amount > 0) {
                        if (sb.length() > 0) sb.append(';');
                        sb.append(item.name).append('=').append(amount);
                    }
                }
                r.fields.put("core", sb.toString());
            }
            return store.ingest(Collections.singletonList(r));
        } catch (Throwable t) {
            return 0;
        }
    }

    public static int interaction(RecordStore store, String query, String reply, String intent, String entityId) {
        if (store == null || query == null || query.trim().isEmpty()) return 0;
        DataRecord r = new DataRecord("interaction", "interaction", query);
        r.label = intent == null ? "" : intent;
        r.entityId = entityId == null ? "" : entityId;
        if (reply != null) {
            r.fields.put("reply", reply.length() > 160 ? reply.substring(0, 160) : reply);
        }
        return store.ingest(Collections.singletonList(r));
    }

    /** 用户显式纠错产生的高可信样本。 */
    public static int correction(RecordStore store, String query, String intent) {
        if (store == null || query == null || query.trim().isEmpty()) return 0;
        DataRecord r = new DataRecord("feedback", "interaction", query);
        r.label = intent == null ? "" : intent;
        r.fields.put("reply", "用户纠错");
        return store.ingest(Collections.singletonList(r));
    }

    /** 本地知识库入库（随模组内置，跨设备一致）。 */
    public static int collectKnowledge(String jsonl, RecordStore store) {
        if (store == null || jsonl == null || jsonl.isEmpty()) return 0;
        List<DataRecord> out = new ArrayList<>();
        for (String line : jsonl.split("\\r?\\n")) {
            if (line.isBlank()) continue;
            Object parsed;
            try {
                parsed = Json.parse(line);
            } catch (RuntimeException e) {
                continue;
            }
            if (!(parsed instanceof Map<?, ?> map)) continue;
            String title = String.valueOf(map.get("title"));
            String text = String.valueOf(map.get("text"));
            if (text.isEmpty()) continue;
            DataRecord r = new DataRecord("knowledge", "corpus", title + "：" + text);
            String id = String.valueOf(map.get("id"));
            if (!id.isEmpty() && !"null".equals(id)) r.id = id;
            r.fields.put("title", title);
            r.fields.put("category", String.valueOf(map.get("category")));
            r.fields.put("source", String.valueOf(map.get("source")));
            out.add(r);
        }
        int added = store.ingest(out);
        Log.info("[破晓AI] 知识库入库：" + added + " 条");
        return added;
    }

    private static String fmt(float value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
