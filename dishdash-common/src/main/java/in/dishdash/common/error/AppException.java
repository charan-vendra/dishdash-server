package in.dishdash.common.error;

import lombok.Getter;
import lombok.experimental.Accessors;
import org.springframework.http.HttpStatus;

/** Application error with a stable machine-readable code. Never put secrets in message or details. */
@Getter
@Accessors(fluent = true)
public class AppException extends RuntimeException {
    private final int status;
    private final String code;
    private final transient Object details;

    public AppException(int status, String code, String message, Object details) {
        super(message);
        this.status = status;
        this.code = code;
        this.details = details;
    }

    public AppException(HttpStatus status, String code, String message) {
        this(status.value(), code, message, null);
    }

    public static AppException badRequest(String code, String message) {
        return new AppException(400, code, message, null);
    }

    public static AppException badRequest(String code, String message, Object details) {
        return new AppException(400, code, message, details);
    }

    public static AppException unauthorized() {
        return unauthorized("UNAUTHORIZED", "Authentication required");
    }

    public static AppException unauthorized(String code, String message) {
        return new AppException(401, code, message, null);
    }

    public static AppException forbidden() {
        return forbidden("FORBIDDEN", "You do not have access to this resource");
    }

    public static AppException forbidden(String code, String message) {
        return new AppException(403, code, message, null);
    }

    public static AppException notFound(String code, String message) {
        return new AppException(404, code, message, null);
    }

    public static AppException conflict(String code, String message) {
        return new AppException(409, code, message, null);
    }

    public static AppException conflict(String code, String message, Object details) {
        return new AppException(409, code, message, details);
    }

    public static AppException tooManyRequests() {
        return tooManyRequests("RATE_LIMITED", "Too many requests, try again later");
    }

    public static AppException tooManyRequests(String code, String message) {
        return new AppException(429, code, message, null);
    }

    /** Another service we need did not answer. */
    public static AppException unavailable() {
        return new AppException(503, "SERVICE_UNAVAILABLE", "The service is busy, please try again in a moment", null);
    }
}
