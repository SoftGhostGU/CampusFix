package campus.exception;

import java.util.UUID;
import org.springframework.http.HttpStatus;

public record ApiError(String code, String message, String traceId) {
    public static ApiError of(HttpStatus status, String message) {
        return new ApiError(status.name(), message, UUID.randomUUID().toString());
    }
}
