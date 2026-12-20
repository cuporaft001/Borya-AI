package net.donila.friend.client;

import net.donila.friend.mind.Settings;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** DeepSeek settings embedded in the original McFriend client. */
public final class BoryaAiSettingsScreen extends Screen {
    private final Screen parent;
    private EditBox endpoint;
    private EditBox model;
    private EditBox apiKey;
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
        this.enabled = settings.enabled;
        this.reactions = settings.aiReactionsEnabled;

        this.endpoint = new EditBox(this.font, left, 62, width, 20, Component.literal("Адрес API"));
        this.endpoint.setMaxLength(300);
        this.endpoint.setValue(settings.url == null ? "https://api.deepseek.com/chat/completions" : settings.url);
        this.addRenderableWidget(this.endpoint);

        this.model = new EditBox(this.font, left, 108, width, 20, Component.literal("Модель"));
        this.model.setMaxLength(100);
        this.model.setValue(settings.model == null ? "deepseek-flash" : settings.model);
        this.addRenderableWidget(this.model);

        this.apiKey = new EditBox(this.font, left, 154, width, 20, Component.literal("API-ключ"));
        this.apiKey.setMaxLength(500);
        this.apiKey.setValue(settings.apiKey == null ? "" : settings.apiKey);
        this.apiKey.setHint(Component.literal("Вставь сюда ключ DeepSeek"));
        this.addRenderableWidget(this.apiKey);

        this.addRenderableWidget(Button.builder(enabledLabel(), button -> {
            this.enabled = !this.enabled;
            button.setMessage(enabledLabel());
        }).bounds(left, 190, width, 20).build());

        this.addRenderableWidget(Button.builder(reactionsLabel(), button -> {
            this.reactions = !this.reactions;
            button.setMessage(reactionsLabel());
        }).bounds(left, 216, width, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("Сохранить"), button -> save())
                .bounds(left, 252, 145, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Назад"), button -> onClose())
                .bounds(left + 155, 252, 145, 20).build());
        this.setInitialFocus(this.apiKey);
    }

    private Component enabledLabel() {
        return Component.literal("Использовать ИИ: " + (enabled ? "ВКЛ" : "ВЫКЛ"));
    }

    private Component reactionsLabel() {
        return Component.literal("Реакции на действия: " + (reactions ? "ВКЛ" : "ВЫКЛ"));
    }

    private void save() {
        Settings settings = Settings.get();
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
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 22, 0xFFFFFF);
        graphics.drawString(this.font, "OpenAI-совместимый endpoint", this.width / 2 - 150, 49, 0xC8D4E0);
        graphics.drawString(this.font, "Модель DeepSeek", this.width / 2 - 150, 95, 0xC8D4E0);
        graphics.drawString(this.font, "API-ключ (хранится локально в открытом виде)", this.width / 2 - 150, 141, 0xC8D4E0);
        graphics.drawCenteredString(this.font, "P — настройки · O — написать Боре", this.width / 2, 286, 0xAAB8C8);
        super.render(graphics, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) this.minecraft.setScreen(this.parent);
    }
}
