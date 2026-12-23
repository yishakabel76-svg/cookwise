package cookwise.server;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Checked failure at the HTTP boundary. Carries the HTTP status, stable error
 * code, a message safe for the user, optional field errors, and optional
 * response headers (for example {@code Allow} on a 405).
 */
public class ApiException extends Exception {
    private final int status;
    private final String code;
    private final Map<String, String> fields;
    private final Map<String, String> headers;

    public ApiException(int status, String code, String message) {
        this(status, code, message, Map.of(), Map.of());
    }

    public ApiException(int status, String code, String message, Map<String, String> fields) {
        this(status, code, message, fields, Map.of());
    }

    public ApiException(int status, String code, String message, Map<String, String> fields,
            Map<String, String> headers) {
        super(message);
        this.status = status;
        this.code = code;
        this.fields = Collections.unmodifiableMap(new LinkedHashMap<>(fields));
        this.headers = Collections.unmodifiableMap(new LinkedHashMap<>(headers));
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }

    public Map<String, String> fields() {
        return fields;
    }

    public Map<String, String> headers() {
        return headers;
    }
}
