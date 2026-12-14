/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  arc.struct.ObjectMap
 *  arc.struct.Seq
 *  mindustry.Vars
 *  mindustry.type.Item
 *  mindustry.type.ItemStack
 *  mindustry.world.Block
 *  mindustry.world.blocks.production.GenericCrafter
 *  mindustry.world.blocks.units.UnitFactory
 *  mindustry.world.blocks.units.UnitFactory$UnitPlan
 *  mindustry.world.consumers.Consume
 *  mindustry.world.consumers.ConsumeItems
 */
package ai.assistant.nlp;

import arc.struct.ObjectMap;
import arc.struct.Seq;
import mindustry.Vars;
import mindustry.type.Item;
import mindustry.type.ItemStack;
import mindustry.world.Block;
import mindustry.world.blocks.production.GenericCrafter;
import mindustry.world.blocks.units.UnitFactory;
import mindustry.world.consumers.Consume;
import mindustry.world.consumers.ConsumeItems;

public class KnowledgeBase {
    public static final ObjectMap<Item, Seq<String>> itemUsages = new ObjectMap();
    public static final ObjectMap<Item, Seq<String>> itemRecipes = new ObjectMap();

    public static void build() {
        itemUsages.clear();
        itemRecipes.clear();
        for (Block block : Vars.content.blocks()) {
            GenericCrafter genericCrafter;
            if (block.requirements != null) {
                for (ItemStack stack : block.requirements) {
                    if (stack.item == null) continue;
                    itemUsages.get(stack.item, Seq::new).add("[建筑] " + block.localizedName + " (建造消耗 " + stack.amount + ")");
                }
            }
            if (block instanceof GenericCrafter) {
                genericCrafter = (GenericCrafter)block;
                ItemStack itemStack = null;
                if (genericCrafter.outputItem != null) {
                    itemStack = genericCrafter.outputItem;
                } else if (genericCrafter.outputItems != null && genericCrafter.outputItems.length > 0) {
                    itemStack = genericCrafter.outputItems[0];
                }
                if (itemStack != null && itemStack.item != null) {
                    Seq<ItemStack> seq;
                    StringBuilder stringBuilder = new StringBuilder();
                    stringBuilder.append("[\u5408\u6210] ").append(genericCrafter.localizedName);
                    seq = new Seq<>();
                    if (genericCrafter.consumers != null) {
                        for (Consume consume : genericCrafter.consumers) {
                            if (!(consume instanceof ConsumeItems)) continue;
                            ConsumeItems consumeItems = (ConsumeItems)consume;
                            for (ItemStack itemStack2 : consumeItems.items) {
                                seq.add(itemStack2);
                            }
                        }
                    }
                    if (seq.size > 0) {
                        stringBuilder.append(" (\u9700\u6c42: ");
                        for (ItemStack itemStack3 : seq) {
                            stringBuilder.append(itemStack3.item.localizedName).append("x").append(itemStack3.amount).append(" ");
                        }
                        stringBuilder.append(")");
                    }
                    itemRecipes.get(itemStack.item, Seq::new).add(stringBuilder.toString());
                    for (ItemStack itemStack4 : seq) {
                        itemUsages.get(itemStack4.item, Seq::new).add("[\u6750\u6599] \u7528\u4e8e\u5408\u6210 " + itemStack.item.localizedName);
                    }
                }
            }
            if (!(block instanceof UnitFactory)) continue;
            UnitFactory factory = (UnitFactory)block;
            if (factory.plans == null) continue;
            for (UnitFactory.UnitPlan unitPlan : factory.plans) {
                if (unitPlan.requirements == null) continue;
                for (ItemStack stack : unitPlan.requirements) {
                    if (stack.item == null) continue;
                    itemUsages.get(stack.item, Seq::new).add("[\u5355\u4f4d] " + unitPlan.unit.localizedName + " (\u5efa\u9020\u6d88\u8017 " + stack.amount + ")");
                }
            }
        }
    }
}

