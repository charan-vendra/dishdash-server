package in.dishdash.common.auth;

import java.util.List;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.AbstractOAuth2TokenAuthenticationToken;

/** The signed-in caller. The principal is an {@link AuthenticatedUser}, the one authority is ROLE_&lt;account type&gt;. */
public class DishDashAuthentication extends AbstractOAuth2TokenAuthenticationToken<Jwt> {
    public DishDashAuthentication(Jwt jwt, AuthenticatedUser user) {
        super(jwt, user, jwt, List.of(new SimpleGrantedAuthority("ROLE_" + user.type())));
        setAuthenticated(true);
    }

    @Override
    public java.util.Map<String, Object> getTokenAttributes() {
        return getToken().getClaims();
    }
}
