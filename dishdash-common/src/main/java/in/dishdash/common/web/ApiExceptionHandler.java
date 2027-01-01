package in.dishdash.common.web;

import feign.FeignException;
import in.dishdash.common.error.AppException;
import in.dishdash.common.error.ErrorResponse;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.client.circuitbreaker.NoFallbackAvailableException;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

/** Maps every error to {@link ErrorResponse}. Hides internals on 5xx. */
@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger("Exceptions");
    private static final Map<Integer, String> CODES = Map.of(
            400, "BAD_REQUEST",
            401, "UNAUTHORIZED",
            403, "FORBIDDEN",
            404, "NOT_FOUND",
            409, "CONFLICT",
            429, "RATE_LIMITED");

    @ExceptionHandler(AppException.class)
    ResponseEntity<ErrorResponse> app(AppException e, HttpServletRequest req) {
        if (e.status() >= 500) log.error("{}: {}", e.code(), e.getMessage(), e.getCause());
        return respond(e.status(), e.code(), e.getMessage(), e.details(), req);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> invalidBody(MethodArgumentNotValidException e, HttpServletRequest req) {
        return invalid(
                e.getBindingResult().getFieldErrors().stream()
                        .map(f -> sentence(f.getField(), f.getDefaultMessage()))
                        .sorted()
                        .toList(),
                req);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ErrorResponse> invalidQuery(ConstraintViolationException e, HttpServletRequest req) {
        return invalid(
                e.getConstraintViolations().stream()
                        .map((ConstraintViolation<?> v) -> sentence(v.getPropertyPath().toString(), v.getMessage()))
                        .sorted()
                        .toList(),
                req);
    }

    /** A body or query that does not fit the expected type: unknown field, wrong type, unknown enum value, no body. */
    @ExceptionHandler({HttpMessageNotReadableException.class, JacksonException.class})
    ResponseEntity<ErrorResponse> unreadable(Exception e, HttpServletRequest req) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof UnrecognizedPropertyException u)
                return invalid(List.of("property " + path(u) + " should not exist"), req);
            if (t instanceof DatabindException d) return invalid(List.of(path(d) + " is not valid"), req);
            if (t instanceof JacksonException)
                return respond(400, "BAD_REQUEST", "The request body is not valid JSON", null, req);
        }
        return invalid(List.of("a request body is required"), req);
    }

    private static String path(DatabindException e) {
        StringBuilder s = new StringBuilder();
        for (JacksonException.Reference r : e.getPath()) {
            if (r.getPropertyName() != null) s.append(s.isEmpty() ? "" : ".").append(r.getPropertyName());
            else s.append(s.isEmpty() ? "" : ".").append(r.getIndex());
        }
        return s.isEmpty() ? "body" : s.toString();
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ErrorResponse> badPathValue(MethodArgumentTypeMismatchException e, HttpServletRequest req) {
        Class<?> type = e.getRequiredType();
        String expected = type == UUID.class ? "uuid" : type != null && type.isEnum() ? "enum string" : "valid value";
        return respond(400, "BAD_REQUEST", "Validation failed (" + expected + " is expected)", null, req);
    }

    @ExceptionHandler({NoResourceFoundException.class, HttpRequestMethodNotSupportedException.class})
    ResponseEntity<ErrorResponse> noRoute(Exception e, HttpServletRequest req) {
        return respond(404, "NOT_FOUND", "Cannot " + req.getMethod() + " " + req.getRequestURI(), null, req);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ErrorResponse> integrity(DataIntegrityViolationException e, HttpServletRequest req) {
        if (DbErrors.isUniqueViolation(e))
            return respond(409, "CONFLICT", "Resource already exists", null, req);
        return unexpected(e, req);
    }

    /** Another service did not answer, or its circuit breaker is open. */
    @ExceptionHandler({FeignException.class, CallNotPermittedException.class, NoFallbackAvailableException.class})
    ResponseEntity<ErrorResponse> upstream(Exception e, HttpServletRequest req) {
        if (e.getCause() instanceof AppException app) return app(app, req);
        log.error("A service this request needs is unavailable: {}", e.getMessage());
        return app(AppException.unavailable(), req);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> other(Exception e, HttpServletRequest req) {
        if (e instanceof org.springframework.web.ErrorResponse r
                && r.getStatusCode().is4xxClientError()
                && !(e instanceof ErrorResponseException)) {
            int status = r.getStatusCode().value();
            return respond(status, CODES.getOrDefault(status, "HTTP_ERROR"), r.getBody().getDetail(), null, req);
        }
        return unexpected(e, req);
    }

    private ResponseEntity<ErrorResponse> unexpected(Exception e, HttpServletRequest req) {
        log.error("Unhandled error: {}", NestedExceptionUtils.getMostSpecificCause(e).getClass().getName(), e);
        return respond(500, "INTERNAL_ERROR", "Internal server error", null, req);
    }

    private static ResponseEntity<ErrorResponse> invalid(List<String> details, HttpServletRequest req) {
        return respond(400, "VALIDATION_ERROR", "Request validation failed", details, req);
    }

    private static String sentence(String field, String message) {
        return field.replaceAll("\\[(\\d+)]", ".$1") + " " + message;
    }

    private static ResponseEntity<ErrorResponse> respond(
            int status, String code, String message, Object details, HttpServletRequest req) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body(ErrorResponse.of(code, message, details, RequestIdFilter.current(req)));
    }
}
