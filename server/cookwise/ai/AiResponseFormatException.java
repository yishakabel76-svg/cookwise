package cookwise.ai;

/** Raised when an AI reply is malformed, incomplete, or not usable for the request. */
public class AiResponseFormatException extends AiException {
    public AiResponseFormatException(String message) {
        super(message);
    }

    public AiResponseFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}
