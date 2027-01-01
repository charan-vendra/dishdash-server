package in.dishdash.identity.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("dishdash.identity")
public record IdentityProperties(
        String jwtPrivateKey,
        String otpSecret,
        String encryptionKey,
        int accessTtlSeconds,
        int refreshTtlDays,
        int adminRefreshTtlHours,
        int otpTtlSeconds,
        int otpMaxAttempts,
        String adminWebUrl,
        String seedAdminEmail,
        String seedAdminPassword) {}
