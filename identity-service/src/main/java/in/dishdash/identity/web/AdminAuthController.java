package in.dishdash.identity.web;

import in.dishdash.common.auth.AdminOnly;
import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.auth.Throttle;
import in.dishdash.common.web.EmailAddress;
import in.dishdash.common.web.RequestContext;
import in.dishdash.identity.admin.AdminAuthService;
import in.dishdash.identity.session.TokenPair;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/auth")
@RequiredArgsConstructor
public class AdminAuthController {
    record Login(
            @NotNull @EmailAddress String email,
            @NotEmpty @Size(max = 128) String password,
            @Size(min = 6, max = 6) String totpCode) {
        @Override
        public String toString() {
            return "Login[redacted]";
        }
    }

    record TotpCode(@NotNull @Size(min = 6, max = 6) String code) {}

    record ResetRequest(@NotNull @EmailAddress String email) {}

    record ResetConfirm(@NotNull @Size(max = 200) String token, @NotNull @Size(max = 128) String newPassword) {
        @Override
        public String toString() {
            return "ResetConfirm[redacted]";
        }
    }

    private final AdminAuthService auth;

    @Throttle(10)
    @PostMapping("/login")
    TokenPair login(@Valid @RequestBody Login dto, RequestContext ctx) {
        return auth.login(dto.email, dto.password, dto.totpCode, ctx);
    }

    @AdminOnly
    @PostMapping("/2fa/setup")
    AdminAuthService.TotpSetup setupTotp(AuthenticatedUser user) {
        return auth.setupTotp(user.id());
    }

    @AdminOnly
    @PostMapping("/2fa/enable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void enableTotp(AuthenticatedUser user, @Valid @RequestBody TotpCode dto, RequestContext ctx) {
        auth.enableTotp(user.id(), dto.code, ctx);
    }

    /** Always accepted; the answer does not say whether the email exists. */
    @Throttle(5)
    @PostMapping("/password-reset/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void requestReset(@Valid @RequestBody ResetRequest dto, RequestContext ctx) {
        auth.requestPasswordReset(dto.email, ctx);
    }

    @Throttle(10)
    @PostMapping("/password-reset/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void confirmReset(@Valid @RequestBody ResetConfirm dto, RequestContext ctx) {
        auth.resetPassword(dto.token, dto.newPassword, ctx);
    }
}
