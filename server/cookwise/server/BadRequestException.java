package cookwise.server;

/** 400 for malformed JSON ({@code INVALID_JSON}) or a malformed path/query ({@code BAD_REQUEST}). */
public class BadRequestException extends ApiException {
    public static final String INVALID_JSON = "INVALID_JSON";
    public static final String BAD_REQUEST = "BAD_REQUEST";

    public BadRequestException(String code, String message) {
        super(400, code, message);
    }

    public static BadRequestException invalidJson(String message) {
        return new BadRequestException(INVALID_JSON, message);
    }

    public static BadRequestException badRequest(String message) {
        return new BadRequestException(BAD_REQUEST, message);
    }
}
