package net.donila.friend.client;

import net.donila.friend.mind.Settings;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Provider selector for cloud APIs and a local Ollama server. */
public final class BoryaAiSettingsScreen extends Screen {
    private static final String[] PROVIDERS = {"gemini", "groq", "openrouter", "ollama", "custom"};
    private final Screen parent;
    private EditBox endpoint;
    private EditBox model;
    private EditBox apiKey;
    private Button providerButton;
    private String provider;
    private boolean enabled;
    private boolean reactions;

    public BoryaAiSettingsScreen(Screen parent) {
        super(Component.literal("Настройки ИИ Бори"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        Settings settings = Settings.get();
        int left = this.width / 2 - 150;
        int width = 300;
        this.provider = settings.provider == null || "deepseek".equals(settings.provider) ? "gemini" : settings.provider;
        this.enabled = settings.enabled;
        this.reactions = settings.aiReactionsEnabled;

        this.providerButton = Button.builder(providerLabel(), button -> cycleProvider())
                .bounds(left, 48, width, 20).build();
        this.addRenderableWidget(this.providerButton);

        this.endpoint = new EditBox(this.font, left, 91, width, 20, Component.literal("Адрес API"));
        this.endpoint.setMaxLength(300);
        this.endpoint.setValue(settings.url == null || "deepseek".equals(settings.provider) ? presetUrl("gemini") : settings.url);
        this.addRenderableWidget(this.endpoint);

        this.model = new EditBox(this.font, left, 134, width, 20, Component.literal("Модель"));
        this.model.setMaxLength(120);
        this.model.setValue(settings.model == null || "deepseek".equals(settings.provider) ? presetModel("gemini") : settings.model);
        this.addRenderableWidget(this.model);

        this.apiKey = new EditBox(this.font, left, 177, width, 20, Component.literal("API-ключ"));
        this.apiKey.setMaxLength(500);
        this.apiKey.setValue(settings.apiKey == null ? "" : settings.apiKey);
        this.apiKey.setHint(Component.literal("Для Ollama оставь пустым"));
        this.addRenderableWidget(this.apiKey);

        this.addRenderableWidget(Button.builder(enabledLabel(), button -> {
            this.enabled = !this.enabled;
            button.setMessage(enabledLabel());
        }).bounds(left, 211, width, 20).build());

        this.addRenderableWidget(Button.builder(reactionsLabel(), button -> {
            this.reactions = !this.reactions;
            button.setMessage(reactionsLabel());
        }).bounds(left, 237, width, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("Сохранить"), button -> save())
                .bounds(left, 275, 145, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Назад"), button -> onClose())
                .bounds(left + 155, 275, 145, 20).build());
        this.setInitialFocus(this.apiKey);
    }

    private void cycleProvider() {
        int current = 0;
        for (int i = 0; i < PROVIDERS.length; i++) {
            if (PROVIDERS[i].equals(provider)) { current = i; break; }
        }
        provider = PROVIDERS[(current + 1) % PROVIDERS.length];
        if (!"custom".equals(provider)) {
            endpoint.setValue(presetUrl(provider));
            model.setValue(presetModel(provider));
        }
        providerButton.setMessage(providerLabel());
    }

    private Component providerLabel() {
        return Component.literal("Провайдер: " + switch (provider) {
            case "gemini" -> "Gemini";
            case "groq" -> "Groq";
            case "openrouter" -> "OpenRouter (free)";
            case "ollama" -> "Ollama (локально)";
            default -> "Свой endpoint";
        } + "  [нажми для смены]");
    }

    private static String presetUrl(String id) {
        return switch (id) {
            case "gemini" -> "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions";
            case "groq" -> "https://api.groq.com/openai/v1/chat/completions";
            case "openrouter" -> "https://openrouter.ai/api/v1/chat/completions";
            case "ollama" -> "http://127.0.0.1:11434/v1/chat/completions";
            default -> "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions";
        };
    }

    private static String presetModel(String id) {
        return switch (id) {
            case "gemini" -> "gemini-3.8-flash";
            case "groq" -> "llama-3.3-70b-versatile";
            case "openrouter" -> "openrouter/free";
            case "ollama" -> "qwen2.5:1.5b";
            default -> "gemini-3.8-flash";
        };
    }

    private Component enabledLabel() {
        return Component.literal("Использовать ИИ: " + (enabled ? "ВКЛ" : "ВЫКЛ"));
    }

    private Component reactionsLabel() {
        return Component.literal("Реакции на действия: " + (reactions ? "ВКЛ" : "ВЫКЛ"));
    }

    private void save() {
        Settings settings = Settings.get();
        settings.provider = provider;
        settings.url = endpoint.getValue().trim();
        settings.model = model.getValue().trim();
        settings.apiKey = apiKey.getValue().trim();
        settings.enabled = enabled;
        settings.aiReactionsEnabled = reactions;
        settings.save();
        if (this.minecraft != null && this.minecraft.player != null) {
            this.minecraft.player.displayClientMessage(
                    Component.literal("Настройки ИИ Бори сохранены в config/mcfriend.json"), false);
        }
        onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        this.renderBackground(graphics, mouseX, mouseY, delta);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 20, 0xFFFFFF);
        graphics.drawString(this.font, "Провайдер / сервис", this.width / 2 - 150, 36, 0xC8D4E0);
        graphics.drawString(this.font, "Endpoint (можно изменить вручную)", this.width / 2 - 150, 79, 0xC8D4E0);
        graphics.drawString(this.font, "Название модели", this.width / 2 - 150, 122, 0xC8D4E0);
        graphics.drawString(this.font, "API-ключ (Ollama: пусто; хранится открыто)", this.width / 2 - 150, 165, 0xC8D4E0);
        graphics.drawCenteredString(this.font, "P — настройки · O — написать Боре", this.width / 2, 310, 0xAAB8C8);
        super.render(graphics, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) this.minecraft.setScreen(this.parent);
    }
}