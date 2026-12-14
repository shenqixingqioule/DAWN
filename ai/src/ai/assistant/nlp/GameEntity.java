/*
 * Decompiled with CFR 0.152.
 */
package ai.assistant.nlp;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class GameEntity {
    public String id;
    public String name;
    public String type;
    public String modName;
    public Map<String, String> stats = new HashMap<String, String>();
    public List<String> inputs = new ArrayList<String>();
    public List<String> usedIn = new ArrayList<String>();
    public String description = "";
    public Map<String, Integer> buildCosts = new LinkedHashMap<String, Integer>();

    public GameEntity(String string, String string2, String string3) {
        this.id = string;
        this.name = string2;
        this.type = string3;
    }

    public void addStat(String string, String string2) {
        this.stats.put(string, string2);
    }

    public void addUsage(String string) {
        if (!this.usedIn.contains(string)) {
            this.usedIn.add(string);
        }
    }
}

