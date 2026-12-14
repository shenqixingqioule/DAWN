package ai.ml;

import ai.assistant.nlp.Intent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 把采集到的人际交互记录与自举语料合成训练集。 */
public final class DatasetBuilder {

    private DatasetBuilder() {}

    public static List<Sample> build(List<DataRecord> records, boolean includeSeed) {
        return build(records, includeSeed, null);
    }

    public static List<Sample> build(List<DataRecord> records, boolean includeSeed, List<Sample> extra) {
        Map<String, Sample> uniq = new LinkedHashMap<>();
        if (includeSeed) {
            for (Sample s : SeedCorpus.samples()) put(uniq, s);
        }
        if (extra != null) {
            for (Sample s : extra) {
                if (s != null && validLabel(s.label)) put(uniq, s);
            }
        }
        if (records != null) {
            for (DataRecord r : records) {
                if (r == null || !"interaction".equals(r.kind)) continue;
                if (!validLabel(r.label)) continue;
                if (r.text == null || r.text.trim().length() < 2) continue;
                put(uniq, new Sample(r.text, r.label));
            }
        }
        return new ArrayList<>(uniq.values());
    }

    private static void put(Map<String, Sample> uniq, Sample s) {
        uniq.putIfAbsent(s.label + '\u0001' + s.text, s);
    }

    public static boolean validLabel(String label) {
        if (label == null || label.isEmpty()) return false;
        try {
            Intent.valueOf(label);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
