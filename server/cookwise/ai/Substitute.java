package cookwise.ai;

/** One suggested substitute for a missing ingredient. */
public record Substitute(String substitute, String amount, String note) {
}
