package cookwise.ai;

/** Checked root of all AI failure types. Messages are safe to show to the user. */
public class AiException extends Exception {
    public AiException(String message) {
        super(message);
    }

    public AiException(String message, Throwable cause) {
        super(message, cause);
    }
}
