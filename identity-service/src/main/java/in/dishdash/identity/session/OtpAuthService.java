package in.dishdash.identity.session;

import in.dishdash.common.auth.UserType;
import in.dishdash.common.clients.NotificationClient;
import in.dishdash.common.crypto.Hashes;
import in.dishdash.common.error.AppException;
import in.dishdash.common.events.DomainEvent;
import in.dishdash.common.events.OutboxService;
import in.dishdash.common.events.Topics;
import in.dishdash.common.money.Phones;
import in.dishdash.common.redis.RateLimiter;
import in.dishdash.common.time.Times;
import in.dishdash.common.web.RequestContext;
import in.dishdash.identity.config.IdentityProperties;
import in.dishdash.identity.user.UserAccount;
import in.dishdash.identity.user.UserRepository;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Sign-in for customers, delivery partners and restaurants: a code by SMS, no passwords. */
@Service
@RequiredArgsConstructor
public class OtpAuthService {
    private static final SecureRandom RANDOM = new SecureRandom();

    private final IdentityProperties config;
    private final OtpChallengeRepository otps;
    private final UserRepository users;
    private final SessionService sessions;
    private final NotificationClient notifications;
    private final OutboxService outbox;
    private final RateLimiter limiter;
    private final TransactionTemplate tx;
    private final Clock clock;

    /** @return seconds until the code expires */
    public int request(String phoneInput, UserType type) {
        String phone = parse(phoneInput);
        // Cooldown between sends and an hourly cap per number: protects people from SMS bombing and us from its cost.
        if (!limiter.allow("otp:cool:" + phone, 1, 30))
            throw AppException.tooManyRequests(
                    "OTP_COOLDOWN", "Please wait 30 seconds before requesting another code");
        limiter.enforce("otp:hour:" + phone, 5, 3600);

        String code = "%06d".formatted(RANDOM.nextInt(1_000_000));
        int ttl = config.otpTtlSeconds();
        otps.save(new OtpChallenge(phone, type, hash(phone, code), Times.now(clock).plusSeconds(ttl)));
        notifications.sendOtp(new NotificationClient.Otp(phone, code, Math.ceilDiv(ttl, 60)));
        return ttl;
    }

    public TokenPair verify(String phoneInput, UserType type, String code, RequestContext ctx) {
        String phone = parse(phoneInput);
        limiter.enforce("otp:verify:" + phone, 10, 900);
        Instant now = Times.now(clock);
        Supplier<AppException> invalid = () -> AppException.unauthorized("INVALID_OTP", "Invalid or expired code");

        OtpChallenge challenge = otps.findFirstByPhoneAndUserTypeAndConsumedAtIsNullOrderByCreatedAtDescIdDesc(
                        phone, type)
                .filter(c -> c.getExpiresAt().isAfter(now))
                .orElseThrow(invalid);
        if (otps.countAttempt(challenge.getId(), config.otpMaxAttempts()) != 1) throw invalid.get();
        if (!Hashes.safeEquals(challenge.getCodeHash(), hash(phone, code))) throw invalid.get();
        // Single use: two requests with the same code cannot both succeed.
        if (otps.consume(challenge.getId(), now) != 1) throw invalid.get();

        UserAccount existing = users.findByTypeAndPhone(type, phone).orElse(null);
        UserAccount user = existing != null ? existing : register(type, phone);
        if (!user.isActive()) throw AppException.forbidden("ACCOUNT_INACTIVE", "This account is not active");
        users.recordLoginSuccess(user.getId(), now);
        return sessions.start(user, ctx).newUser(existing == null);
    }

    private UserAccount register(UserType type, String phone) {
        return tx.execute(s -> {
            UserAccount user = new UserAccount(type);
            user.setPhone(phone);
            users.saveAndFlush(user);
            outbox.add(
                    Topics.IDENTITY,
                    new DomainEvent(
                            "identity.user.registered",
                            "user",
                            user.getId().toString(),
                            Map.of("userType", type.name())));
            return user;
        });
    }

    private static String parse(String input) {
        return Phones.normalizeIndianMobile(input)
                .orElseThrow(() -> AppException.badRequest(
                        "INVALID_PHONE", "Enter a valid 10-digit Indian mobile number"));
    }

    /** Keyed with a server secret, so a leaked database does not reveal which of a million codes it was. */
    private String hash(String phone, String code) {
        return Hashes.hmacHex(config.otpSecret(), "otp:" + phone + ":" + code);
    }
}
