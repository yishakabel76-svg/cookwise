package cookwise.ai;

/** Raised when the AI provider rate-limits requests or the quota is exhausted. */
public class AiRateLimitException extends AiRequestException {
    public AiRateLimitException(String message) {
        super(message);
    }

    public AiRateLimitException(String message, Throwable cause) {
        super(message, cause);
    }
}
