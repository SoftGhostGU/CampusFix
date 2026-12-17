package campus.exception;

import org.springframework.http.HttpStatus;

public class ApiException extends RuntimeException {
    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }

    public static void require(boolean condition, HttpStatus status, String message) {
        if (!condition) throw new ApiException(status, message);
    }
}
