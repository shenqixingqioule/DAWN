/*
 * Decompiled with CFR 0.152.
 */
package ai.assistant.nlp;

import ai.assistant.nlp.I18n;

public final class LanguageDetector {
    private LanguageDetector() {
    }

    public static I18n.Lang detect(String string) {
        if (string == null || string.isEmpty()) {
            return I18n.getLang();
        }
        int n = 0;
        int n2 = 0;
        for (int i = 0; i < string.length(); ++i) {
            char c = string.charAt(i);
            if (c >= '\u4e00' && c <= '\u9fff') {
                ++n;
            }
            if (!Character.isLetter(c)) continue;
            ++n2;
        }
        if (n2 == 0) {
            return I18n.getLang();
        }
        return (float)n * 1.0f / (float)n2 >= 0.3f ? I18n.Lang.ZH : I18n.Lang.EN;
    }
}

