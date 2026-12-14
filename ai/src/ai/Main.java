package ai;

import arc.Core;
import arc.Events;
import arc.util.Log;
import mindustry.Vars;
import mindustry.game.EventType.ClientLoadEvent;
import mindustry.game.EventType.ResetEvent;
import mindustry.game.EventType.WorldLoadEvent;
import mindustry.mod.Mod;
import mindustry.type.UnitType;
import ai.types.GuerrillaGroundAI;
import ai.assistant.AIChatDialog;
import ai.ml.AiPipeline;

public class Main extends Mod {

    private boolean welcomed = false;

    @Override
    public void init() {
        // 启动 AI 数据采集 / 训练 / 推理服务（幂等）
        AiPipeline.install();

        for (UnitType unit : Vars.content.units()) {
            if (unit.name.equals("冲击") || unit.name.equals("进阶")) {
                unit.aiController = GuerrillaGroundAI::new;
                Log.info("已绑定自定义 AI: " + unit.name);
            }
        }

        Events.on(ClientLoadEvent.class, e -> {
            Log.info("[破晓] 客户端加载完成，初始化本地 AI 助手...");

            Vars.ui.hudGroup.fill(t -> {
                t.name = "dawn-ai-hud";
                t.bottom().left().margin(10f);

                t.table(btnTable -> {
                    btnTable.button("AI 助手", () -> new AIChatDialog("").show())
                            .size(100f, 50f)
                            .tooltip("打开战术 AI 助手");
                    btnTable.visible = false;
                    btnTable.name = "dawn-ai-button";
                });
            });

            if (!Vars.headless && !welcomed) {
                welcomed = true;
                Core.app.post(() -> Core.app.post(() -> {
                    try {
                        new WelcomeDialog().show();
                    } catch (Exception ex) {
                        Log.err("[破晓] 显示欢迎弹窗失败", ex);
                    }
                }));
            }
        });

        Events.on(WorldLoadEvent.class, e -> {
            if (Vars.headless) return;
            var el = Vars.ui.hudGroup.find("dawn-ai-button");
            if (el != null) el.visible = true;
        });

        Events.on(ResetEvent.class, e -> {
            if (Vars.headless) return;
            var el = Vars.ui.hudGroup.find("dawn-ai-button");
            if (el != null) el.visible = false;
        });
    }
}
