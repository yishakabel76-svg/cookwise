package cookwise.server;

import java.util.Map;

/** 405 METHOD_NOT_ALLOWED with an {@code Allow} response header. */
public class MethodNotAllowedException extends ApiException {
    public MethodNotAllowedException(String allow) {
        super(405, "METHOD_NOT_ALLOWED", "Method not allowed. Allowed: " + allow + ".",
                Map.of(), Map.of("Allow", allow));
    }
}
