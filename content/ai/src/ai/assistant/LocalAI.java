package ai.assistant;

import ai.assistant.nlp.ConversationContext;
import ai.assistant.nlp.EntityDatabase;
import ai.assistant.nlp.GameEntity;
import ai.assistant.nlp.I18n;
import ai.assistant.nlp.KnowledgeBase;
import ai.assistant.nlp.LanguageDetector;
import ai.assistant.nlp.ResponseEngine;
import ai.assistant.nlp.SynonymDictionary;
import ai.ml.AiPipeline;
import mindustry.Vars;

public class LocalAI {
    public static GameEntity lastEntity = null;
    public static boolean initialized = false;

    public static String ask(String input) {
        // AI 运行时（采集 / 训练 / 推理服务）随首次调用自动就绪
        AiPipeline.ensureStarted();

        if (input != null && !input.isEmpty()) {
            I18n.setLang(LanguageDetector.detect(input));
        }
        if (!Vars.state.isGame()) {
            return I18n.t("reply.notInGame");
        }
        if (!initialized) {
            try {
                EntityDatabase.load();
                SynonymDictionary.build();
                KnowledgeBase.build();
            } catch (Exception e) {
                arc.util.Log.err("[破晓] AI 初始化失败", e);
            }
            initialized = true;
        }
        try {
            String reply = ResponseEngine.process(input);
            GameEntity entity = ConversationContext.getLastEntity();
            // 标签为空表示规则不够可信，只入库做样本池，不参与训练
            AiPipeline.observeInteraction(input, reply,
                    ConversationContext.getLearnLabel(),
                    entity == null ? "" : entity.id);
            return reply;
        } catch (Exception e) {
            arc.util.Log.err("[破晓] AI 处理异常", e);
            return I18n.t("reply.exception");
        }
    }

    public static void clearContext() {
        lastEntity = null;
        ConversationContext.reset();
    }
}
