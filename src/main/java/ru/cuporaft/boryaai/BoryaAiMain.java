package ru.cuporaft.boryaai;

import net.fabricmc.api.ModInitializer;
import ru.cuporaft.boryaai.config.BoryaAiConfig;
import ru.cuporaft.boryaai.network.BoryaReplyReceiver;

import java.io.IOException;

public final class BoryaAiMain implements ModInitializer {
    @Override
    public void onInitialize() {
        try {
            BoryaAiConfig.load();
        } catch (IOException exception) {
            System.err.println("[Borya AI] Не удалось загрузить config/borya-ai.json: " + exception.getMessage());
        }
        BoryaReplyReceiver.register();
    }
}
