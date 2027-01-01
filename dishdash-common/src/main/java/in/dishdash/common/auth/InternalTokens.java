package in.dishdash.common.auth;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;

/**
 * Proof that a call to /internal/** comes from another DishDash service: a one-minute token signed with a secret only the
 * services hold. The gateway never routes /internal, so this is the second lock on that door, not the only one.
 */
public class InternalTokens {
    public static final String HEADER = "X-Internal-Token";
    private static final String AUDIENCE = "dishdash-internal";
    private final byte[] secret;
    private final String service;
    private final Clock clock;

    public InternalTokens(String secret, String service, Clock clock) {
        if (secret == null || secret.length() < 32)
            throw new IllegalStateException("INTERNAL_AUTH_SECRET must be at least 32 characters");
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.service = service;
        this.clock = clock;
    }

    public String issue() {
        try {
            Instant now = clock.instant();
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader(JWSAlgorithm.HS256),
                    new JWTClaimsSet.Builder()
                            .issuer(service)
                            .audience(AUDIENCE)
                            .expirationTime(Date.from(now.plusSeconds(60)))
                            .build());
            jwt.sign(new MACSigner(secret));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    public boolean valid(String token) {
        if (token == null) return false;
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            Date exp = jwt.getJWTClaimsSet().getExpirationTime();
            return JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm())
                    && jwt.verify(new MACVerifier(secret))
                    && jwt.getJWTClaimsSet().getAudience().contains(AUDIENCE)
                    && exp != null
                    && exp.toInstant().plusSeconds(30).isAfter(clock.instant());
        } catch (ParseException | JOSEException e) {
            return false;
        }
    }
}
