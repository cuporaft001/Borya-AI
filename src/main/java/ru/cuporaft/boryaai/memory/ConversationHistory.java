package ru.cuporaft.boryaai.memory;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Small local conversation memory. Only user/assistant text is persisted. */
public final class ConversationHistory {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir()
            .resolve("borya-ai").resolve("conversation.json");

    public record Message(String role, String content) {
        public Message {
            if (!"user".equals(role) && !"assistant".equals(role)) {
                throw new IllegalArgumentException("Unsupported message role: " + role);
            }
            if (content == null) content = "";
            if (content.length() > 4000) content = content.substring(0, 4000);
        }
    }

    private final List<Message> messages = new ArrayList<>();

    public static ConversationHistory load() throws IOException {
        ConversationHistory history = new ConversationHistory();
        if (Files.notExists(FILE)) return history;

        try {
            JsonArray array = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8), JsonArray.class);
            if (array == null) return history;
            for (JsonElement element : array) {
                if (!element.isJsonObject()) continue;
                JsonObject object = element.getAsJsonObject();
                String role = object.has("role") ? object.get("role").getAsString() : "";
                String content = object.has("content") ? object.get("content").getAsString() : "";
                if (("user".equals(role) || "assistant".equals(role)) && !content.isBlank()) {
                    history.messages.add(new Message(role, content));
                }
            }
            history.trim(30);
            return history;
        } catch (JsonParseException | IllegalStateException exception) {
            throw new IOException("Не удалось прочитать локальную память Бори: " + exception.getMessage(), exception);
        }
    }

    public void add(String role, String content) {
        messages.add(new Message(role, content));
        trim(30);
    }

    public void removeLastUserMessage() {
        if (!messages.isEmpty() && "user".equals(messages.getLast().role())) {
            messages.removeLast();
        }
    }

    public List<Message> last(int limit) {
        int from = Math.max(0, messages.size() - Math.max(0, limit));
        return Collections.unmodifiableList(new ArrayList<>(messages.subList(from, messages.size())));
    }

    public List<Message> all() {
        return Collections.unmodifiableList(messages);
    }

    public void clear() {
        messages.clear();
    }

    public void save() throws IOException {
        Files.createDirectories(FILE.getParent());
        JsonArray array = new JsonArray();
        for (Message message : messages) {
            JsonObject object = new JsonObject();
            object.addProperty("role", message.role());
            object.addProperty("content", message.content());
            array.add(object);
        }
        Files.writeString(FILE, GSON.toJson(array), StandardCharsets.UTF_8);
    }

    private void trim(int maximum) {
        while (messages.size() > maximum) messages.removeFirst();
    }
}
