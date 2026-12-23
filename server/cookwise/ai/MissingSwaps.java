package cookwise.ai;

import java.util.List;

/** Swap suggestions for one missing ingredient. */
public record MissingSwaps(String ingredient, List<Substitute> substitutes) {
}
