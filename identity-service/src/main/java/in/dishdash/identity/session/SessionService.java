package in.dishdash.identity.session;

import in.dishdash.common.auth.UserType;
import in.dishdash.common.crypto.Hashes;
import in.dishdash.common.error.AppException;
import in.dishdash.common.time.Times;
import in.dishdash.common.web.RequestContext;
import in.dishdash.identity.config.IdentityProperties;
import in.dishdash.identity.user.UserAccount;
import in.dishdash.identity.user.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/**
 * Access JWTs (short-lived, stateless) and rotating opaque refresh tokens (hashed in the database).
 *
 * <p>Nothing here runs in one big transaction on purpose: revoking a family must stay even though the request then fails.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionService {
    private final IdentityProperties config;
    private final JwtEncoder jwt;
    private final RefreshTokenRepository tokens;
    private final OtpChallengeRepository otps;
    private final UserRepository users;
    private final Clock clock;

    /** Starts a brand-new session (new refresh-token family). */
    public TokenPair start(UserAccount user, RequestContext ctx) {
        return issue(user, UUID.randomUUID(), ctx);
    }

    public TokenPair refresh(String refreshToken, RequestContext ctx) {
        Instant now = Times.now(clock);
        RefreshToken t = tokens.findByTokenHash(Hashes.sha256Hex(refreshToken))
                .orElseThrow(() -> AppException.unauthorized("INVALID_REFRESH_TOKEN", "Invalid refresh token"));
        // A used or revoked token being presented again means it leaked: end the whole session.
        if (t.getUsedAt() != null || t.getRevokedAt() != null) throw reused(t, now);
        if (!t.getExpiresAt().isAfter(now))
            throw AppException.unauthorized("REFRESH_TOKEN_EXPIRED", "Session expired, sign in again");
        if (tokens.markUsed(t.getId(), now) != 1) throw reused(t, now);
        UserAccount user = users.findById(t.getUserId()).orElse(null);
        if (user == null || !user.isActive()) {
            tokens.revokeFamily(t.getFamilyId(), now);
            throw AppException.unauthorized("ACCOUNT_INACTIVE", "Account is not active");
        }
        return issue(user, t.getFamilyId(), ctx);
    }

    private AppException reused(RefreshToken t, Instant now) {
        tokens.revokeFamily(t.getFamilyId(), now);
        return AppException.unauthorized("REFRESH_TOKEN_REUSED", "Session is no longer valid");
    }

    public void logout(UUID sessionId) {
        tokens.revokeFamily(sessionId, Times.now(clock));
    }

    public void logoutAll(UUID userId) {
        tokens.revokeAllForUser(userId, Times.now(clock));
    }

    private TokenPair issue(UserAccount user, UUID familyId, RequestContext ctx) {
        Instant now = Times.now(clock);
        String refresh = Hashes.randomToken();
        Duration ttl = user.getType() == UserType.ADMIN
                ? Duration.ofHours(config.adminRefreshTtlHours())
                : Duration.ofDays(config.refreshTtlDays());
        String agent = ctx.userAgent();
        tokens.save(RefreshToken.builder()
                .userId(user.getId())
                .familyId(familyId)
                .tokenHash(Hashes.sha256Hex(refresh))
                .expiresAt(now.plus(ttl))
                .ip(ctx.ip())
                .userAgent(agent != null && agent.length() > 300 ? agent.substring(0, 300) : agent)
                .build());
        String access = jwt.encode(JwtEncoderParameters.from(
                        JwsHeader.with(SignatureAlgorithm.RS256).build(),
                        JwtClaimsSet.builder()
                                .subject(user.getId().toString())
                                .claim("typ", user.getType().name())
                                .claim("sid", familyId.toString())
                                .issuedAt(now)
                                .expiresAt(now.plusSeconds(config.accessTtlSeconds()))
                                .build()))
                .getTokenValue();
        return new TokenPair(
                access,
                refresh,
                "Bearer",
                config.accessTtlSeconds(),
                new TokenPair.User(user.getId(), user.getType(), user.getName()),
                null);
    }

    /** Deletes codes and tokens that expired over 24 hours ago (kept that long to detect reuse). */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1M")
    @SchedulerLock(name = "identity.purge-expired", lockAtLeastFor = "PT1M")
    public void purgeExpired() {
        Instant cutoff = Times.now(clock).minus(Duration.ofHours(24));
        log.info("Purged {} OTP challenges and {} refresh tokens", otps.purge(cutoff), tokens.purge(cutoff));
    }
}
