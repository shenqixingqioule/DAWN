/*
 * Decompiled with CFR 0.152.
 */
package ai.assistant.nlp;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class AnswerComposer {
    private final List<String> sections = new ArrayList<String>();
    private final List<String> warnings = new ArrayList<String>();

    public AnswerComposer header(String string) {
        this.sections.add(string);
        return this;
    }

    public AnswerComposer line(String string) {
        if (string != null) {
            this.sections.add(string);
        }
        return this;
    }

    public AnswerComposer warn(String string) {
        this.warnings.add(string);
        return this;
    }

    public String build() {
        String string;
        StringBuilder stringBuilder = new StringBuilder();
        Iterator<String> iterator = this.sections.iterator();
        while (iterator.hasNext()) {
            string = iterator.next();
            stringBuilder.append(string);
            if (string.endsWith("\n")) continue;
            stringBuilder.append("\n");
        }
        if (!this.warnings.isEmpty()) {
            if (stringBuilder.length() > 0) {
                stringBuilder.append("\n");
            }
            iterator = this.warnings.iterator();
            while (iterator.hasNext()) {
                string = iterator.next();
                stringBuilder.append("\u26a0 ").append(string).append("\n");
            }
        }
        String result = stringBuilder.toString().trim();
        return result.isEmpty() ? "\uff08\u65e0\u8f93\u51fa\uff09" : result;
    }
}

