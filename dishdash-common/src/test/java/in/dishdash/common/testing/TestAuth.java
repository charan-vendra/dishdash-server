package in.dishdash.common.testing;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import in.dishdash.common.auth.AdminAccess;
import in.dishdash.common.auth.AdminAccessResolver;
import in.dishdash.common.auth.Permissions;
import in.dishdash.common.auth.UserType;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** Stands in for identity-service in the tests of every other service: signs people in and says what admins may do. */
@TestConfiguration(proxyBeanMethods = false)
public class TestAuth {
    private static final RSAKey KEY = key();
    private static final Map<UUID, AdminAccess> ADMINS = new ConcurrentHashMap<>();

    public static String token(UUID userId, UserType type) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(KEY)))
                .encode(JwtEncoderParameters.from(
                        JwsHeader.with(SignatureAlgorithm.RS256).build(),
                        JwtClaimsSet.builder()
                                .subject(userId.toString())
                                .claim("typ", type.name())
                                .claim("sid", UUID.randomUUID().toString())
                                .issuedAt(Instant.now())
                                .expiresAt(Instant.now().plusSeconds(900))
                                .build()))
                .getTokenValue();
    }

    public static String admin(UUID id, String roleKey) {
        Set<String> permissions = Permissions.SYSTEM_ROLES.stream()
                .filter(r -> r.key().equals(roleKey))
                .findFirst()
                .map(r -> Set.copyOf(r.permissions()))
                .orElseThrow();
        ADMINS.put(id, new AdminAccess(true, permissions));
        return token(id, UserType.ADMIN);
    }

    public static String admin(String roleKey) {
        return admin(UUID.randomUUID(), roleKey);
    }

    @Bean
    JwtDecoder testJwtDecoder() throws Exception {
        return NimbusJwtDecoder.withPublicKey(KEY.toRSAPublicKey()).build();
    }

    @Bean
    AdminAccessResolver testAdminAccess() {
        return id -> ADMINS.getOrDefault(id, new AdminAccess(false, Set.of()));
    }

    private static RSAKey key() {
        try {
            return new RSAKeyGenerator(2048).keyIDFromThumbprint(true).generate();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
