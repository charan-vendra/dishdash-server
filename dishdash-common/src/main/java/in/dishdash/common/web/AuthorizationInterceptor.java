package in.dishdash.common.web;

import in.dishdash.common.auth.*;
import in.dishdash.common.error.AppException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Enforces {@link UserTypes} and {@link AdminOnly}. Spring Security has already authenticated the caller. This is an
 * interceptor and not method security because it must answer 403 before the request body is read and validated.
 */
@RequiredArgsConstructor
public class AuthorizationInterceptor implements HandlerInterceptor {
    private final AdminAccessResolver access;

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
        if (!(handler instanceof HandlerMethod method)) return true;
        // The closest annotation wins: the method's own, otherwise the controller's.
        AdminOnly admin = method.getMethodAnnotation(AdminOnly.class);
        UserTypes types = method.getMethodAnnotation(UserTypes.class);
        if (admin == null && types == null) {
            admin = AnnotatedElementUtils.findMergedAnnotation(method.getBeanType(), AdminOnly.class);
            types = AnnotatedElementUtils.findMergedAnnotation(method.getBeanType(), UserTypes.class);
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof AuthenticatedUser user)) {
            if (admin != null || types != null) throw AppException.unauthorized();
            return true; // a public or internal route: the security chains decided that
        }
        if (admin != null && user.type() != UserType.ADMIN) throw AppException.forbidden();
        if (types != null && !Arrays.asList(types.value()).contains(user.type())) throw AppException.forbidden();
        if (user.type() != UserType.ADMIN) return true;

        AdminAccess current = access.get(user.id());
        if (!current.active()) throw AppException.forbidden("ACCOUNT_INACTIVE", "This account is not active");
        if (admin != null && !current.permissions().containsAll(List.of(admin.value())))
            throw AppException.forbidden("MISSING_PERMISSION", "You do not have permission to perform this action");
        return true;
    }
}
