package ru.cuporaft.boryaai.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import ru.cuporaft.boryaai.ai.DeepSeekClient;
import ru.cuporaft.boryaai.config.BoryaAiConfig;
import ru.cuporaft.boryaai.memory.ConversationHistory;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletionException;

/**
 * Local DeepSeek settings screen.
 *
 * In singleplayer, the integrated server shares this game's config directory, so the
 * server-side McFriend Llm mixin can read the key. A remote dedicated server has its
 * own config directory and must be configured on the server as well.
 */
public final class BoryaSettingsScreen extends Screen {
    private final Screen parent;

    private BoryaAiConfig config;
    private TextFieldWidget apiKeyField;
    private TextFieldWidget modelField;
    private ButtonWidget revealButton;
    private ButtonWidget nativeMindButton;
    private ButtonWidget saveButton;
    private ButtonWidget testButton;

    private boolean revealApiKey;
    private boolean testing;
    private String status = "";

    public BoryaSettingsScreen(Screen parent) {
        super(Text.literal("Настройки ИИ Бори"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        loadConfig();

        int contentWidth = Math.min(350, this.width - 24);
        int left = (this.width - contentWidth) / 2;

        int apiWidth = contentWidth - 68;
        apiKeyField = new TextFieldWidget(
                textRenderer, left, 73, apiWidth, 20, Text.literal("API-ключ DeepSeek")
        );
        apiKeyField.setMaxLength(512);
        apiKeyField.setPlaceholder(Text.literal("Вставь API-ключ DeepSeek"));
        apiKeyField.setText(config.apiKey == null ? "" : config.apiKey);
        applyApiKeyMask();
        addDrawableChild(apiKeyField);

        revealButton = ButtonWidget.builder(Text.literal("Показать"), button -> {
            revealApiKey = !revealApiKey;
            applyApiKeyMask();
            revealButton.setMessage(Text.literal(revealApiKey ? "Скрыть" : "Показать"));
        }).dimensions(left + apiWidth + 6, 73, 62, 20).build();
        addDrawableChild(revealButton);

        modelField = new TextFieldWidget(
                textRenderer, left, 120, contentWidth, 20, Text.literal("Модель DeepSeek")
        );
        modelField.setMaxLength(96);
        modelField.setPlaceholder(Text.literal("deepseek-flash"));
        modelField.setText(config.model == null ? "deepseek-flash" : config.model);
        addDrawableChild(modelField);

        nativeMindButton = ButtonWidget.builder(nativeMindLabel(), button -> {
            config.interceptNativeMind = !config.interceptNativeMind;
            nativeMindButton.setMessage(nativeMindLabel());
        }).dimensions(left, 151, contentWidth, 20).build();
        addDrawableChild(nativeMindButton);

        testButton = ButtonWidget.builder(Text.literal("Проверить API"), button -> testConnection())
                .dimensions(left, this.height - 29, 105, 20).build();
        addDrawableChild(testButton);

        saveButton = ButtonWidget.builder(Text.literal("Сохранить"), button -> saveConfig())
                .dimensions(left + 111, this.height - 29, 105, 20).build();
        addDrawableChild(saveButton);

        addDrawableChild(ButtonWidget.builder(Text.literal("Назад"), button -> close())
                .dimensions(left + 222, this.height - 29, Math.max(62, contentWidth - 222), 20).build());

        setInitialFocus(apiKeyField);
        updateButtons();
    }

    private void loadConfig() {
        try {
            config = BoryaAiConfig.load();
            status = config.hasApiKey()
                    ? "Ключ сохранён. DeepSeek готов к подключению."
                    : "Вставь API-ключ, затем нажми «Сохранить».";
        } catch (IOException exception) {
            config = new BoryaAiConfig();
            status = "Не удалось прочитать настройки: " + safeMessage(exception);
        }
    }

    private void applyApiKeyMask() {
        if (apiKeyField == null) return;
        apiKeyField.setRenderTextProvider((value, firstCharacterIndex) -> {
            String shown = revealApiKey ? value : "•".repeat(value.length());
            return Text.literal(shown).asOrderedText();
        });
        if (revealButton != null) {
            revealButton.setMessage(Text.literal(revealApiKey ? "Скрыть" : "Показать"));
        }
    }

    private Text nativeMindLabel() {
        return Text.literal(config.interceptNativeMind
                ? "ИИ в реакциях Бори: ВКЛ"
                : "ИИ в реакциях Бори: ВЫКЛ");
    }

    private BoryaAiConfig draftConfig() {
        BoryaAiConfig draft = new BoryaAiConfig();
        draft.apiKey = apiKeyField.getText().trim();
        draft.endpoint = config.endpoint;
        draft.model = modelField.getText().trim().isEmpty()
                ? "deepseek-flash" : modelField.getText().trim();
        draft.temperature = config.temperature;
        draft.maxTokens = config.maxTokens;
        draft.historyMessages = config.historyMessages;
        draft.requestTimeoutSeconds = config.requestTimeoutSeconds;
        draft.interceptNativeMind = config.interceptNativeMind;
        return draft;
    }

    private void saveConfig() {
        BoryaAiConfig draft = draftConfig();
        if (draft.model.isBlank()) {
            status = "Укажи название модели DeepSeek.";
            return;
        }
        try {
            draft.save();
            config = draft;
            status = draft.hasApiKey()
                    ? "Сохранено. DeepSeek будет использоваться в следующих реакциях Бори."
                    : "Ключ очищен. Без ключа Боря вернётся к исходному провайдеру McFriend.";
        } catch (IOException exception) {
            status = "Не удалось сохранить настройки: " + safeMessage(exception);
        }
        updateButtons();
    }

    private void testConnection() {
        BoryaAiConfig draft = draftConfig();
        if (!draft.hasApiKey()) {
            status = "Сначала вставь API-ключ.";
            return;
        }
        if (testing) return;

        testing = true;
        status = "Проверяю подключение к DeepSeek…";
        updateButtons();

        DeepSeekClient.reply(
                draft,
                "Ты проверяешь соединение. Ответь ровно одним словом: OK.",
                List.of(new ConversationHistory.Message("user", "Проверка соединения. Ответь: OK."))
        ).whenComplete((answer, throwable) -> MinecraftClient.getInstance().execute(() -> {
            testing = false;
            if (throwable == null) {
                status = "Подключение работает. Ответ модели: " + shorten(answer, 50);
            } else {
                status = "Ошибка API: " + safeMessage(unwrap(throwable));
            }
            updateButtons();
        }));
    }

    private void updateButtons() {
        if (saveButton != null) saveButton.active = !testing;
        if (testButton != null) testButton.active = !testing && apiKeyField != null
                && !apiKeyField.getText().isBlank();
        if (nativeMindButton != null) nativeMindButton.active = !testing;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 18, 0xFFFFFF);

        int contentWidth = Math.min(350, this.width - 24);
        int left = (this.width - contentWidth) / 2;

        context.drawTextWithShadow(textRenderer, "API-ключ DeepSeek", left, 60, 0xE0E0E0);
        context.drawTextWithShadow(textRenderer, "Модель (например, deepseek-flash или deepseek-v4-pro)", left, 107, 0xE0E0E0);
        context.drawTextWithShadow(textRenderer, "Адрес: https://api.deepseek.com/chat/completions", left, 179, 0xAAB8C8);
        context.drawTextWithShadow(textRenderer, status, left, 193, 0xF0D38A);
        context.drawTextWithShadow(textRenderer, "Ключ хранится локально в config/borya-ai.json.", left, 205, 0x9AA8B8);

        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public void close() {
        if (client != null) client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private static Throwable unwrap(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null
                && (current instanceof CompletionException || current.getCause() != null)) {
            current = current.getCause();
        }
        return current;
    }

    private static String safeMessage(Throwable throwable) {
        String message = throwable.getMessage();
        if (message == null || message.isBlank()) return throwable.getClass().getSimpleName();
        return shorten(message, 150);
    }

    private static String shorten(String value, int maxLength) {
        if (value == null) return "";
        return value.length() > maxLength ? value.substring(0, maxLength - 1) + "…" : value;
    }
}
