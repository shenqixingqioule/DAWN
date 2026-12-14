/*
 * Decompiled with CFR 0.152.
 */
package ai.assistant.nlp;

public final class FuzzyMatcher {
    private FuzzyMatcher() {
    }

    public static int levenshtein(String string, String string2) {
        int n;
        if (string == null) {
            string = "";
        }
        if (string2 == null) {
            string2 = "";
        }
        int n2 = string.length();
        int n3 = string2.length();
        if (n2 == 0) {
            return n3;
        }
        if (n3 == 0) {
            return n2;
        }
        int[] nArray = new int[n3 + 1];
        int[] nArray2 = new int[n3 + 1];
        for (n = 0; n <= n3; ++n) {
            nArray[n] = n;
        }
        for (n = 1; n <= n2; ++n) {
            nArray2[0] = n;
            char c = string.charAt(n - 1);
            for (int i = 1; i <= n3; ++i) {
                int n4 = c == string2.charAt(i - 1) ? 0 : 1;
                nArray2[i] = Math.min(Math.min(nArray2[i - 1] + 1, nArray[i] + 1), nArray[i - 1] + n4);
            }
            int[] nArray3 = nArray;
            nArray = nArray2;
            nArray2 = nArray3;
        }
        return nArray[n3];
    }

    public static float similarity(String string, String string2) {
        if (string == null || string2 == null) {
            return 0.0f;
        }
        if (string.isEmpty() && string2.isEmpty()) {
            return 1.0f;
        }
        int n = Math.max(string.length(), string2.length());
        return 1.0f - (float)FuzzyMatcher.levenshtein(string, string2) / (float)n;
    }

    public static boolean fuzzyContains(String string, String string2) {
        if (string == null || string2 == null) {
            return false;
        }
        if (string2.isEmpty()) {
            return false;
        }
        if (string.contains(string2)) {
            return true;
        }
        int n = string2.length();
        if (n < 2) {
            return false;
        }
        int n2 = n <= 3 ? 1 : (n <= 6 ? 1 : 2);
        int n3 = 0;
        while (n3 + n <= string.length()) {
            if (FuzzyMatcher.levenshtein(string.substring(n3, n3 + n), string2) <= n2) {
                return true;
            }
            ++n3;
        }
        if (n - 1 >= 2) {
            n3 = 0;
            while (n3 + n - 1 <= string.length()) {
                if (FuzzyMatcher.levenshtein(string.substring(n3, n3 + n - 1), string2) <= n2) {
                    return true;
                }
                ++n3;
            }
        }
        return false;
    }
}

