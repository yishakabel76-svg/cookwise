package cookwise.ai;

/** Raised when an AI feature is requested while no API key is configured. */
public class AiNotConfiguredException extends AiException {
    public AiNotConfiguredException(String message) {
        super(message);
    }
}
