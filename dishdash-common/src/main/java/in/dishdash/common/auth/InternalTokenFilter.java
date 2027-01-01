package in.dishdash.common.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Signs in another DishDash service on the /internal/** security chain. */
@RequiredArgsConstructor
public class InternalTokenFilter extends OncePerRequestFilter {
    private final InternalTokens tokens;

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        if (tokens.valid(req.getHeader(InternalTokens.HEADER)))
            SecurityContextHolder.getContext()
                    .setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                            "service", null, List.of(new SimpleGrantedAuthority("ROLE_SERVICE"))));
        chain.doFilter(req, res);
    }
}
