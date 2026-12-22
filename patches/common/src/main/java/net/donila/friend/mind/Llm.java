package net.donila.friend.mind;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Llm {
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor(runnable -> {
        Thread t = new Thread(runnable, "mcfriend-mind");
        t.setDaemon(true);
        return t;
    });

    private Llm() {}

    public static CompletableFuture<String> ask(Settings settings, String system, String user) {
        return CompletableFuture.supplyAsync(() -> call(settings, system, user), POOL);
    }

    private static String call(Settings settings, String system, String user) {
        byte[] body = buildBody(settings, system, user).getBytes(StandardCharsets.UTF_8);
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) URI.create(settings.url()).toURL().openConnection();
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(Math.max(10, settings.timeoutSeconds()) * 1000);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("Accept", "application/json");
            if (settings.apiKey() != null && !settings.apiKey().isBlank()) {
                connection.setRequestProperty("Authorization", "Bearer " + settings.apiKey().trim());
            }
            if (settings.url() != null && settings.url().contains("openrouter.ai")) {
                connection.setRequestProperty("HTTP-Referer", "https://github.com/cuporaft001/Borya-AI");
                connection.setRequestProperty("X-Title", "Borya AI for McFriend");
            }
            connection.setFixedLengthStreamingMode(body.length);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body);
            }

            int code = connection.getResponseCode();
            InputStream responseStream = code >= 200 && code < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            String response = read(responseStream);
            if (code < 200 || code >= 300) {
                throw new LlmUnavailable("HTTP " + code + ": " + describeError(response));
            }
            return extractText(response);
        } catch (LlmUnavailable e) {
            throw e;
        } catch (Exception e) {
            String message = e.getMessage();
            throw new LlmUnavailable("ошибка соединения: " +
                    (message == null || message.isBlank() ? e.getClass().getSimpleName() : message), e);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) return "";
        try (InputStream stream = in; ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            stream.transferTo(buffer);
            return buffer.toString(StandardCharsets.UTF_8);
        }
    }

    private static String buildBody(Settings settings, String system, String user) {
        JsonArray messages = new JsonArray();
        messages.add(message("system", system));
        messages.add(message("user", user));
        JsonObject root = new JsonObject();
        root.addProperty("model", settings.model());
        root.addProperty("temperature", settings.temperature());
        root.addProperty("max_tokens", settings.maxTokens());
        root.addProperty("stream", false);
        // Borya speaks through the in-game text bubble; never request provider tool execution.
        root.addProperty("tool_choice", "none");
        root.add("messages", messages);
        return root.toString();
    }

    private static JsonObject message(String role, String content) {
        JsonObject result = new JsonObject();
        result.addProperty("role", role);
        result.addProperty("content", content);
        return result;
    }

    private static String extractText(String json) {
        if (json == null || json.isBlank()) {
            throw new LlmUnavailable("провайдер вернул пустое тело ответа");
        }
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (parsed == null || parsed.isJsonNull()) {
                throw new LlmUnavailable("провайдер вернул JSON null вместо ответа");
            }
            if (!parsed.isJsonObject()) {
                throw new LlmUnavailable("ожидался JSON-объект, получено: " + shorten(json));
            }
            JsonObject root = parsed.getAsJsonObject();
            if (root.has("error") && !root.get("error").isJsonNull()) {
                throw new LlmUnavailable("ошибка провайдера: " + describeError(root.get("error").toString()));
            }
            JsonArray choices = root.has("choices") && root.get("choices").isJsonArray()
                    ? root.getAsJsonArray("choices") : null;
            if (choices == null || choices.isEmpty() || choices.get(0) == null
                    || !choices.get(0).isJsonObject()) {
                throw new LlmUnavailable("в ответе нет choices: " + shorten(json));
            }
            JsonObject choice = choices.get(0).getAsJsonObject();
            JsonElement messageElement = choice.get("message");
            if (messageElement != null && messageElement.isJsonObject()) {
                JsonObject message = messageElement.getAsJsonObject();
                String content = readContent(message.get("content"));
                if (content.isBlank()) content = readContent(message.get("refusal"));
                if (!content.isBlank()) return tidy(content);
                // Some OpenAI-compatible providers put the actual spoken reply inside
                // a function/tool argument instead of message.content. Extract only
                // explicit speech/text fields; never execute the tool call.
                String toolText = extractToolText(message);
                if (!toolText.isBlank()) return tidy(toolText);
            }
            String legacyText = readContent(choice.get("text"));
            if (!legacyText.isBlank()) return tidy(legacyText);
            String finish = choice.has("finish_reason") && !choice.get("finish_reason").isJsonNull()
                    ? choice.get("finish_reason").getAsString() : "не указан";
            String toolInfo = messageElement != null && messageElement.isJsonObject()
                    ? describeToolCalls(messageElement.getAsJsonObject()) : "tool_calls отсутствуют";
            throw new LlmUnavailable("модель не вернула текст (finish_reason=" + finish + "; " +
                    toolInfo + "). Провайдер не выдал обычный текстовый ответ.");
        } catch (LlmUnavailable e) {
            throw e;
        } catch (Exception e) {
            throw new LlmUnavailable("не удалось разобрать JSON ответа: " + shorten(json), e);
        }
    }

    private static String extractToolText(JsonObject message) {
        JsonElement callsElement = message.get("tool_calls");
        if (callsElement != null && callsElement.isJsonArray()) {
            for (JsonElement callElement : callsElement.getAsJsonArray()) {
                if (callElement == null || !callElement.isJsonObject()) continue;
                JsonObject call = callElement.getAsJsonObject();
                JsonElement functionElement = call.get("function");
                if (functionElement == null || !functionElement.isJsonObject()) continue;
                JsonObject function = functionElement.getAsJsonObject();
                JsonElement arguments = function.get("arguments");
                if (arguments == null || arguments.isJsonNull()) continue;
                try {
                    JsonElement parsed = arguments.isJsonPrimitive()
                            ? JsonParser.parseString(arguments.getAsString()) : arguments;
                    if (parsed != null && parsed.isJsonObject()) {
                        JsonObject args = parsed.getAsJsonObject();
                        for (String key : new String[]{"spoken_text", "speech", "say", "reply", "response", "message", "text", "content"}) {
                            String value = readContent(args.get(key));
                            if (!value.isBlank()) return value;
                        }
                    }
                } catch (RuntimeException ignored) {}
            }
        }
        // Legacy OpenAI function_call shape.
        JsonElement legacy = message.get("function_call");
        if (legacy != null && legacy.isJsonObject()) {
            JsonElement arguments = legacy.getAsJsonObject().get("arguments");
            try {
                if (arguments != null && !arguments.isJsonNull()) {
                    JsonElement parsed = arguments.isJsonPrimitive()
                            ? JsonParser.parseString(arguments.getAsString()) : arguments;
                    if (parsed != null && parsed.isJsonObject()) {
                        JsonObject args = parsed.getAsJsonObject();
                        for (String key : new String[]{"spoken_text", "speech", "say", "reply", "response", "message", "text", "content"}) {
                            String value = readContent(args.get(key));
                            if (!value.isBlank()) return value;
                        }
                    }
                }
            } catch (RuntimeException ignored) {}
        }
        return "";
    }

    private static String describeToolCalls(JsonObject message) {
        JsonElement callsElement = message.get("tool_calls");
        if (callsElement == null || !callsElement.isJsonArray() || callsElement.getAsJsonArray().isEmpty()) {
            return message.has("function_call") ? "legacy function_call без текстового content" : "tool_calls отсутствуют";
        }
        StringBuilder info = new StringBuilder("tool_calls=");
        for (JsonElement callElement : callsElement.getAsJsonArray()) {
            if (callElement == null || !callElement.isJsonObject()) continue;
            JsonObject call = callElement.getAsJsonObject();
            JsonElement functionElement = call.get("function");
            if (functionElement != null && functionElement.isJsonObject()) {
                JsonObject function = functionElement.getAsJsonObject();
                if (info.length() > 11) info.append(", ");
                info.append(function.has("name") ? function.get("name").getAsString() : "unknown");
                JsonElement arguments = function.get("arguments");
                try {
                    JsonElement parsed = arguments != null && arguments.isJsonPrimitive()
                            ? JsonParser.parseString(arguments.getAsString()) : arguments;
                    if (parsed != null && parsed.isJsonObject()) {
                        info.append(" keys=").append(parsed.getAsJsonObject().keySet());
                    }
                } catch (RuntimeException ignored) {
                    info.append(" arguments=не-JSON");
                }
            }
        }
        return info.toString();
    }

    private static String readContent(JsonElement element) {
        if (element == null || element.isJsonNull()) return "";
        if (element.isJsonPrimitive()) {
            try { return element.getAsString(); } catch (RuntimeException ignored) { return ""; }
        }
        if (element.isJsonArray()) {
            StringBuilder result = new StringBuilder();
            for (JsonElement part : element.getAsJsonArray()) {
                if (part == null || !part.isJsonObject()) continue;
                JsonObject object = part.getAsJsonObject();
                if (object.has("text") && !object.get("text").isJsonNull()) {
                    if (result.length() > 0) result.append('\n');
                    result.append(readContent(object.get("text")));
                }
            }
            return result.toString();
        }
        return "";
    }

    private static String describeError(String raw) {
        if (raw == null || raw.isBlank()) return "пустое описание ошибки";
        try {
            JsonElement parsed = JsonParser.parseString(raw);
            if (parsed.isJsonObject()) {
                JsonObject object = parsed.getAsJsonObject();
                for (String key : new String[]{"message", "code", "type"}) {
                    JsonElement value = object.get(key);
                    if (value != null && !value.isJsonNull() && value.isJsonPrimitive()) {
                        return value.getAsString();
                    }
                }
            }
        } catch (RuntimeException ignored) {}
        return shorten(raw);
    }

    private static String tidy(String raw) {
        String text = raw.strip();
        while (text.length() > 1 && ((text.startsWith("\"") && text.endsWith("\""))
                || (text.startsWith("«") && text.endsWith("»")))) {
            text = text.substring(1, text.length() - 1).strip();
        }
        while (text.startsWith("—") || text.startsWith("–") || text.startsWith("-")) {
            text = text.substring(1).strip();
        }
        return text;
    }

    private static String shorten(String value) {
        if (value == null || value.isBlank()) return "(пусто)";
        return value.length() > 500 ? value.substring(0, 500) + "…" : value;
    }

    public static class LlmUnavailable extends RuntimeException {
        public LlmUnavailable(String message) { super(message); }
        public LlmUnavailable(String message, Throwable cause) { super(message, cause); }
    }

    public record Settings(String url, String model, double temperature, int maxTokens,
                           int timeoutSeconds, String apiKey) {}
}
