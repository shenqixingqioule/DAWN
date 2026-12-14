/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  mindustry.Vars
 *  mindustry.gen.Groups
 *  mindustry.type.Item
 *  mindustry.type.UnitType
 *  mindustry.world.blocks.storage.CoreBlock$CoreBuild
 */
package ai.assistant.nlp;

import ai.assistant.nlp.I18n;
import java.util.HashMap;
import java.util.Map;
import mindustry.Vars;
import mindustry.gen.Groups;
import mindustry.type.Item;
import mindustry.type.UnitType;
import mindustry.world.blocks.storage.CoreBlock;

public final class Reasoner {
    private Reasoner() {
    }

    public static String stockGap(Item item, int n) {
        CoreBlock.CoreBuild coreBuild = Vars.player.team().core();
        if (coreBuild == null) {
            return I18n.t("resource.noCore", new Object[0]);
        }
        int n2 = coreBuild.items.get(item);
        int n3 = n - n2;
        if (n3 <= 0) {
            return I18n.t("resource.gap.ok", item.localizedName, n, n2, -n3);
        }
        return I18n.t("resource.gap.short", item.localizedName, n3, n, n2);
    }

    public static String threatReport() {
        StringBuilder stringBuilder = new StringBuilder();
        int n2 = Vars.state.wave;
        int n3 = Groups.unit.count(unit -> unit.team != Vars.player.team() && unit.isValid());
        stringBuilder.append(I18n.t("threat.summary", n2, n3)).append("\n");
        HashMap<UnitType, Integer> hashMap = new HashMap<UnitType, Integer>();
        Groups.unit.each(unit -> {
            if (unit.team != Vars.player.team() && unit.isValid()) {
                hashMap.merge(unit.type, 1, Integer::sum);
            }
        });
        if (!hashMap.isEmpty()) {
            stringBuilder.append(I18n.t("threat.composition", new Object[0]));
            hashMap.forEach((unitType, n) -> stringBuilder.append(unitType.localizedName).append("\u00d7").append(n).append(" "));
            stringBuilder.append("\n");
        }
        float f = 0.0f;
        boolean bl = false;
        boolean bl2 = false;
        for (Map.Entry entry : hashMap.entrySet()) {
            UnitType unitType2 = (UnitType)entry.getKey();
            int n4 = (Integer)entry.getValue();
            f += (float)n4 * (unitType2.health / 100.0f + unitType2.armor * 2.0f);
            if (unitType2.flying) {
                bl = true;
            }
            if (!(unitType2.armor >= 5.0f)) continue;
            bl2 = true;
        }
        String string = f > 800.0f ? I18n.t("threat.level.extreme", new Object[0]) : (f > 300.0f ? I18n.t("threat.level.high", new Object[0]) : (f > 100.0f ? I18n.t("threat.level.med", new Object[0]) : I18n.t("threat.level.low", new Object[0])));
        stringBuilder.append(I18n.t("threat.level", string));
        if (bl) {
            stringBuilder.append("\n").append(I18n.t("threat.flying", new Object[0]));
        }
        if (bl2) {
            stringBuilder.append("\n").append(I18n.t("threat.armored", new Object[0]));
        }
        return stringBuilder.toString();
    }

    public static String recommendDefense() {
        StringBuilder stringBuilder = new StringBuilder();
        int n = Vars.state.wave;
        boolean bl = Groups.unit.contains(unit -> unit.team != Vars.player.team() && unit.isFlying());
        stringBuilder.append(I18n.t("defense.title", new Object[0])).append("\n");
        if (n < 10) {
            stringBuilder.append(I18n.t("defense.early1", new Object[0])).append("\n");
            stringBuilder.append(I18n.t("defense.early2", new Object[0])).append("\n");
        } else if (n < 25) {
            stringBuilder.append(I18n.t("defense.mid1", new Object[0])).append("\n");
            stringBuilder.append(I18n.t("defense.mid2", new Object[0])).append("\n");
        } else {
            stringBuilder.append(I18n.t("defense.late1", new Object[0])).append("\n");
            stringBuilder.append(I18n.t("defense.late2", new Object[0])).append("\n");
        }
        if (bl) {
            stringBuilder.append(I18n.t("defense.flying", new Object[0])).append("\n");
        }
        return stringBuilder.toString();
    }

    public static String stockpileHealth() {
        CoreBlock.CoreBuild coreBuild = Vars.player.team().core();
        if (coreBuild == null) {
            return I18n.t("stock.noCore", new Object[0]);
        }
        StringBuilder stringBuilder = new StringBuilder(I18n.t("stock.title", new Object[0]));
        String[] stringArray = new String[]{"copper", "lead", "silicon", "graphite", "titanium", "plastanium"};
        int n = 0;
        for (String string : stringArray) {
            Item item2 = (Item)Vars.content.items().find(item -> item.name.equals(string));
            if (item2 == null) continue;
            int n2 = coreBuild.items.get(item2);
            int n3 = coreBuild.getMaximumAccepted(item2);
            if (n3 <= 0 || !((float)n2 < (float)n3 * 0.15f)) continue;
            if (n == 0) {
                stringBuilder.append("\n");
            }
            stringBuilder.append(I18n.t("stock.warn", item2.localizedName, n2, n3)).append("\n");
            ++n;
        }
        if (n == 0) {
            stringBuilder.append(I18n.t("stock.ok", new Object[0]));
        }
        return stringBuilder.toString();
    }
}

