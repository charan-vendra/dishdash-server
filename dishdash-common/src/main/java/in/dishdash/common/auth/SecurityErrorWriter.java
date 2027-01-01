package in.dishdash.common.auth;

import in.dishdash.common.error.ErrorResponse;
import in.dishdash.common.web.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import tools.jackson.databind.json.JsonMapper;

/** Spring Security's refusals in the API's own error format. */
@RequiredArgsConstructor
public class SecurityErrorWriter implements AuthenticationEntryPoint, AccessDeniedHandler {
    private final JsonMapper json;

    @Override
    public void commence(HttpServletRequest req, HttpServletResponse res, AuthenticationException e)
            throws IOException {
        if (e instanceof AuthenticationServiceException) // the signing keys could not be loaded: not the caller's fault
            write(req, res, 503, "SERVICE_UNAVAILABLE", "The service is busy, please try again in a moment");
        else if (e instanceof InvalidBearerTokenException)
            write(req, res, 401, "INVALID_TOKEN", "Invalid or expired access token");
        else write(req, res, 401, "UNAUTHORIZED", "Authentication required");
    }

    @Override
    public void handle(HttpServletRequest req, HttpServletResponse res, AccessDeniedException e) throws IOException {
        write(req, res, 403, "FORBIDDEN", "You do not have access to this resource");
    }

    private void write(HttpServletRequest req, HttpServletResponse res, int status, String code, String message)
            throws IOException {
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        res.getWriter()
                .write(json.writeValueAsString(ErrorResponse.of(code, message, null, RequestIdFilter.current(req))));
    }
}
