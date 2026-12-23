package cookwise.server;

/** A startup configuration problem (bad port, unreadable .env, missing web root). */
public class ConfigurationException extends Exception {
    public ConfigurationException(String message) {
        super(message);
    }

    public ConfigurationException(String message, Throwable cause) {
        super(message, cause);
    }
}
