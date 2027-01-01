package in.dishdash.identity;

import static in.dishdash.common.testing.Api.body;
import static org.assertj.core.api.Assertions.assertThat;

import in.dishdash.common.testing.Api;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class OtpAuthIT extends IdentityTest {
    private Api.Response request(String phone, String type) {
        return api.post("/api/v1/auth/otp/request", body("phone", phone, "userType", type));
    }

    private Api.Response request() {
        return request("9848022338", "CUSTOMER");
    }

    private Api.Response verify(String code) {
        return api.post(
                "/api/v1/auth/otp/verify", body("phone", "+91 9848022338", "userType", "CUSTOMER", "code", code));
    }

    @Test
    void completesALoginAndNormalisesThePhone() {
        JsonNode asked = request("98480 22338", "CUSTOMER").expect(202).json();
        assertThat(asked.path("expiresInSeconds").asInt()).isEqualTo(300);
        assertThat(sms.getFirst().phone()).isEqualTo("+919848022338");

        JsonNode login = verify(lastOtp()).expect(200).json();
        assertThat(login.path("tokenType").asString()).isEqualTo("Bearer");
        assertThat(login.path("expiresIn").asInt()).isEqualTo(900);
        assertThat(login.path("isNewUser").asBoolean()).isTrue();
        assertThat(login.path("user").path("type").asString()).isEqualTo("CUSTOMER");
        assertThat(login.path("user").path("name").isNull()).isTrue();

        JsonNode me = api.as(login.path("accessToken").asString())
                .get("/api/v1/auth/me")
                .expect(200)
                .json();
        assertThat(me.path("phone").asString()).isEqualTo("+919848022338");
        assertThat(me.has("permissions")).isFalse();
    }

    @Test
    void announcesANewUserOnce() {
        JsonNode first = login();
        flushRedis();
        JsonNode second = login();
        assertThat(second.path("isNewUser").asBoolean()).isFalse();
        assertThat(second.path("user").path("id")).isEqualTo(first.path("user").path("id"));
        assertThat(published("identity.user.registered")).hasSize(1);
        assertThat(count("identity.users")).isEqualTo(1);
    }

    @Test
    void storesTheCodeOnlyAsAHash() {
        request().expect(202);
        String hash = db.sql("SELECT code_hash FROM identity.otp_challenges").query(String.class).single();
        assertThat(hash).matches("^[0-9a-f]{64}$").doesNotContain(lastOtp());
    }

    @Test
    void aWrongCodeIsRefusedAndTheRightOneStillWorksOnce() {
        request().expect(202);
        String code = lastOtp();
        verify(wrong(code)).expect(401, "INVALID_OTP");
        verify(code).expect(200);
        verify(code).expect(401, "INVALID_OTP");
    }

    @Test
    void fiveWrongAttemptsEndTheCode() {
        request().expect(202);
        for (int i = 0; i < 5; i++) verify(wrong(lastOtp())).expect(401);
        verify(lastOtp()).expect(401);
    }

    @Test
    void onlyOneOfTwoSimultaneousVerificationsSucceeds() {
        request().expect(202);
        String code = lastOtp();
        List<Integer> r = together(() -> verify(code).status(), () -> verify(code).status());
        assertThat(r).containsExactlyInAnyOrder(200, 401);
        assertThat(count("identity.users")).isEqualTo(1);
    }

    @Test
    void codesExpire() {
        request().expect(202);
        clock.advance(Duration.ofSeconds(301));
        verify(lastOtp()).expect(401, "INVALID_OTP");
    }

    @Test
    void limitsHowOftenCodesAreSent() {
        request().expect(202);
        request().expect(429, "OTP_COOLDOWN");
        assertThat(sms).hasSize(1);
    }

    @Test
    void validatesInput() {
        request("12345", "CUSTOMER").expect(400, "INVALID_PHONE");
        request("9848022338", "ADMIN").expect(400, "VALIDATION_ERROR");
        api.post(
                        "/api/v1/auth/otp/request",
                        body("phone", "9848022338", "userType", "CUSTOMER", "isAdmin", true))
                .expect(400, "VALIDATION_ERROR");
        api.post("/api/v1/auth/otp/request", body("phone", 9848022338L, "userType", "CUSTOMER"))
                .expect(400, "VALIDATION_ERROR");
        api.post("/api/v1/auth/otp/request", "{not json").expect(400);
    }

    @Test
    void suspendedAccountsCannotSignIn() {
        String id = login().path("user").path("id").asString();
        suspend(id);
        flushRedis();
        request().expect(202);
        verify(lastOtp()).expect(403, "ACCOUNT_INACTIVE");
    }

    @Test
    void onePhoneMayHaveOneAccountPerType() {
        JsonNode customer = login("9848022338", "CUSTOMER");
        flushRedis();
        JsonNode partner = login("9848022338", "DELIVERY_PARTNER");
        assertThat(partner.path("user").path("id")).isNotEqualTo(customer.path("user").path("id"));
    }

    @Test
    void theApiThrottlesPerAddress() {
        for (int i = 0; i < 5; i++) request("12345", "CUSTOMER").expect(400);
        request("12345", "CUSTOMER").expect(429, "RATE_LIMITED");
    }

    private static String wrong(String code) {
        return code.equals("111111") ? "222222" : "111111";
    }
}
