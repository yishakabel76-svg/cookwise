package cookwise.server;

/** 400 NO_MISSING_INGREDIENTS when a recipe already matches the pantry completely. */
public class NoMissingIngredientsException extends ApiException {
    public NoMissingIngredientsException() {
        super(400, "NO_MISSING_INGREDIENTS",
                "Nothing is missing for this recipe with your pantry, so there are no swaps to suggest.");
    }
}
