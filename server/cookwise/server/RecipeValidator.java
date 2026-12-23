package cookwise.server;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Validates recipe create/update bodies before the domain model is touched,
 * mirroring the rules in {@code Recipe} so every bad field can be reported.
 */
public final class RecipeValidator {
    private static final String TITLE_MESSAGE = "Title is required.";
    private static final String INGREDIENTS_MISSING = "Add at least one ingredient.";
    private static final String INGREDIENTS_TYPE = "Each ingredient must be text.";
    private static final String PREP_MESSAGE = "Preparation time must be a whole number of at least 1 minute.";
    private static final String SERVINGS_MESSAGE = "Servings must be a whole number of at least 1.";
    private static final String STEPS_MISSING = "Add at least one step.";
    private static final String STEPS_TYPE = "Each step must be text.";

    /** Cleaned recipe values ready to hand to {@code Recipe} or {@code RecipeManager}. */
    public record ValidatedRecipe(String title, ArrayList<String> ingredients, int preparationTime,
            int servings, ArrayList<String> steps) {
    }

    private RecipeValidator() {
    }

    public static ValidatedRecipe validate(JsonObject body) throws ValidationException {
        Map<String, String> errors = new LinkedHashMap<>();

        String title = null;
        JsonElement titleElement = body.get("title");
        if (isString(titleElement) && !titleElement.getAsString().trim().isEmpty()) {
            title = titleElement.getAsString().trim();
        } else {
            errors.put("title", TITLE_MESSAGE);
        }

        ArrayList<String> ingredients = stringItems(
                body.get("ingredients"), errors, "ingredients", INGREDIENTS_MISSING, INGREDIENTS_TYPE);

        Integer preparationTime = positiveInt(body.get("preparationTime"));
        if (preparationTime == null) {
            errors.put("preparationTime", PREP_MESSAGE);
        }

        Integer servings = positiveInt(body.get("servings"));
        if (servings == null) {
            errors.put("servings", SERVINGS_MESSAGE);
        }

        ArrayList<String> steps = stringItems(body.get("steps"), errors, "steps", STEPS_MISSING, STEPS_TYPE);

        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }
        return new ValidatedRecipe(title, ingredients, preparationTime, servings, steps);
    }

    private static ArrayList<String> stringItems(JsonElement element, Map<String, String> errors,
            String field, String missingMessage, String typeMessage) {
        ArrayList<String> items = new ArrayList<>();
        if (element == null || !element.isJsonArray()) {
            errors.put(field, missingMessage);
            return items;
        }
        boolean wrongType = false;
        for (JsonElement itemElement : element.getAsJsonArray()) {
            if (!isString(itemElement)) {
                wrongType = true;
                continue;
            }
            String trimmed = itemElement.getAsString().trim();
            if (!trimmed.isEmpty()) {
                items.add(trimmed);
            }
        }
        if (wrongType) {
            errors.put(field, typeMessage);
        } else if (items.isEmpty()) {
            errors.put(field, missingMessage);
        }
        return items;
    }

    /** Accepts only JSON numbers that are whole and at least 1; anything else is null. */
    private static Integer positiveInt(JsonElement element) {
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        if (!primitive.isNumber()) {
            return null;
        }
        try {
            BigDecimal value = primitive.getAsBigDecimal();
            if (value.signum() < 1) {
                return null;
            }
            int exact = value.intValueExact();
            return exact >= 1 ? exact : null;
        } catch (ArithmeticException | NumberFormatException e) {
            return null;
        }
    }

    private static boolean isString(JsonElement element) {
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString();
    }
}
