package ru.cuporaft.boryaai.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import ru.cuporaft.boryaai.config.BoryaAiConfig;
import ru.cuporaft.boryaai.memory.ConversationHistory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Asynchronous DeepSeek Chat Completions client. */
public final class DeepSeekClient {
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private DeepSeekClient() {}

    public static CompletableFuture<String> reply(
            BoryaAiConfig config,
            String systemPrompt,
            List<ConversationHistory.Message> history
    ) {
        JsonArray messages = new JsonArray();
        messages.add(message("system", systemPrompt));
        for (ConversationHistory.Message entry : history) {
            messages.add(message(entry.role(), entry.content()));
        }
        return send(config, messages);
    }

    /** Used by McFriend's built-in Mind. The original Prompt and its memory are preserved verbatim. */
    public static CompletableFuture<String> replyToNativeMind(
            BoryaAiConfig config,
            String originalSystemPrompt,
            String nativeUserMessage
    ) {
        JsonArray messages = new JsonArray();
        messages.add(message("system", originalSystemPrompt));
        messages.add(message("user", nativeUserMessage));
        return send(config, messages);
    }

    private static CompletableFuture<String> send(BoryaAiConfig config, JsonArray messages) {
        if (config == null || !config.hasApiKey()) {
            return CompletableFuture.failedFuture(new IllegalStateException("Не указан DeepSeek API-ключ."));
        }

        final URI endpoint;
        try {
            endpoint = URI.create(config.endpoint);
            String scheme = endpoint.getScheme();
            boolean secure = "https".equalsIgnoreCase(scheme);
            boolean localHttp = "http".equalsIgnoreCase(scheme)
                    && ("localhost".equalsIgnoreCase(endpoint.getHost()) || "127.0.0.1".equals(endpoint.getHost()));
            if (!secure && !localHttp) {
                return CompletableFuture.failedFuture(new IllegalArgumentException(
                        "Для API разрешён только HTTPS (HTTP допустим только для localhost)."));
            }
            if (endpoint.getHost() == null) {
                return CompletableFuture.failedFuture(new IllegalArgumentException("В настройках указан некорректный адрес API."));
            }
        } catch (IllegalArgumentException exception) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Некорректный endpoint: " + exception.getMessage(), exception));
        }

        JsonObject requestBody = new JsonObject();
        requestBody.addProperty("model", config.model);
        requestBody.addProperty("temperature", config.temperature);
        requestBody.addProperty("max_tokens", config.maxTokens);
        requestBody.addProperty("stream", false);
        JsonObject thinking = new JsonObject();
        thinking.addProperty("type", "disabled");
        requestBody.add("thinking", thinking);
        requestBody.add("messages", messages);

        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(config.requestTimeoutSeconds))
                .header("Authorization", "Bearer " + config.apiKey)
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody.toString()))
                .build();

        return HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .thenApply(response -> parseResponse(response.statusCode(), response.body()));
    }

    private static JsonObject message(String role, String content) {
        JsonObject message = new JsonObject();
        message.addProperty("role", role);
        message.addProperty("content", content);
        return message;
    }

    private static String parseResponse(int status, String body) {
        JsonObject root;
        try {
            root = JsonParser.parseString(body).getAsJsonObject();
        } catch (RuntimeException exception) {
            throw new IllegalStateException("DeepSeek вернул ответ, который не удалось разобрать (HTTP " + status + ").");
        }

        if (status < 200 || status >= 300) {
            String details = "";
            if (root.has("error")) {
                JsonElement error = root.get("error");
                if (error.isJsonObject() && error.getAsJsonObject().has("message")) {
                    details = error.getAsJsonObject().get("message").getAsString();
                } else {
                    details = error.toString();
                }
            }
            if (details.length() > 350) details = details.substring(0, 350) + "…";
            throw new IllegalStateException("Ошибка DeepSeek API (HTTP " + status + ")" + (details.isBlank() ? "." : ": " + details));
        }

        if (!root.has("choices") || !root.get("choices").isJsonArray() || root.getAsJsonArray("choices").isEmpty()) {
            throw new IllegalStateException("DeepSeek не вернул текст ответа.");
        }
        JsonObject choice = root.getAsJsonArray("choices").get(0).getAsJsonObject();
        JsonObject responseMessage = choice.getAsJsonObject("message");
        if (responseMessage == null || !responseMessage.has("content") || responseMessage.get("content").isJsonNull()) {
            throw new IllegalStateException("В ответе DeepSeek отсутствует текст.");
        }
        String answer = responseMessage.get("content").getAsString().trim();
        if (answer.isBlank()) throw new IllegalStateException("DeepSeek вернул пустой ответ.");
        return answer.length() > 3000 ? answer.substring(0, 2997) + "…" : answer;
    }
}
