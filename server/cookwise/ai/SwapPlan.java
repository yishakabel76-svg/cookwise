package cookwise.ai;

import java.util.List;

/** AI swap suggestions for one recipe and pantry; never persisted. */
public record SwapPlan(String recipeId, List<MissingSwaps> missing, String tip, boolean cached) {
}
