package in.dishdash.common.web;

import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.error.AppException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/** Lets controllers take {@link AuthenticatedUser} and {@link RequestContext} as plain parameters. */
public class ContextArgumentResolver implements HandlerMethodArgumentResolver {
    @Override
    public boolean supportsParameter(MethodParameter p) {
        return p.getParameterType() == AuthenticatedUser.class || p.getParameterType() == RequestContext.class;
    }

    @Override
    public Object resolveArgument(
            MethodParameter p, ModelAndViewContainer mav, NativeWebRequest web, WebDataBinderFactory binder) {
        HttpServletRequest req = web.getNativeRequest(HttpServletRequest.class);
        if (p.getParameterType() == RequestContext.class)
            return new RequestContext(req.getRemoteAddr(), req.getHeader("User-Agent"), RequestIdFilter.current(req));
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof AuthenticatedUser user))
            throw AppException.unauthorized();
        return user;
    }
}
