/*
 * Decompiled with CFR 0.152.
 */
package ai.assistant.nlp;

import ai.assistant.nlp.FuzzyMatcher;
import ai.assistant.nlp.Intent;
import java.util.ArrayList;
import java.util.List;

public final class IntentRecognizer {
    private IntentRecognizer() {
    }

    public static List<Scored> rank(String string, boolean bl) {
        String string2 = string.toLowerCase();
        ArrayList<Scored> arrayList = new ArrayList<Scored>();
        for (Intent intent : Intent.values()) {
            if (intent == Intent.UNKNOWN) continue;
            float f = 0.0f;
            String string3 = null;
            for (String string4 : intent.keywords) {
                float f2 = 0.0f;
                if (string2.contains(string4)) {
                    f2 = 1.0f + (float)string4.length() * 0.5f;
                } else if (string4.length() >= 3 && FuzzyMatcher.fuzzyContains(string2, string4)) {
                    f2 = 0.5f + (float)string4.length() * 0.2f;
                }
                if (!(f2 > f)) continue;
                f = f2;
                string3 = string4;
            }
            if (f <= 0.0f) continue;
            float f3 = f * intent.weight;
            if (bl) {
                if (intent == Intent.RECIPE || intent == Intent.USAGE || intent == Intent.INFO) {
                    f3 *= 1.1f;
                }
                if (intent == Intent.GREETING || intent == Intent.HELP) {
                    f3 *= 0.7f;
                }
            } else if (intent == Intent.RECIPE || intent == Intent.USAGE || intent == Intent.INFO) {
                f3 *= 0.6f;
            }
            arrayList.add(new Scored(intent, f3, string3));
        }
        arrayList.sort((scored, scored2) -> Float.compare(scored2.score, scored.score));
        return arrayList;
    }

    public static Intent top(List<Scored> list) {
        return list.isEmpty() ? Intent.UNKNOWN : list.get((int)0).intent;
    }

    public static boolean confident(List<Scored> list) {
        if (list.isEmpty()) {
            return false;
        }
        if (list.size() == 1) {
            return true;
        }
        return list.get((int)0).score >= list.get((int)1).score * 1.25f;
    }

    public static class Scored {
        public final Intent intent;
        public final float score;
        public final String hit;

        public Scored(Intent intent, float f, String string) {
            this.intent = intent;
            this.score = f;
            this.hit = string;
        }

        public String toString() {
            return String.valueOf((Object)this.intent) + "(" + this.score + "\u2190" + this.hit + ")";
        }
    }
}

