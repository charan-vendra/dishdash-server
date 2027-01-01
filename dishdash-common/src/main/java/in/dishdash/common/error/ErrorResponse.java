package in.dishdash.common.error;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Every non-2xx response has this shape: { error: { code, message, details?, requestId? } }. */
public record ErrorResponse(Body error) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Body(String code, String message, Object details, String requestId) {}

    public static ErrorResponse of(String code, String message, Object details, String requestId) {
        return new ErrorResponse(new Body(code, message, details, requestId));
    }
}
