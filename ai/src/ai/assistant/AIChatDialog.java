package ai.assistant;

import ai.assistant.nlp.Intent;
import ai.ml.AiPipeline;
import arc.Core;
import arc.input.KeyCode;
import arc.scene.ui.Label;
import arc.scene.ui.ScrollPane;
import arc.scene.ui.TextField;
import arc.scene.ui.layout.Table;
import arc.util.Timer;
import mindustry.ui.dialogs.BaseDialog;

public class AIChatDialog extends BaseDialog {

    private final Table messagesTable = new Table();
    private final TextField inputField = new TextField("");
    private final Label statusLabel = new Label("");
    private final ScrollPane scrollPane;
    private String lastQuery = "";

    public AIChatDialog(String initialMessage) {
        super("AI 助手");
        addCloseButton();

        scrollPane = new ScrollPane(messagesTable);
        scrollPane.setScrollingDisabled(true, false);
        cont.add(scrollPane).grow().row();

        statusLabel.setText(AiPipeline.status());
        cont.add(statusLabel).left().pad(4).row();

        Table inputTable = new Table();
        inputTable.add(inputField).growX().padRight(8);
        inputTable.button("发送", this::sendMessage);
        inputTable.button("纠错", this::showCorrection).padLeft(8);
        inputTable.button("状态", this::showStatus).padLeft(8);
        inputTable.button("清理", this::confirmCleanup).padLeft(8);
        cont.add(inputTable).growX().pad(8).row();

        inputField.keyDown(KeyCode.enter, this::sendMessage);

        if (initialMessage != null && !initialMessage.isBlank()) {
            inputField.setText(initialMessage);
            Core.app.post(this::sendMessage);
        }
    }

    private void sendMessage() {
        String text = inputField.getText();
        if (text == null || text.isBlank()) return;

        inputField.setText("");
        Core.scene.setKeyboardFocus(inputField);

        lastQuery = text;
        appendMessage("您", text);
        statusLabel.setText("AI 分析数据中...");

        // 游戏状态只能在主线程读取，Timer 回调里再 post 回主循环
        Timer.schedule(() -> Core.app.post(() -> {
            String reply = LocalAI.ask(text);
            appendMessage("AI", reply);
            statusLabel.setText(AiPipeline.status());
        }), 0.3f);
    }

    private void showCorrection() {
        if (lastQuery == null || lastQuery.isBlank()) {
            appendMessage("系统", "先问一个问题，再点纠错。");
            return;
        }
        BaseDialog dialog = new BaseDialog("纠正意图");
        dialog.addCloseButton();
        dialog.cont.add("问题：" + lastQuery + "\n选择它真正对应的意图，样本会进入训练集。")
                .left().wrap().growX().pad(10f).row();

        Table grid = new Table();
        int column = 0;
        for (Intent intent : Intent.values()) {
            grid.button(intent.name(), () -> {
                dialog.hide();
                AiPipeline.recordCorrection(lastQuery, intent.name());
                appendMessage("系统", "已记录纠错：" + lastQuery + " → " + intent.name());
            }).size(150f, 44f).pad(4f);
            if (++column % 3 == 0) grid.row();
        }
        dialog.cont.add(new ScrollPane(grid)).grow().pad(8f).row();
        dialog.show();
    }

    private void showStatus() {
        BaseDialog dialog = new BaseDialog("AI 运行状态");
        dialog.addCloseButton();
        dialog.cont.add(AiPipeline.detail()).left().wrap().grow().pad(10f).row();
        dialog.show();
    }

    private void confirmCleanup() {
        BaseDialog dialog = new BaseDialog("清理运行数据");
        dialog.addCloseButton();
        dialog.cont.add("将删除以下存储目录中的采集数据与训练产物：\n"
                        + AiPipeline.storageInfo()
                        + "\n\n随模组预置的模型会保留，AI 功能不受影响。")
                .left().wrap().growX().pad(10f).row();
        dialog.cont.table(t -> {
            t.button("取消", dialog::hide).size(120f, 50f).padRight(10f);
            t.button("确认清理", () -> {
                dialog.hide();
                appendMessage("系统", AiPipeline.cleanupData());
            }).size(120f, 50f);
        }).pad(10f).row();
        dialog.show();
    }

    private void appendMessage(String speaker, String content) {
        messagesTable.add("[" + speaker + "] " + content)
                .left().wrap().growX().pad(4).row();
        messagesTable.pack();
        Core.app.post(() -> scrollPane.setScrollY(scrollPane.getMaxY()));
    }
}
