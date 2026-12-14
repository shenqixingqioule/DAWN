package ai.assistant.nlp;

import ai.ml.ContentFilter;
import mindustry.Vars;
import mindustry.type.ItemStack;
import mindustry.world.blocks.defense.turrets.Turret;
import mindustry.world.blocks.production.GenericCrafter;
import mindustry.world.blocks.units.UnitFactory;
import mindustry.world.consumers.ConsumeItems;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class EntityDatabase {
    public static final List<GameEntity> entities = new ArrayList<>();
    private static boolean loaded = false;

    private static class PendingFactory {
        final UnitFactory.UnitPlan plan;
        final String factoryName;
        PendingFactory(UnitFactory.UnitPlan plan, String factoryName) {
            this.plan = plan;
            this.factoryName = factoryName;
        }
    }

    public static void load() {
        if (loaded) return;
        loaded = true;

        // type=none 的成就/科技树节点不是实体，先建立排除名单
        ContentFilter.load();

        boolean isCampaign = Vars.state.isCampaign();
        List<PendingFactory> pending = new ArrayList<>();

        for (var item : Vars.content.items()) {
            if (isCampaign && !item.unlockedNow()) continue;
            GameEntity e = new GameEntity(item.name, item.localizedName, "物品");
            if (item.minfo != null && item.minfo.mod != null) e.modName = item.minfo.mod.name;
            e.description = item.description != null ? item.description : "一种基础资源";
            e.addStat("爆炸性", String.format("%.1f", item.explosiveness));
            e.addStat("易燃性", String.format("%.1f", item.flammability));
            e.addStat("放射性", String.format("%.1f", item.radioactivity));
            entities.add(e);
        }

        for (var block : Vars.content.blocks()) {
            if (isCampaign && !block.unlockedNow()) continue;
            if (ContentFilter.ignored(block.name) || ContentFilter.ignored(block.localizedName)) continue;
            GameEntity e = new GameEntity(block.name, block.localizedName, "建筑");
            if (block.minfo != null && block.minfo.mod != null) e.modName = block.minfo.mod.name;
            e.description = block.description != null ? block.description : "一种建筑方块";
            e.addStat("生命值", String.valueOf(block.health));
            e.addStat("尺寸", block.size + "x" + block.size);

            if (block.requirements != null) {
                StringBuilder req = new StringBuilder();
                for (ItemStack stack : block.requirements) {
                    req.append(stack.item.localizedName).append(" x").append(stack.amount).append(" ");
                    e.buildCosts.merge(stack.item.name, stack.amount, Integer::sum);
                }
                if (req.length() > 0) e.addStat("建造需求", req.toString().trim());
            }

            if (block instanceof Turret turret) {
                e.addStat("射程", String.valueOf((int) turret.range));
                e.addStat("射击速度", String.format("%.1f", turret.reload));
            }

            if (block instanceof GenericCrafter crafter) {
                ItemStack output = null;
                if (crafter.outputItem != null) output = crafter.outputItem;
                else if (crafter.outputItems != null && crafter.outputItems.length > 0) {
                    output = crafter.outputItems[0];
                }

                if (output != null) {
                    e.addStat("产出", output.item.localizedName);
                    GameEntity outE = findEntityById(output.item.name);
                    if (outE != null) {
                        outE.addStat("生产设备", crafter.localizedName);
                        if (crafter.consumers != null) {
                            for (var consume : crafter.consumers) {
                                if (consume instanceof ConsumeItems ci) {
                                    for (ItemStack s : ci.items) {
                                        outE.buildCosts.merge(s.item.name, s.amount, Integer::sum);
                                    }
                                }
                            }
                        }
                    }
                }
                if (crafter.consumers != null) {
                    StringBuilder inputs = new StringBuilder();
                    for (var consume : crafter.consumers) {
                        if (consume instanceof ConsumeItems ci) {
                            for (ItemStack s : ci.items) {
                                inputs.append(s.item.localizedName).append(" x").append(s.amount).append(" ");
                            }
                        }
                    }
                    if (inputs.length() > 0) e.addStat("生产消耗", inputs.toString().trim());
                }
            }

            if (block instanceof UnitFactory factory && factory.plans != null) {
                for (var plan : factory.plans) {
                    if (isCampaign && plan.unit != null && !plan.unit.unlockedNow()) continue;
                    pending.add(new PendingFactory(plan, factory.localizedName));
                }
            }
            entities.add(e);
        }

        for (var unit : Vars.content.units()) {
            if (isCampaign && !unit.unlockedNow()) continue;
            GameEntity e = new GameEntity(unit.name, unit.localizedName, "单位");
            if (unit.minfo != null && unit.minfo.mod != null) e.modName = unit.minfo.mod.name;
            e.description = unit.description != null ? unit.description : "一种战斗单位";
            e.addStat("生命值", String.valueOf(unit.health));
            e.addStat("护甲", String.valueOf(unit.armor));
            e.addStat("速度", String.format("%.2f", unit.speed));
            e.addStat("飞行", unit.flying ? "是" : "否");
            e.addStat("射程", String.valueOf((int) unit.maxRange));
            entities.add(e);
        }

        for (PendingFactory pf : pending) {
            if (pf.plan.unit == null) continue;
            GameEntity unitE = findEntityById(pf.plan.unit.name);
            if (unitE == null) continue;
            StringBuilder req = new StringBuilder();
            for (ItemStack stack : pf.plan.requirements) {
                req.append(stack.item.localizedName).append(" x").append(stack.amount).append(" ");
                unitE.buildCosts.merge(stack.item.name, stack.amount, Integer::sum);
            }
            unitE.addStat("制造需求", req.toString().trim());
            unitE.addStat("制造设备", pf.factoryName);
        }

        for (GameEntity e : entities) {
            if (!"物品".equals(e.type)) continue;
            for (GameEntity other : entities) {
                if (other == e) continue;
                if (other.buildCosts.containsKey(e.id)) {
                    e.addUsage("用于" + other.type + "：" + other.name);
                }
            }
        }

        // 实体入库后建立倒排索引，后续查询不再全量扫描
        EntityIndex.build();
    }

    public static GameEntity findEntityById(String id) {
        if (id == null) return null;
        for (GameEntity e : entities) {
            if (e.id.equals(id)) return e;
        }
        return null;
    }

    public static Set<String> listModNames() {
        Set<String> names = new LinkedHashSet<>();
        for (GameEntity e : entities) {
            if (e.modName != null && !e.modName.isEmpty()) names.add(e.modName);
        }
        return names;
    }

    public static List<GameEntity> getModBuildings(String modName) {
        List<GameEntity> list = new ArrayList<>();
        for (GameEntity e : entities) {
            if ("建筑".equals(e.type) && modName.equals(e.modName)) list.add(e);
        }
        return list;
    }

    public static List<GameEntity> getModUnits(String modName) {
        List<GameEntity> list = new ArrayList<>();
        for (GameEntity e : entities) {
            if ("单位".equals(e.type) && modName.equals(e.modName)) list.add(e);
        }
        return list;
    }
}
