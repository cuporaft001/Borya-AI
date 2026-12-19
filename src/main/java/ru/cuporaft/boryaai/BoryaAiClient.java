package ru.cuporaft.boryaai;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import ru.cuporaft.boryaai.client.BoryaChatScreen;
import ru.cuporaft.boryaai.client.BoryaSettingsScreen;
import org.lwjgl.glfw.GLFW;

public final class BoryaAiClient implements ClientModInitializer {
    private static KeyBinding openChatKey;
    private static KeyBinding openSettingsKey;

    @Override
    public void onInitializeClient() {
        openChatKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.borya_ai.open_chat",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_O,
                "key.category.borya_ai"
        ));
        openSettingsKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.borya_ai.open_settings",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_P,
                "key.category.borya_ai"
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openSettingsKey.wasPressed()) {
                if (client.currentScreen == null) {
                    client.setScreen(new BoryaSettingsScreen(null));
                }
            }

            while (openChatKey.wasPressed()) {
                if (client.player != null && client.currentScreen == null) {
                    client.setScreen(new BoryaChatScreen());
                }
            }
        });
    }
}
