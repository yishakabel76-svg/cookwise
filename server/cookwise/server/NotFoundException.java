package cookwise.server;

/** 404 NOT_FOUND for an unknown recipe, unknown API path, or missing static file. */
public class NotFoundException extends ApiException {
    public NotFoundException(String message) {
        super(404, "NOT_FOUND", message);
    }
}
