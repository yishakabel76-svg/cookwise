package cookwise.server;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** 400 VALIDATION_ERROR with a per-field message map. */
public class ValidationException extends ApiException {
    public ValidationException(Map<String, String> fields) {
        super(400, "VALIDATION_ERROR", "Please fix the highlighted fields.", fields);
    }

    public ValidationException(String field, String message) {
        this(single(field, message));
    }

    public static Map<String, String> single(String field, String message) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put(field, message);
        return Collections.unmodifiableMap(fields);
    }
}
