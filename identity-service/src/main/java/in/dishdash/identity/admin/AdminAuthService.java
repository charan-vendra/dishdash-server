package in.dishdash.identity.admin;

import in.dishdash.common.audit.Audit;
import in.dishdash.common.audit.AuditEntry;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.clients.NotificationClient;
import in.dishdash.common.crypto.Encryptor;
import in.dishdash.common.crypto.Hashes;
import in.dishdash.common.error.AppException;
import in.dishdash.common.redis.RateLimiter;
import in.dishdash.common.time.Times;
import in.dishdash.common.web.RequestContext;
import in.dishdash.identity.config.IdentityProperties;
import in.dishdash.identity.session.PasswordResetToken;
import in.dishdash.identity.session.PasswordResetTokenRepository;
import in.dishdash.identity.session.SessionService;
import in.dishdash.identity.session.TokenPair;
import in.dishdash.identity.user.UserAccount;
import in.dishdash.identity.user.UserRepository;
import in.dishdash.identity.user.UserService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Admin sign-in: email, password and (when enabled) an authenticator code. */
@Slf4j
@Service
public class AdminAuthService {
    private final IdentityProperties config;
    private final UserRepository users;
    private final PasswordResetTokenRepository resets;
    private final SessionService sessions;
    private final Audit audit;
    private final NotificationClient notifications;
    private final RateLimiter limiter;
    private final PasswordEncoder passwords;
    private final Encryptor encryptor;
    private final Clock clock;
    /** Checked when the account does not exist, so response time does not reveal which emails are real. */
    private final String dummyHash;

    public AdminAuthService(
            IdentityProperties config,
            UserRepository users,
            PasswordResetTokenRepository resets,
            SessionService sessions,
            Audit audit,
            NotificationClient notifications,
            RateLimiter limiter,
            PasswordEncoder passwords,
            Encryptor encryptor,
            Clock clock) {
        this.config = config;
        this.users = users;
        this.resets = resets;
        this.sessions = sessions;
        this.audit = audit;
        this.notifications = notifications;
        this.limiter = limiter;
        this.passwords = passwords;
        this.encryptor = encryptor;
        this.clock = clock;
        this.dummyHash = passwords.encode("dummy-password-for-timing");
    }

    public TokenPair login(String emailInput, String password, String totpCode, RequestContext ctx) {
        String email = UserService.normalizeEmail(emailInput);
        limiter.enforce("admin:login:" + email, 10, 900);
        limiter.enforce("admin:login:ip:" + (ctx.ip() == null ? "unknown" : ctx.ip()), 30, 900);
        Instant now = Times.now(clock);
        Supplier<AppException> invalid =
                () -> AppException.unauthorized("INVALID_CREDENTIALS", "Invalid email or password");

        UserAccount user = users.findByTypeAndEmail(UserType.ADMIN, email).orElse(null);
        if (user == null || user.getPasswordHash() == null || !user.isActive()) {
            passwords.matches(password, dummyHash);
            audit.record(AuditEntry.of("ANONYMOUS", null, "admin.login.failed", ctx)
                    .metadata(Map.of("email", email)));
            throw invalid.get();
        }
        if (user.isLocked(now))
            throw new AppException(
                    HttpStatus.LOCKED, "ACCOUNT_LOCKED", "Account temporarily locked, try again later");
        if (!passwords.matches(password, user.getPasswordHash())) {
            boolean lock = user.getFailedLoginCount() + 1 >= UserAccount.MAX_FAILED_LOGINS;
            users.recordLoginFailure(
                    user.getId(), lock ? now.plus(Duration.ofMinutes(UserAccount.LOCKOUT_MINUTES)) : null);
            audit.record(AuditEntry.admin(user.getId(), lock ? "admin.account.locked" : "admin.login.failed", ctx));
            throw invalid.get();
        }
        if (user.isTotpEnabled()) {
            if (totpCode == null) throw AppException.unauthorized("TOTP_REQUIRED", "Two-factor code required");
            if (!checkTotp(user, totpCode)) {
                users.recordLoginFailure(user.getId(), null);
                audit.record(AuditEntry.admin(user.getId(), "admin.login.totp_failed", ctx));
                throw AppException.unauthorized("INVALID_TOTP", "Invalid two-factor code");
            }
        }
        users.recordLoginSuccess(user.getId(), now);
        audit.record(AuditEntry.admin(user.getId(), "admin.login", ctx));
        return sessions.start(user, ctx);
    }

