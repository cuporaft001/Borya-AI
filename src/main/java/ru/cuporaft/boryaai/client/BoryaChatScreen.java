package ru.cuporaft.boryaai.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import ru.cuporaft.boryaai.ai.DeepSeekClient;
import ru.cuporaft.boryaai.ai.PersonalityPrompt;
import ru.cuporaft.boryaai.config.BoryaAiConfig;
import ru.cuporaft.boryaai.game.GameContext;
import ru.cuporaft.boryaai.memory.ConversationHistory;
import ru.cuporaft.boryaai.network.BoryaReplyPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionException;

public final class BoryaChatScreen extends Screen {
    private static final int PANEL_TOP = 58;
    private static final int INPUT_HEIGHT = 20;

    private BoryaAiConfig config;
    private ConversationHistory history;
    private TextFieldWidget input;
    private ButtonWidget sendButton;
    private boolean waiting;
    private String status = "";

    public BoryaChatScreen() {
        super(Text.literal("Разговор с Борей"));
    }

    @Override
    protected void init() {
        loadLocalData();

        int bottomY = this.height - 30;
        input = new TextFieldWidget(textRenderer, 12, bottomY, Math.max(100, this.width - 112), INPUT_HEIGHT,
                Text.literal("Напиши Боре..."));
        input.setMaxLength(1000);
        input.setPlaceholder(Text.literal("Напиши Боре..."));
        addDrawableChild(input);

        sendButton = ButtonWidget.builder(Text.literal("Отправить"), button -> sendMessage())
                .dimensions(this.width - 94, bottomY, 82, INPUT_HEIGHT)
                .build();
        addDrawableChild(sendButton);

        addDrawableChild(ButtonWidget.builder(Text.literal("Настройки API"), button ->
                        client.setScreen(new BoryaSettingsScreen(this)))
                .dimensions(this.width - 142, 30, 130, 20)
                .build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Забыть диалог"), button -> clearHistory())
                .dimensions(12, 30, 104, 20)
                .build());

        if (input != null) setInitialFocus(input);
        updateButtons();
    }

    private void loadLocalData() {
        try {
            config = BoryaAiConfig.load();
            history = ConversationHistory.load();
            status = config.hasApiKey()
                    ? "DeepSeek подключится при отправке сообщения."
                    : "Открой «Настройки API» и вставь ключ DeepSeek.";
        } catch (IOException exception) {
            config = new BoryaAiConfig();
            history = new ConversationHistory();
            status = "Ошибка чтения настроек: " + safeMessage(exception);
        }
    }

    private void clearHistory() {
        if (history == null) return;
        history.clear();
        try {
            history.save();
            status = "Локальная история разговора очищена.";
        } catch (IOException exception) {
            status = "Не удалось сохранить очистку памяти: " + safeMessage(exception);
        }
    }

    private void sendMessage() {
        if (waiting || input == null || history == null) return;
        String userText = input.getText().trim();
        if (userText.isEmpty()) return;

        try {
            config = BoryaAiConfig.load();
        } catch (IOException exception) {
            status = "Не удалось прочитать настройки API: " + safeMessage(exception);
            return;
        }
        if (!config.hasApiKey()) {
            status = "Нет API-ключа. Открой «Настройки API».";
            return;
        }

        java.util.UUID boryaUuid = GameContext.nearestBoryaUuid(client);
        if (boryaUuid == null) {
            status = "Подойди к Боре поближе (не дальше 8 блоков), чтобы начать разговор.";
            return;
        }

        String gameContext = GameContext.describe(client);
        String systemPrompt = PersonalityPrompt.build(gameContext);
        history.add("user", userText);
        List<ConversationHistory.Message> outgoing = history.last(config.historyMessages);
        waiting = true;
        status = "Боря думает...";
        input.setText("");
        updateButtons();

        DeepSeekClient.reply(config, systemPrompt, outgoing).whenComplete((answer, throwable) ->
                MinecraftClient.getInstance().execute(() -> {
                    waiting = false;
                    if (throwable != null) {
                        history.removeLastUserMessage();
                        status = "Не удалось получить ответ: " + safeMessage(unwrap(throwable));
                    } else {
                        history.add("assistant", answer);
                        ClientPlayNetworking.send(new BoryaReplyPayload(boryaUuid.toString(), answer));
                        status = "Ответ отправлен настоящей Боре — посмотри на её речевой пузырь.";
                        try {
                            history.save();
                        } catch (IOException exception) {
                            status = "Ответ получен, но память не сохранилась: " + safeMessage(exception);
                        }
                    }
                    updateButtons();
                })
        );
    }

