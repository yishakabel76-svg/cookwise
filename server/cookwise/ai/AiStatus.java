package cookwise.ai;

/** What the browser is allowed to know about AI configuration. Never includes the key. */
public record AiStatus(boolean configured, String model) {
}
