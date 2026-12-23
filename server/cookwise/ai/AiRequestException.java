package cookwise.ai;

/** Raised when the AI provider could not be reached or rejected the request. */
public class AiRequestException extends AiException {
    public AiRequestException(String message) {
        super(message);
    }

    public AiRequestException(String message, Throwable cause) {
        super(message, cause);
    }
}
