package cookwise.ai;

import java.util.List;

/**
 * Fields extracted from free text. {@code preparationTime} and {@code servings}
 * are null when the text did not state them; they are never invented.
 */
public record ImportedRecipe(
        String title,
        List<String> ingredients,
        Integer preparationTime,
        Integer servings,
        List<String> steps) {
}
