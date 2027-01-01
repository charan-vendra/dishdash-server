package in.dishdash.common.auth;

import java.util.UUID;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

/** Claims: sub = user id, typ = account type, sid = login session. */
public class JwtToUserConverter implements Converter<Jwt, AbstractAuthenticationToken> {
    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        try {
            return new DishDashAuthentication(
                    jwt,
                    new AuthenticatedUser(
                            UUID.fromString(jwt.getSubject()),
                            UserType.valueOf(jwt.getClaimAsString("typ")),
                            UUID.fromString(jwt.getClaimAsString("sid"))));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvalidBearerTokenException("Unexpected claims", e);
        }
    }
}
