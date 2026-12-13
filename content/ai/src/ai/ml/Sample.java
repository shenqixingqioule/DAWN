package ai.ml;

import java.util.Objects;

/** 一条训练样本：文本 + 意图标签。 */
public final class Sample {

    public final String text;
    public final String label;

    public Sample(String text, String label) {
        this.text = text == null ? "" : text;
        this.label = label == null ? "" : label;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Sample other)) return false;
        return text.equals(other.text) && label.equals(other.label);
    }

    @Override
    public int hashCode() {
        return Objects.hash(text, label);
    }
}
