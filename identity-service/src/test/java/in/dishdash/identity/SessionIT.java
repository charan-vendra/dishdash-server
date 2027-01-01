package in.dishdash.identity;

import static in.dishdash.common.testing.Api.body;
import static org.assertj.core.api.Assertions.assertThat;

import in.dishdash.common.auth.UserType;
import in.dishdash.common.testing.Api;
import in.dishdash.common.testing.TestAuth;
import in.dishdash.identity.session.SessionService;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

class SessionIT extends IdentityTest {
    @Autowired
    SessionService sessions;

    private Api.Response refresh(JsonNode login) {
        return refresh(login.path("refreshToken").asString());
    }

    private Api.Response refresh(String token) {
        return api.post("/api/v1/auth/refresh", body("refreshToken", token));
    }

    @Test
    void rotatesTheRefreshToken() {
        JsonNode login = login();
        JsonNode next = refresh(login).expect(200).json();
        assertThat(next.path("refreshToken")).isNotEqualTo(login.path("refreshToken"));
        assertThat(next.has("isNewUser")).isFalse();
        api.as(next.path("accessToken").asString()).get("/api/v1/auth/me").expect(200);
        assertThat(db.sql("SELECT token_hash FROM identity.refresh_tokens").query(String.class).list())
                .hasSize(2)
                .allMatch(h -> h.matches("^[0-9a-f]{64}$"));
    }

    /** The apps often still attach the expired access token to the refresh call. */
    @Test
    void refreshIgnoresAStaleAccessToken() {
        JsonNode login = login();
        api.as("not-a-valid-token")
                .post("/api/v1/auth/refresh", body("refreshToken", login.path("refreshToken").asString()))
                .expect(200);
    }

    @Test
    void reuseOfAnOldTokenEndsTheSession() {
        JsonNode login = login();
        JsonNode next = refresh(login).expect(200).json();
        refresh(login).expect(401, "REFRESH_TOKEN_REUSED");
        refresh(next).expect(401, "REFRESH_TOKEN_REUSED");
    }

    @Test
    void onlyOneOfTwoSimultaneousRefreshesWins() {
        JsonNode login = login();
        List<Integer> r = together(() -> refresh(login).status(), () -> refresh(login).status());
        assertThat(r).containsExactlyInAnyOrder(200, 401);
    }

    @Test
    void refusesUnknownAndExpiredTokens() {
        refresh("definitely-not-a-token").expect(401, "INVALID_REFRESH_TOKEN");
        refresh("").expect(400, "VALIDATION_ERROR");
        JsonNode login = login();
        clock.advance(Duration.ofDays(31));
        refresh(login).expect(401, "REFRESH_TOKEN_EXPIRED");
    }

    @Test
    void logoutEndsTheSession() {
        JsonNode login = login();
        api.as(login.path("accessToken").asString()).post("/api/v1/auth/logout").expect(204);
        refresh(login).expect(401);
    }

    @Test
    void aSuspendedAccountCannotRefresh() {
        JsonNode login = login();
        suspend(login.path("user").path("id").asString());
        refresh(login).expect(401, "ACCOUNT_INACTIVE");
    }

    @Test
    void refusesTamperedForeignAndUnsignedAccessTokens() {
        JsonNode login = login();
        String token = login.path("accessToken").asString();
        String me = "/api/v1/auth/me";
        api.as(token.substring(0, token.length() - 6) + "abcdef").get(me).expect(401, "INVALID_TOKEN");
        api.as(TestAuth.token(UUID.randomUUID(), UserType.ADMIN)).get(me).expect(401, "INVALID_TOKEN");
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        String unsigned = b64.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8))
                + "." + token.split("\\.")[1] + ".";
        api.as(unsigned).get(me).expect(401, "INVALID_TOKEN");
        api.get(me).expect(401, "UNAUTHORIZED");
    }

    @Test
    void purgesWhatExpiredOverADayAgo() {
        login();
        clock.advance(Duration.ofDays(32));
        sessions.purgeExpired();
        assertThat(count("identity.refresh_tokens")).isZero();
        assertThat(count("identity.otp_challenges")).isZero();
    }

    @Test
    void publishesOnlyThePublicKey() {
        JsonNode key = api.get("/.well-known/jwks.json").expect(200).json().path("keys").get(0);
        assertThat(key.path("kty").asString()).isEqualTo("RSA");
        assertThat(key.has("d")).isFalse();
    }

    @Test
    void internalRoutesNeedAServiceToken() {
        JsonNode login = login();
        String path = "/internal/users/" + login.path("user").path("id").asString();
        api.get(path).expect(401);
        api.as(login.path("accessToken").asString()).get(path).expect(401);
        assertThat(api.internal().get(path).expect(200).json().path("phone").asString())
                .isEqualTo("+919848022338");
        api.internal().get("/internal/users/" + UUID.randomUUID()).expect(404, "USER_NOT_FOUND");
        api.get("/health/live").expect(200);
        api.get("/health/ready").expect(200);
        api.get("/api/v1/nope").expect(401);
        api.as(login.path("accessToken").asString()).get("/api/v1/nope").expect(404, "NOT_FOUND");
    }

    @Test
    void profile() {
        String t = login().path("accessToken").asString();
        String me = "/api/v1/auth/me";
        JsonNode saved = api.as(t)
                .patch(me, body("name", "  Ravi Kumar ", "email", "Ravi@Example.com"))
                .expect(200)
                .json();
        assertThat(saved.path("name").asString()).isEqualTo("Ravi Kumar");
        assertThat(saved.path("email").asString()).isEqualTo("ravi@example.com");

        JsonNode other = login("9000000002", "CUSTOMER");
        api.as(other.path("accessToken").asString())
                .patch(me, body("name", "Bhanu", "email", "ravi@example.com"))
                .expect(409, "EMAIL_IN_USE");

        assertThat(api.as(t).patch(me, body("name", "Ravi")).expect(200).json().path("email").isNull())
                .isTrue();
        api.as(t).patch(me, body()).expect(400, "VALIDATION_ERROR");
        api.as(t).patch(me, body("name", "R")).expect(400, "VALIDATION_ERROR");
        JsonNode bad = api.as(t)
                .patch(me, body("name", "Ravi", "email", "not-an-email"))
                .expect(400, "VALIDATION_ERROR")
                .json();
        assertThat(bad.path("error").path("details").get(0).asString()).isEqualTo("email must be an email");
        api.patch(me, body("name", "Ravi")).expect(401);
    }
}
