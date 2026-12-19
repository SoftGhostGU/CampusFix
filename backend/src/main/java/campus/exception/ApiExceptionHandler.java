package campus.exception;

import java.io.IOException;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> business(ApiException ex) {
        return ResponseEntity.status(ex.status()).body(ApiError.of(ex.status(), ex.getMessage()));
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                             HttpStatusCode status, WebRequest request) {
        HttpStatus http = HttpStatus.valueOf(status.value());
        return new ResponseEntity<>(error(http, ex), headers, status);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> unexpected(Exception ex, HttpServletResponse response) {
        // A closed SSE socket cannot receive a second, JSON error response.
        if (ex instanceof IOException && response.isCommitted()
                && response.getContentType() != null && response.getContentType().startsWith("text/event-stream")) {
            return null;
        }
        HttpStatus status = ex instanceof ErrorResponse e
                ? HttpStatus.valueOf(e.getStatusCode().value()) : HttpStatus.INTERNAL_SERVER_ERROR;
        return ResponseEntity.status(status).body(error(status, ex));
    }

    private ApiError error(HttpStatus status, Exception ex) {
        String message = switch (status.value()) {
            case 400 -> "请检查输入内容";
            case 404 -> "未找到请求的资源";
            case 413 -> "图片超过 5 MiB 或像素过高";
            case 415 -> "请选择有效的 JPG 或 PNG 图片";
            default -> status.is5xxServerError() ? "服务暂时不可用，请稍后重试" : "请求未能完成";
        };
        ApiError error = ApiError.of(status, message);
        if (status.is5xxServerError()) LOG.error("Request failed, traceId={}", error.traceId(), ex);
        return error;
    }
}
