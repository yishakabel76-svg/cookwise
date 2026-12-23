package cookwise.ai;

/** Raised when the AI provider does not answer within the configured timeout. */
public class AiTimeoutException extends AiRequestException {
    public AiTimeoutException(String message) {
        super(message);
    }

    public AiTimeoutException(String message, Throwable cause) {
        super(message, cause);
    }
}
