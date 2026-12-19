package ru.cuporaft.boryaai.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Local settings. The API key is deliberately never bundled with the mod. */
public final class BoryaAiConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("borya-ai.json");

    public String apiKey = "";
    public String endpoint = "https://api.deepseek.com/chat/completions";
    public String model = "deepseek-flash";
    public double temperature = 0.85;
    public int maxTokens = 480;
    public int historyMessages = 12;
    public int requestTimeoutSeconds = 45;
    /** When true, use DeepSeek for the original McFriend Mind/Llm reactions too. */
    public boolean interceptNativeMind = true;

    public static BoryaAiConfig load() throws IOException {
        if (Files.notExists(FILE)) {
            BoryaAiConfig defaults = new BoryaAiConfig();
            defaults.save();
            return defaults;
        }

        try {
            BoryaAiConfig loaded = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), BoryaAiConfig.class);
            if (loaded == null) {
                throw new JsonParseException("Config file is empty.");
            }
            loaded.sanitize();
            return loaded;
        } catch (JsonParseException exception) {
            throw new IOException("Не удалось прочитать config/borya-ai.json: " + exception.getMessage(), exception);
        }
    }

    public void save() throws IOException {
        sanitize();
        Files.createDirectories(FILE.getParent());
        Files.writeString(FILE, GSON.toJson(this), StandardCharsets.UTF_8);
    }

    public static Path filePath() {
        return FILE;
    }

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    private void sanitize() {
        apiKey = apiKey == null ? "" : apiKey.trim();
        endpoint = endpoint == null || endpoint.isBlank()
                ? "https://api.deepseek.com/chat/completions" : endpoint.trim();
        model = model == null || model.isBlank() ? "deepseek-flash" : model.trim();
        temperature = Double.isFinite(temperature) ? Math.max(0.0, Math.min(2.0, temperature)) : 0.85;
        maxTokens = Math.max(64, Math.min(2048, maxTokens));
        historyMessages = Math.max(2, Math.min(30, historyMessages));
        requestTimeoutSeconds = Math.max(10, Math.min(90, requestTimeoutSeconds));
    }
}
