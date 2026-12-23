package cookwise.server;

/** 413 PAYLOAD_TOO_LARGE when a request body exceeds the 1 MiB cap. */
public class PayloadTooLargeException extends ApiException {
    public PayloadTooLargeException(String message) {
        super(413, "PAYLOAD_TOO_LARGE", message);
    }
}
