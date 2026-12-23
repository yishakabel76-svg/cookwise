package cookwise.ai;

import com.google.gson.JsonObject;

/**
 * Seam between CookWise and an AI provider. Implementations return the raw
 * JSON text produced by the model for the requested schema, or throw a typed
 * {@link AiException}.
 */
public interface AiClient {
    String generateJson(String prompt, JsonObject responseSchema) throws AiException;
}