    private void updateButtons() {
        if (sendButton != null) {
            sendButton.active = !waiting && config != null && config.hasApiKey();
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 10, 0xFFFFFF);
        context.drawTextWithShadow(textRenderer, status, 12, 54, 0xB8C5D8);

        int panelBottom = height - 64;
        context.fill(10, PANEL_TOP, width - 10, panelBottom, 0xAA10141D);
        context.fill(10, PANEL_TOP, width - 10, PANEL_TOP + 1, 0xFF52657D);

        List<RenderedLine> lines = collectVisibleLines(Math.max(80, width - 38));
        int lineHeight = 11;
        int maxLines = Math.max(1, (panelBottom - PANEL_TOP - 14) / lineHeight);
        int start = Math.max(0, lines.size() - maxLines);
        int y = PANEL_TOP + 8;
        for (int i = start; i < lines.size(); i++) {
            RenderedLine line = lines.get(i);
            context.drawTextWithShadow(textRenderer, line.text(), 18, y, line.color());
            y += lineHeight;
        }

        super.render(context, mouseX, mouseY, delta);
    }

    private List<RenderedLine> collectVisibleLines(int maxWidth) {
        List<RenderedLine> result = new ArrayList<>();
        if (history != null) {
            for (ConversationHistory.Message message : history.all()) {
                String prefix = "user".equals(message.role()) ? "Ты: " : "Боря: ";
                int color = "user".equals(message.role()) ? 0xFFE0C98C : 0xFFD8E7F5;
                List<String> wrapped = wrap(prefix + message.content(), maxWidth);
                for (String line : wrapped) result.add(new RenderedLine(line, color));
            }
        }
        if (waiting) result.add(new RenderedLine("Боря подбирает слова...", 0xFFB8C5D8));
        if (result.isEmpty()) {
            result.add(new RenderedLine("Нажми O, чтобы поговорить с Борей. Здесь будет храниться ваш диалог.", 0xFFB8C5D8));
            result.add(new RenderedLine("Его характер задан отдельно от модели — DeepSeek не должен менять его личность.", 0xFFB8C5D8));
        }
        return result;
    }

    private List<String> wrap(String value, int maxWidth) {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : value.replace('\n', ' ').split("\\s+")) {
            if (word.isBlank()) continue;
            String candidate = current.isEmpty() ? word : current + " " + word;
            if (!current.isEmpty() && textRenderer.getWidth(candidate) > maxWidth) {
                lines.add(current.toString());
                current.setLength(0);
                current.append(word);
            } else {
                if (!current.isEmpty()) current.append(' ');
                current.append(word);
            }
        }
        if (!current.isEmpty()) lines.add(current.toString());
        return lines;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            sendMessage();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private static Throwable unwrap(Throwable throwable) {
        Throwable current = throwable;
        while ((current instanceof CompletionException || current.getCause() != null) && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private static String safeMessage(Throwable throwable) {
        String message = throwable.getMessage();
        if (message == null || message.isBlank()) return throwable.getClass().getSimpleName();
        return message.length() > 220 ? message.substring(0, 217) + "…" : message;
    }

    private record RenderedLine(String text, int color) {}
}
