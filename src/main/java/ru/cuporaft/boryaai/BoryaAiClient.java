package ru.cuporaft.boryaai;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import ru.cuporaft.boryaai.client.BoryaChatScreen;

public final class BoryaAiClient implements ClientModInitializer {
    private static KeyBinding openChatKey;

    @Override
    public void onInitializeClient() {
        openChatKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.borya_ai.open_chat",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_O,
                "key.category.borya_ai"
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openChatKey.wasPressed()) {
                if (client.player == null) {
                    client.inGameHud.getChatHud().addMessage(Text.literal("Сначала зайди в мир Minecraft."));
                } else if (client.currentScreen == null) {
                    client.setScreen(new BoryaChatScreen());
                }
            }
        });
    }
}
