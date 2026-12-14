package ai.ml;

import ai.assistant.nlp.Intent;
import ai.assistant.nlp.IntentRecognizer;

import java.util.ArrayList;
import java.util.List;

/**
 * 规则与模型的融合：规则分保留主体，模型概率作为先验修正，
 * 在规则无命中或证据很弱时补位。
 */
public final class ModelPrior {

    private ModelPrior() {}

    public static List<IntentRecognizer.Scored> blend(List<IntentRecognizer.Scored> ranked, String text) {
        IntentModel.Prediction p = InferenceService.predict(text);
        if (p == null || ranked == null) return ranked;

        Intent modelTop = Intent.UNKNOWN;
        float topProb = 0f;
        for (int i = 0; i < p.scores.length; i++) {
            if (p.scores[i] > topProb) {
                topProb = p.scores[i];
                modelTop = toIntent(p.labels[i]);
            }
        }

        List<IntentRecognizer.Scored> out = new ArrayList<>(ranked.size() + 1);
        boolean present = false;
        for (IntentRecognizer.Scored s : ranked) {
            float prior = p.probabilityOf(s.intent.name());
            out.add(new IntentRecognizer.Scored(s.intent, s.score * (0.8f + 0.7f * prior), s.hit));
            if (s.intent == modelTop) present = true;
        }

        if (!present && modelTop != Intent.UNKNOWN && topProb >= 0.5f) {
            out.add(new IntentRecognizer.Scored(modelTop, 2.4f * topProb, "model"));
        }

        if (modelTop == Intent.UNKNOWN && topProb >= 0.65f && !ranked.isEmpty()
                && ranked.get(0).score < 2.0f) {
            out.add(new IntentRecognizer.Scored(Intent.UNKNOWN,
                    ranked.get(0).score * 1.3f + 0.4f, "model"));
        }

        out.sort((a, b) -> Float.compare(b.score, a.score));
        return out;
    }

    private static Intent toIntent(String name) {
        try {
            return Intent.valueOf(name);
        } catch (IllegalArgumentException e) {
            return Intent.UNKNOWN;
        }
    }
}