    public record TotpSetup(String secret, String otpauthUrl) {
        @Override
        public String toString() {
            return "TotpSetup[redacted]";
        }
    }

    /** Step 1 of enabling 2FA: makes and stores (encrypted) a secret, not yet active. */
    public TotpSetup setupTotp(UUID userId) {
        UserAccount user = requireAdmin(userId);
        if (user.isTotpEnabled())
            throw AppException.conflict("TOTP_ALREADY_ENABLED", "Two-factor is already enabled");
        String secret = Totp.generateSecret();
        users.setTotp(userId, encryptor.encrypt(secret), false);
        String label = user.getEmail() != null ? user.getEmail() : userId.toString();
        return new TotpSetup(secret, Totp.uri("DishDash Admin", label, secret));
    }

    /** Step 2: proves the authenticator works, then activates 2FA. */
    public void enableTotp(UUID userId, String code, RequestContext ctx) {
        UserAccount user = requireAdmin(userId);
        if (user.getTotpSecretEnc() == null)
            throw AppException.badRequest("TOTP_NOT_SETUP", "Start two-factor setup first");
        if (!checkTotp(user, code)) throw AppException.badRequest("INVALID_TOTP", "Invalid two-factor code");
        users.setTotp(userId, user.getTotpSecretEnc(), true);
        audit.record(AuditEntry.admin(userId, "admin.totp.enabled", ctx));
    }

    /** Always ends the same way, so callers cannot find out which emails are admins. */
    public void requestPasswordReset(String emailInput, RequestContext ctx) {
        String email = UserService.normalizeEmail(emailInput);
        if (!limiter.allow("admin:reset:" + email, 3, 3600)) return;
        UserAccount user = users.findByTypeAndEmail(UserType.ADMIN, email).orElse(null);
        if (user == null || !user.isActive()) return;
        String link = issueResetLink(user.getId(), Duration.ofHours(1));
        audit.record(AuditEntry.admin(user.getId(), "admin.password_reset.requested", ctx));
        try {
            notifications.sendEmail(new NotificationClient.Email(
                    email, "Reset your DishDash admin password", "Reset link (valid 1 hour): " + link));
        } catch (RuntimeException e) {
            log.error("A password reset email could not be sent: {}", e.getMessage());
        }
    }

    public String issueResetLink(UUID userId, Duration validFor) {
        String token = Hashes.randomToken();
        resets.save(new PasswordResetToken(
                userId, Hashes.sha256Hex(token), Times.now(clock).plus(validFor)));
        return config.adminWebUrl() + "/reset-password?token=" + token;
    }

    public void resetPassword(String token, String newPassword, RequestContext ctx) {
        List<String> problems = PasswordPolicy.problems(newPassword);
        if (!problems.isEmpty()) throw AppException.badRequest("WEAK_PASSWORD", "Password is too weak", problems);
        Instant now = Times.now(clock);
        PasswordResetToken t = resets.findByTokenHash(Hashes.sha256Hex(token))
                .filter(x -> resets.consume(x.getId(), now) == 1)
                .orElseThrow(() ->
                        AppException.badRequest("INVALID_RESET_TOKEN", "Reset link is invalid or expired"));
        users.setPasswordHash(t.getUserId(), passwords.encode(newPassword));
        sessions.logoutAll(t.getUserId());
        audit.record(AuditEntry.admin(t.getUserId(), "admin.password_reset.completed", ctx));
    }

    private UserAccount requireAdmin(UUID userId) {
        return users.findByIdAndType(userId, UserType.ADMIN).orElseThrow(AppException::forbidden);
    }

    private boolean checkTotp(UserAccount user, String code) {
        return user.getTotpSecretEnc() != null
                && Totp.verify(encryptor.decrypt(user.getTotpSecretEnc()), code, clock.millis());
    }
}
