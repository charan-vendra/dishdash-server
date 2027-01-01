package in.dishdash.identity;

import static in.dishdash.common.testing.Api.body;
import static org.assertj.core.api.Assertions.assertThat;

import in.dishdash.common.crypto.Encryptor;
import in.dishdash.common.testing.Api;
import in.dishdash.identity.admin.Totp;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

class AdminAuthIT extends IdentityTest {
    private static final String OPS = "ops@dishdash.test";

    @Autowired
    Encryptor encryptor;

    @BeforeEach
    void anAdmin() {
        admin(OPS, "SUPER_ADMIN");
    }

    @Test
    void signsInAndListsPermissions() {
        JsonNode login = adminLogin("OPS@dishdash.test", PASSWORD, null).expect(200).json();
        assertThat(login.path("user").path("type").asString()).isEqualTo("ADMIN");
        JsonNode me = api.as(login.path("accessToken").asString())
                .get("/api/v1/auth/me")
                .expect(200)
                .json();
        assertThat(me.path("email").asString()).isEqualTo(OPS);
        assertThat(me.path("permissions").size()).isEqualTo(35);
        assertThat(audited("admin.login")).hasSize(1);
    }

    @Test
    void doesNotRevealWhichEmailsExist() {
        JsonNode unknown = adminLogin("nobody@dishdash.test", PASSWORD, null)
                .expect(401, "INVALID_CREDENTIALS")
                .json();
        JsonNode wrong = adminLogin(OPS, "wrong-password-123", null)
                .expect(401, "INVALID_CREDENTIALS")
                .json();
        assertThat(unknown.path("error").path("message")).isEqualTo(wrong.path("error").path("message"));
        assertThat(audited("admin.login.failed")).hasSize(2);
        assertThat(published("audit.recorded").toString()).doesNotContain(PASSWORD, "wrong-password");
    }

    @Test
    void locksAfterFiveFailures() {
        for (int i = 0; i < 5; i++) adminLogin(OPS, "wrong-password-" + i, null).expect(401);
        adminLogin(OPS, PASSWORD, null).expect(423, "ACCOUNT_LOCKED");
        clock.advance(Duration.ofMinutes(16));
        adminLogin(OPS, PASSWORD, null).expect(200);
    }

    @Test
    void suspendedAdminsCannotSignIn() {
        suspend(admin("gone@dishdash.test", "SUPER_ADMIN").getId().toString());
        adminLogin("gone@dishdash.test", PASSWORD, null).expect(401, "INVALID_CREDENTIALS");
    }

    @Test
    void aSuspendedAdminLosesAccessWithinTenSeconds() {
        var a = admin("root@dishdash.test", "SUPER_ADMIN");
        String t = token(a);
        api.as(t).get("/api/v1/admin/staff").expect(200);
        suspend(a.getId().toString());
        clock.advance(Duration.ofSeconds(11));
        api.as(t).get("/api/v1/admin/staff").expect(403, "ACCOUNT_INACTIVE");
    }

    @Test
    void twoFactor() {
        String t = adminLogin(OPS, PASSWORD, null).expect(200).json().path("accessToken").asString();
        String enable = "/api/v1/admin/auth/2fa/enable";
        api.as(t).post(enable, body("code", "000000")).expect(400, "TOTP_NOT_SETUP");
        JsonNode setup = api.as(t).post("/api/v1/admin/auth/2fa/setup").expect(200).json();
        String secret = setup.path("secret").asString();
        assertThat(setup.path("otpauthUrl").asString()).contains(secret);
        String code = Totp.code(secret, clock.millis());
        api.as(t).post(enable, body("code", code.equals("000000") ? "000001" : "000000"))
                .expect(400, "INVALID_TOTP");
        api.as(t).post(enable, body("code", code)).expect(204);
        api.as(t).post("/api/v1/admin/auth/2fa/setup").expect(409, "TOTP_ALREADY_ENABLED");

        adminLogin(OPS, PASSWORD, null).expect(401, "TOTP_REQUIRED");
        adminLogin(OPS, PASSWORD, code.equals("000000") ? "000001" : "000000").expect(401, "INVALID_TOTP");
        adminLogin(OPS, PASSWORD, Totp.code(secret, clock.millis())).expect(200);

        String stored = db.sql("SELECT totp_secret_enc FROM identity.users WHERE email = :e")
                .param("e", OPS)
                .query(String.class)
                .single();
        assertThat(stored).doesNotContain(secret);
        assertThat(encryptor.decrypt(stored)).isEqualTo(secret);
    }

    private Api.Response requestReset(String email) {
        return api.post("/api/v1/admin/auth/password-reset/request", body("email", email));
    }

    private Api.Response confirm(String token, String password) {
        return api.post(
                "/api/v1/admin/auth/password-reset/confirm", body("token", token, "newPassword", password));
    }

    private String tokenFromEmail() {
        Matcher m = Pattern.compile("token=([\\w-]+)").matcher(emails.getLast().text());
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    @Test
    void resetsAPasswordOnceAndEndsSessions() {
        JsonNode session = adminLogin(OPS, PASSWORD, null).expect(200).json();
        requestReset(OPS).expect(202);
        String token = tokenFromEmail();
        confirm(token, "short").expect(400, "WEAK_PASSWORD");
        confirm(token, "a-brand-new-passphrase-42").expect(204);
        confirm(token, "another-passphrase-4242").expect(400, "INVALID_RESET_TOKEN");
        api.post("/api/v1/auth/refresh", body("refreshToken", session.path("refreshToken").asString()))
                .expect(401);
        adminLogin(OPS, PASSWORD, null).expect(401);
        adminLogin(OPS, "a-brand-new-passphrase-42", null).expect(200);
    }

    @Test
    void resetAnswersTheSameForUnknownEmailsAndExpires() {
        assertThat(requestReset("nobody@dishdash.test").expect(202).text()).isEmpty();
        assertThat(emails).isEmpty();
        assertThat(requestReset(OPS).expect(202).text()).isEmpty();
        clock.advance(Duration.ofMinutes(61));
        confirm(tokenFromEmail(), "a-brand-new-passphrase-42").expect(400, "INVALID_RESET_TOKEN");
    }

    @Test
    void sendsAtMostThreeResetsAnHour() {
        for (int i = 0; i < 4; i++) requestReset(OPS).expect(202);
        assertThat(count("identity.password_reset_tokens")).isEqualTo(3);
    }
}
