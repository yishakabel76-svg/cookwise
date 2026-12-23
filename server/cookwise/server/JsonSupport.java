package cookwise.server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import cookwise.model.MatchResult;
import cookwise.model.Recipe;
import java.util.List;
import java.util.Map;

/** JSON shapes exposed by the HTTP API and the single error envelope. */
public final class JsonSupport {
    public static final Gson GSON = new GsonBuilder().serializeNulls().create();

    private JsonSupport() {
    }

    /** Recipe as the API presents it; ingredients and steps are always arrays. */
    public record RecipeView(String id, String title, List<String> ingredients, int preparationTime,
            int servings, List<String> steps) {
        static RecipeView from(Recipe recipe) {
            return new RecipeView(
                    recipe.getId(),
                    recipe.getTitle(),
                    List.copyOf(recipe.getIngredients()),
                    recipe.getPreparationTime(),
                    recipe.getServings(),
                    List.copyOf(recipe.getSteps()));
        }
    }

    /** One ranked match from the existing engine, flattened for the browser. */
    public record MatchResultView(RecipeView recipe, int matchedCount, int totalCount, int coverage,
            List<String> missing, boolean complete) {
        static MatchResultView from(MatchResult match) {
            return new MatchResultView(
                    RecipeView.from(match.getRecipe()),
                    match.getMatchedCount(),
                    match.getTotalCount(),
                    match.getCoverage(),
                    List.copyOf(match.getMissingIngredients()),
                    match.isComplete());
        }
    }

    public record MatchResponse(List<MatchResultView> results) {
    }

    /** Parses a request body that must be a JSON object; never echoes the raw body. */
    public static JsonObject parseObject(String body) throws BadRequestException {
        if (body == null || body.isBlank()) {
            throw BadRequestException.invalidJson("Request body must be a JSON object.");
        }
        JsonElement element;
        try {
            element = JsonParser.parseString(body);
        } catch (JsonParseException e) {
            throw BadRequestException.invalidJson("Request body is not valid JSON.");
        }
        if (element == null || !element.isJsonObject()) {
            throw BadRequestException.invalidJson("Request body must be a JSON object.");
        }
        return element.getAsJsonObject();
    }

    /** Builds {@code {"error":{"code","message","fields"?}}}; fields only when non-empty. */
    public static JsonObject errorEnvelope(String code, String message, Map<String, String> fields) {
        JsonObject error = new JsonObject();
        error.addProperty("code", code);
        error.addProperty("message", message);
        if (fields != null && !fields.isEmpty()) {
            JsonObject fieldsObject = new JsonObject();
            for (Map.Entry<String, String> entry : fields.entrySet()) {
                fieldsObject.addProperty(entry.getKey(), entry.getValue());
            }
            error.add("fields", fieldsObject);
        }
        JsonObject root = new JsonObject();
        root.add("error", error);
        return root;
    }
}
