package cookwise.ai;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;

/**
 * Talks to Google Gemini through the Interactions API and returns the JSON
 * text produced by the model. The API key is sent only in the
 * {@code x-goog-api-key} header and never appears in messages or logs.
 */
public class GeminiClient implements AiClient {
    public static final URI DEFAULT_ENDPOINT =
            URI.create("https://generativelanguage.googleapis.com/v1beta/interactions");
    public static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(10);
    public static final Duration DEFAULT_REQUEST_TIMEOUT = Duration.ofSeconds(60);
    private static final int MAX_LOGGED_BODY = 300;

    private final String apiKey;
    private final String model;
    private final URI endpoint;
    private final HttpClient httpClient;
    private final Duration requestTimeout;
    private final Gson gson = new Gson();

    /** Production client using the real Gemini endpoint and default timeouts. */
    public GeminiClient(String apiKey, String model) {
        this(apiKey, model, DEFAULT_ENDPOINT,
                HttpClient.newBuilder().connectTimeout(DEFAULT_CONNECT_TIMEOUT).build(),
                DEFAULT_REQUEST_TIMEOUT);
    }

    /**
     * Testing seam: lets a test point the client at a local stub server with a
     * short timeout so error mapping can be exercised offline.
     */
    public GeminiClient(String apiKey, String model, URI endpoint, HttpClient httpClient, Duration requestTimeout) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalArgumentException("apiKey must not be blank");
        }
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException("model must not be blank");
        }
        this.apiKey = apiKey.trim();
        this.model = model.trim();
        this.endpoint = Objects.requireNonNull(endpoint, "endpoint");
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient");
        this.requestTimeout = Objects.requireNonNull(requestTimeout, "requestTimeout");
    }

    @Override
    public String generateJson(String prompt, JsonObject responseSchema) throws AiException {
        Objects.requireNonNull(prompt, "prompt");
        Objects.requireNonNull(responseSchema, "responseSchema");

        JsonObject responseFormat = new JsonObject();
        responseFormat.addProperty("type", "text");
        responseFormat.addProperty("mime_type", "application/json");
        responseFormat.add("schema", responseSchema);

        JsonObject payload = new JsonObject();
        payload.addProperty("model", model);
        payload.addProperty("input", prompt);
        payload.add("response_format", responseFormat);

        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(requestTimeout)
                .header("x-goog-api-key", apiKey)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(payload), StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (HttpTimeoutException e) {
            throw new AiTimeoutException("The AI service took too long to respond. Try again in a moment.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AiRequestException("The AI request was interrupted. Try again.", e);
        } catch (IOException e) {
            throw new AiRequestException(
                    "Could not reach the AI service. Check your internet connection and try again.", e);
        }

        int status = response.statusCode();
        if (status < 200 || status >= 300) {
            logFailure(status, response.body());
            throw mapErrorStatus(status);
        }
        return extractText(response.body());
    }

    private AiException mapErrorStatus(int status) {
        return switch (status) {
            case 429 -> new AiRateLimitException(
                    "The AI service rate limit or daily quota was reached. Wait a little and try again.");
            case 408, 504 -> new AiTimeoutException(
                    "The AI service timed out. Try again in a moment.");
            case 401, 403 -> new AiRequestException(
                    "The AI service rejected the API key. Check COOKWISE_AI_KEY and restart the server.");
            case 404 -> new AiRequestException(
                    "The configured AI model was not found. Check COOKWISE_AI_MODEL in .env or the environment.");
            case 400 -> new AiRequestException(
                    "The AI service rejected the request. Check COOKWISE_AI_MODEL and try again.");
            default -> new AiRequestException(status >= 500
                    ? "The AI service is temporarily unavailable (HTTP " + status + "). Try again later."
                    : "The AI service returned an unexpected response (HTTP " + status + "). Try again later.");
        };
    }

    /**
     * Interactions use the steps schema: the reply text lives in the last
     * {@code model_output} step as one or more {@code text} content parts.
     */
    private String extractText(String body) throws AiResponseFormatException {
        if (body == null || body.isBlank()) {
            throw formatError(null);
        }
        JsonElement rootElement;
        try {
            rootElement = JsonParser.parseString(body);
        } catch (JsonParseException e) {
            throw formatError(e);
        }
        if (!rootElement.isJsonObject()) {
            throw formatError(null);
        }
        JsonElement stepsElement = rootElement.getAsJsonObject().get("steps");
        if (stepsElement == null || !stepsElement.isJsonArray()) {
            throw formatError(null);
        }
        JsonArray steps = stepsElement.getAsJsonArray();
        String text = null;
        for (int i = steps.size() - 1; i >= 0; i--) {
            JsonElement stepElement = steps.get(i);
            if (!stepElement.isJsonObject()) {
                continue;
            }
            JsonObject step = stepElement.getAsJsonObject();
            if (!"model_output".equals(stringMember(step, "type"))) {
                continue;
            }
            text = joinTextContent(step.get("content"));
            break;
        }
        if (text == null || text.isBlank()) {
            throw formatError(null);
        }
        return text;
    }

    private String joinTextContent(JsonElement contentElement) {
        if (contentElement == null || !contentElement.isJsonArray()) {
            return null;
        }
        StringBuilder joined = new StringBuilder();
        for (JsonElement partElement : contentElement.getAsJsonArray()) {
            if (!partElement.isJsonObject()) {
                continue;
            }
            JsonObject part = partElement.getAsJsonObject();
            if (!"text".equals(stringMember(part, "type"))) {
                continue;
            }
            String text = stringMember(part, "text");
            if (text != null) {
                joined.append(text);
            }
        }
        return joined.toString();
    }

    private String stringMember(JsonObject object, String name) {
        JsonElement element = object.get(name);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            return null;
        }
        return element.getAsString();
    }

    private AiResponseFormatException formatError(Throwable cause) {
        String message = "The AI service returned an empty or unreadable response. Try again.";
        return cause == null ? new AiResponseFormatException(message)
                : new AiResponseFormatException(message, cause);
    }

    private void logFailure(int status, String body) {
        String snippet = body == null ? "" : body.replaceAll("\\s+", " ").trim();
        if (snippet.length() > MAX_LOGGED_BODY) {
            snippet = snippet.substring(0, MAX_LOGGED_BODY) + "...";
        }
        System.err.println("[ai] Gemini request failed with HTTP " + status
                + (snippet.isEmpty() ? "" : ": " + snippet));
    }
}
