package in.dishdash.identity.config;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import in.dishdash.common.config.DishDashProperties;
import in.dishdash.common.config.SecurityAutoConfiguration;
import in.dishdash.common.crypto.Encryptor;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** This is the only service that holds the signing key. The others can check a token but never make one. */
@Slf4j
@Configuration
public class CryptoConfig {
    @Bean
    RSAKey signingKey(IdentityProperties p, DishDashProperties app) throws GeneralSecurityException, JOSEException {
        KeyPair pair;
        if (p.jwtPrivateKey() == null || p.jwtPrivateKey().isBlank()) {
            if (app.isProduction()) throw new IllegalStateException("JWT_PRIVATE_KEY is required in production");
            log.warn("JWT_PRIVATE_KEY is not set: using a throwaway key, so a restart ends every access token");
            KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
            g.initialize(2048);
            pair = g.generateKeyPair();
        } else {
            pair = parse(p.jwtPrivateKey());
        }
        return new RSAKey.Builder((RSAPublicKey) pair.getPublic())
                .privateKey(pair.getPrivate())
                .keyIDFromThumbprint()
                .build();
    }

    /** Accepts real newlines or "\n" (how secrets managers and .env files often hold a PEM). */
    static KeyPair parse(String pem) throws GeneralSecurityException {
        String body = pem.replace("\\n", "").replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
        KeyFactory rsa = KeyFactory.getInstance("RSA");
        RSAPrivateCrtKey key;
        try {
            key = (RSAPrivateCrtKey) rsa.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(body)));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("JWT_PRIVATE_KEY must be an RSA private key in PKCS#8 PEM format");
        }
        if (key.getModulus().bitLength() < 2048)
            throw new IllegalStateException("JWT_PRIVATE_KEY must be at least 2048 bits");
        return new KeyPair(
                rsa.generatePublic(new RSAPublicKeySpec(key.getModulus(), key.getPublicExponent())), key);
    }

    @Bean
    JwtEncoder jwtEncoder(RSAKey key) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
    }

    @Bean
    JwtDecoder jwtDecoder(RSAKey key) throws JOSEException {
        return SecurityAutoConfiguration.withClockSkew(NimbusJwtDecoder.withPublicKey(key.toRSAPublicKey())
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build());
    }

    /** Argon2id, 19 MiB, 2 passes (OWASP). Same parameters and format as before, so existing passwords keep working. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new Argon2PasswordEncoder(16, 32, 1, 19456, 2);
    }

    @Bean
    Encryptor encryptor(IdentityProperties p, DishDashProperties app) {
        if (app.isProduction() && p.otpSecret().startsWith("dev-only"))
            throw new IllegalStateException("JWT_ACCESS_SECRET is required in production");
        if (p.otpSecret().length() < 32)
            throw new IllegalStateException("JWT_ACCESS_SECRET must be at least 32 characters");
        return Encryptor.fromSetting(p.encryptionKey(), app.isProduction());
    }
}
