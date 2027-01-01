package in.dishdash.identity.web;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import in.dishdash.common.auth.AdminAccess;
import in.dishdash.common.clients.IdentityClient.UserSummary;
import in.dishdash.identity.access.AccessService;
import in.dishdash.identity.user.UserService;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** For the other services: see IdentityClient. */
@RestController
@RequiredArgsConstructor
public class InternalUserController {
    private final AccessService access;
    private final UserService users;
    private final RSAKey signingKey;

    @GetMapping("/internal/users/{id}/admin-access")
    AdminAccess adminAccess(@PathVariable UUID id) {
        return access.load(id);
    }

    @GetMapping("/internal/users/{id}")
    UserSummary user(@PathVariable UUID id) {
        return users.summary(id);
    }

    /** The public half of the signing key, with which anyone can check (and nobody can make) an access token. */
    @GetMapping("/.well-known/jwks.json")
    Map<String, Object> keys() {
        return new JWKSet(signingKey).toJSONObject(true);
    }
}
