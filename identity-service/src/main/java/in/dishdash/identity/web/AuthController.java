package in.dishdash.identity.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.auth.Throttle;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.clients.IdentityClient.UserSummary;
import in.dishdash.common.web.EmailAddress;
import in.dishdash.common.web.RequestContext;
import in.dishdash.identity.access.AccessService;
import in.dishdash.identity.session.OtpAuthService;
import in.dishdash.identity.session.SessionService;
import in.dishdash.identity.session.TokenPair;
import in.dishdash.identity.user.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {
    /** Account types that sign in with a code. Admins do not. */
    enum OtpUserType {
        CUSTOMER,
        DELIVERY_PARTNER,
        RESTAURANT_STAFF;

        UserType type() {
            return UserType.valueOf(name());
        }
    }

    record RequestOtp(@NotNull @Size(max = 20) String phone, @NotNull OtpUserType userType) {}

    record OtpRequested(int expiresInSeconds) {}

    record VerifyOtp(
            @NotNull @Size(max = 20) String phone,
            @NotNull OtpUserType userType,
            @NotNull @Size(min = 6, max = 6) String code) {}

    record Refresh(@NotEmpty @Size(max = 200) String refreshToken) {}

    record UpdateProfile(
            @NotNull @Size(min = 2, max = 80) String name, @EmailAddress @Size(max = 120) String email) {}

    record Me(
            UUID id,
            UserType type,
            String name,
            String email,
            String phone,
            boolean totpEnabled,
            @JsonInclude(JsonInclude.Include.NON_NULL) Set<String> permissions) {}

    private final OtpAuthService otp;
    private final SessionService sessions;
    private final AccessService access;
    private final UserService users;

    @Throttle(5)
    @PostMapping("/otp/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    OtpRequested requestOtp(@Valid @RequestBody RequestOtp dto) {
        return new OtpRequested(otp.request(dto.phone, dto.userType.type()));
    }

    @Throttle(10)
    @PostMapping("/otp/verify")
    TokenPair verifyOtp(@Valid @RequestBody VerifyOtp dto, RequestContext ctx) {
        return otp.verify(dto.phone, dto.userType.type(), dto.code, ctx);
    }

    @Throttle(20)
    @PostMapping("/refresh")
    TokenPair refresh(@Valid @RequestBody Refresh dto, RequestContext ctx) {
        return sessions.refresh(dto.refreshToken, ctx);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(AuthenticatedUser user) {
        sessions.logout(user.sessionId());
    }

    @PatchMapping("/me")
    Me updateMe(AuthenticatedUser user, @Valid @RequestBody UpdateProfile dto) {
        return me(user, users.updateProfile(user.id(), dto.name, dto.email));
    }

    @GetMapping("/me")
    Me me(AuthenticatedUser user) {
        return me(user, users.summary(user.id()));
    }

    private Me me(AuthenticatedUser user, UserSummary u) {
        return new Me(
                user.id(),
                user.type(),
                u.name(),
                u.email(),
                u.phone(),
                u.totpEnabled(),
                user.type() == UserType.ADMIN ? access.get(user.id()).permissions() : null);
    }
}
