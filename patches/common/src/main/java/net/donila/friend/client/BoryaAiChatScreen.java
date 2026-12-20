package net.donila.friend.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Text chat screen for the original McFriend Borya. */
public final class BoryaAiChatScreen extends Screen {
    private EditBox input;

    public BoryaAiChatScreen() {
        super(Component.literal("Поговорить с Борей"));
    }

    @Override
    protected void init() {
        int left = this.width / 2 - 150;
        this.input = new EditBox(this.font, left, this.height / 2 - 8, 300, 20, Component.literal("Сообщение Боре"));
        this.input.setMaxLength(500);
        this.input.setHint(Component.literal("Напиши ему что-нибудь..."));
        this.addRenderableWidget(this.input);
        this.addRenderableWidget(Button.builder(Component.literal("Отправить"), button -> send())
                .bounds(left, this.height / 2 + 22, 145, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Закрыть"), button -> onClose())
                .bounds(left + 155, this.height / 2 + 22, 145, 20).build());
        this.setInitialFocus(this.input);
    }

    private void send() {
        if (this.minecraft == null || this.minecraft.player == null || input == null) return;
        String message = input.getValue().trim().replace('\n', ' ');
        if (message.isEmpty()) return;
        this.minecraft.player.connection.sendCommand("mcfriend say " + message);
        this.minecraft.setScreen(null);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            send();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        this.renderBackground(graphics, mouseX, mouseY, delta);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, this.height / 2 - 48, 0xFFFFFF);
        graphics.drawCenteredString(this.font, "Сообщение попадёт настоящему Боре, если он рядом.",
                this.width / 2, this.height / 2 - 28, 0xC8D4E0);
        super.render(graphics, mouseX, mouseY, delta);
    }
}
