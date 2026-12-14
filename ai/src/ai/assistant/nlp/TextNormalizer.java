/*
 * Decompiled with CFR 0.152.
 */
package ai.assistant.nlp;

public final class TextNormalizer {
    private TextNormalizer() {
    }

    public static String normalize(String string) {
        if (string == null) {
            return "";
        }
        StringBuilder stringBuilder = new StringBuilder(string.length());
        for (int i = 0; i < string.length(); ++i) {
            char c = string.charAt(i);
            if (c >= '\uff01' && c <= '\uff5e') {
                c = (char)(c - 65248);
            } else if (c == '\u3000') {
                c = ' ';
            }
            stringBuilder.append(c);
        }
        String string2 = stringBuilder.toString().toLowerCase();
        string2 = string2.replaceAll("[\uff0c\u3002\uff01\uff1f\u3001\uff1b\uff1a\"'`\uff08\uff09\u3010\u3011\u300a\u300b\u300c\u300d]", " ");
        string2 = string2.replaceAll("[ \\t]+", " ").trim();
        return string2;
    }
}

