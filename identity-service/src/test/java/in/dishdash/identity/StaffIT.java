package in.dishdash.identity;

import static in.dishdash.common.testing.Api.body;
import static org.assertj.core.api.Assertions.assertThat;

import in.dishdash.common.auth.Permissions;
import in.dishdash.common.testing.Api;
import in.dishdash.identity.staff.Role;
import in.dishdash.identity.user.UserAccount;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class StaffIT extends IdentityTest {
    private static final String STAFF = "/api/v1/admin/staff";

    private void role(String key, Set<String> permissions) {
        Role r = new Role(key, key);
        r.setPermissions(permissions);
        roles.save(r);
    }

    @BeforeEach
    void testRoles() {
        role("TEST_MANAGER", Set.of("admin_staff.view", "admin_staff.manage"));
        role("TEST_VIEWER", Set.of("admin_staff.view"));
        role("TEST_ALL", Set.copyOf(Permissions.ALL.keySet()));
    }

    @AfterEach
    void removeTestRoles() {
        db.sql("DELETE FROM identity.roles WHERE key LIKE 'TEST_%'").update();
    }

    private Api.Response invite(String token, String email, String... roleKeys) {
        return api.as(token).post(STAFF, body("email", email, "name", "Asha Rao", "roleKeys", List.of(roleKeys)));
    }

    private static String at(UserAccount u, String action) {
        return STAFF + "/" + u.getId() + "/" + action;
    }

    @Test
    void needsPermissions() {
        String ops = adminToken("OPERATIONS_ADMIN");
        api.as(ops).get(STAFF).expect(403, "MISSING_PERMISSION");
        api.as(ops).get("/api/v1/admin/roles").expect(403);
        String viewer = adminToken("TEST_VIEWER");
        api.as(viewer).get(STAFF).expect(200);
        invite(viewer, "x@dishdash.test", "TEST_VIEWER").expect(403);
        api.as(login().path("accessToken").asString()).get(STAFF).expect(403, "FORBIDDEN");
    }

    @Test
    void listsStaffAndRoles() {
        String boss = adminToken("SUPER_ADMIN");
        JsonNode staff = api.as(boss).get(STAFF + "?search=SUPER_&page=1").expect(200).json();
        assertThat(staff.path("total").asInt()).isEqualTo(1);
        assertThat(staff.path("items").get(0).path("passwordSet").asBoolean()).isTrue();
        assertThat(staff.path("items").get(0).path("roles").get(0).path("key").asString()).isEqualTo("SUPER_ADMIN");
        JsonNode list = api.as(boss).get("/api/v1/admin/roles").expect(200).json();
        assertThat(list.size()).isEqualTo(10);
        assertThat(list.valueStream()
                        .filter(r -> r.path("key").asString().equals("SUPER_ADMIN"))
                        .findFirst()
                        .orElseThrow()
                        .path("memberCount")
                        .asInt())
                .isEqualTo(1);
        api.as(boss).get(STAFF + "?pageSize=1000").expect(400, "VALIDATION_ERROR");
        api.as(boss).get(STAFF + "?page=0").expect(400, "VALIDATION_ERROR");
        api.as(boss).get(STAFF + "?nope=1").expect(400, "VALIDATION_ERROR");
        api.as(boss).get(STAFF + "?status=DISABLED").expect(400, "VALIDATION_ERROR");
        api.as(boss).get(STAFF + "/not-a-uuid").expect(400);
    }

    @Test
    void anInvitedAdminSetsAPasswordAndSignsIn() {
        String boss = adminToken("SUPER_ADMIN");
        JsonNode r = invite(boss, "Asha@Dishdash.Test", "OPERATIONS_ADMIN").expect(201).json();
        assertThat(r.path("member").path("email").asString()).isEqualTo("asha@dishdash.test");
        assertThat(r.path("member").path("passwordSet").asBoolean()).isFalse();
        String token = r.path("setupLink").asString().split("token=")[1];
        adminLogin("asha@dishdash.test", PASSWORD, null).expect(401);
        api.post(
                        "/api/v1/admin/auth/password-reset/confirm",
                        body("token", token, "newPassword", "another-long-passphrase-42"))
                .expect(204);
        adminLogin("asha@dishdash.test", "another-long-passphrase-42", null).expect(200);
        assertThat(audited("admin_staff.invited")).hasSize(1);
        assertThat(published("audit.recorded").toString()).doesNotContain(token);

        invite(boss, "ASHA@dishdash.test", "OPERATIONS_ADMIN").expect(409, "EMAIL_IN_USE");
        JsonNode unknown = invite(boss, "new@dishdash.test", "NOPE").expect(400, "UNKNOWN_ROLE").json();
        assertThat(unknown.path("error").path("details").get(0).asString()).isEqualTo("NOPE");
        invite(boss, "new@dishdash.test").expect(400, "VALIDATION_ERROR");
    }

    @Test
    void stopsPrivilegeEscalation() {
        String manager = adminToken("TEST_MANAGER");
        UserAccount boss = admin("boss@dishdash.test", "SUPER_ADMIN");
        invite(manager, "sneaky@dishdash.test", "SUPER_ADMIN").expect(403, "ROLE_NOT_GRANTABLE");
        api.as(manager).post(at(boss, "suspend")).expect(403, "ROLE_NOT_GRANTABLE");
        api.as(manager).post(at(boss, "reset-2fa")).expect(403, "ROLE_NOT_GRANTABLE");
        api.as(manager).put(at(boss, "roles"), body("roleKeys", List.of("TEST_VIEWER"))).expect(403);
        invite(manager, "viewer2@dishdash.test", "TEST_VIEWER").expect(201);
    }

    @Test
    void nobodyChangesTheirOwnAccess() {
        UserAccount boss = admin("boss@dishdash.test", "SUPER_ADMIN");
        String t = token(boss);
        api.as(t).post(at(boss, "suspend")).expect(409, "CANNOT_MODIFY_SELF");
        api.as(t).post(at(boss, "reset-2fa")).expect(409, "CANNOT_MODIFY_SELF");
        api.as(t).put(at(boss, "roles"), body("roleKeys", List.of("OPERATIONS_ADMIN")))
                .expect(409, "CANNOT_MODIFY_SELF");
    }

    @Test
    void suspendsAtOnceAndReactivates() {
        String boss = adminToken("SUPER_ADMIN");
        UserAccount viewer = admin("viewer@dishdash.test", "TEST_VIEWER");
        String t = token(viewer);
        api.as(t).get(STAFF).expect(200);
        assertThat(api.as(boss).post(at(viewer, "suspend")).expect(200).json().path("status").asString())
                .isEqualTo("SUSPENDED");
        api.as(t).get(STAFF).expect(403, "ACCOUNT_INACTIVE");
        adminLogin("viewer@dishdash.test", PASSWORD, null).expect(401);
        api.as(boss).post(at(viewer, "suspend")).expect(409, "INVALID_STATE");
        api.as(boss).post(at(viewer, "reactivate")).expect(200);
        adminLogin("viewer@dishdash.test", PASSWORD, null).expect(200);
        assertThat(audited("admin_staff."))
                .extracting(e -> e.path("action").asString())
                .containsExactly("admin_staff.suspended", "admin_staff.reactivated");
    }

    @Test
    void changesRoles() {
        String boss = adminToken("SUPER_ADMIN");
        UserAccount other = admin("ops@dishdash.test", "OPERATIONS_ADMIN");
        String t = token(other);
        api.as(t).get(STAFF).expect(403);
        JsonNode r = api.as(boss)
                .put(at(other, "roles"), body("roleKeys", List.of("TEST_VIEWER")))
                .expect(200)
                .json();
        assertThat(r.path("roles").size()).isEqualTo(1);
        api.as(t).get(STAFF).expect(200);
        JsonNode entry = audited("admin_staff.roles_changed").getFirst();
        assertThat(entry.path("before").path("roles").get(0).asString()).isEqualTo("OPERATIONS_ADMIN");
        assertThat(entry.path("after").path("roles").get(0).asString()).isEqualTo("TEST_VIEWER");
    }

    @Test
    void resetsTwoFactor() {
        String boss = adminToken("SUPER_ADMIN");
        UserAccount other = admin("ops@dishdash.test", "OPERATIONS_ADMIN");
        api.as(boss).post(at(other, "reset-2fa")).expect(409, "TOTP_NOT_ENABLED");
        users.setTotp(other.getId(), "x", true);
        assertThat(api.as(boss).post(at(other, "reset-2fa")).expect(200).json().path("totpEnabled").asBoolean())
                .isFalse();
    }

    @Test
    void theLastSuperAdminSurvivesParallelRequests() {
        UserAccount a = admin("a@dishdash.test", "SUPER_ADMIN");
        UserAccount b = admin("b@dishdash.test", "SUPER_ADMIN");
        String c = adminToken("TEST_ALL");
        var demotion = body("roleKeys", List.of("OPERATIONS_ADMIN"));
        List<Api.Response> r = together(
                () -> api.as(c).put(at(a, "roles"), demotion), () -> api.as(c).put(at(b, "roles"), demotion));
        assertThat(r).extracting(Api.Response::status).containsExactlyInAnyOrder(200, 409);
        UserAccount survivor = r.get(0).status() == 409 ? a : b;
        api.as(c).post(at(survivor, "suspend")).expect(409, "LAST_SUPER_ADMIN");
    }

    @Test
    void customers() {
        String support = adminToken("CUSTOMER_SUPPORT_ADMIN");
        String url = "/api/v1/admin/customers";
        JsonNode login = login();
        String id = login.path("user").path("id").asString();
        login("9000000003", "DELIVERY_PARTNER");
        assertThat(api.as(support).get(url).expect(200).json().path("total").asInt()).isEqualTo(1);
        assertThat(api.as(support).get(url + "?search=98480%2022338").expect(200).json().path("total").asInt())
                .isEqualTo(1);
        assertThat(api.as(support).get(url + "?search=nobody").expect(200).json().path("total").asInt())
                .isZero();
        api.as(support).get(url + "/" + UUID.randomUUID()).expect(404, "CUSTOMER_NOT_FOUND");
        api.as(adminToken("MARKETING_ADMIN"))
                .post(url + "/" + id + "/suspend", body("reason", "abusive behaviour"))
                .expect(403);
        api.as(adminToken("FINANCE_ADMIN")).get(url).expect(403);

        api.as(support).post(url + "/" + id + "/suspend", body("reason", "no")).expect(400);
        var reason = body("reason", "Repeated fake orders");
        assertThat(api.as(support).post(url + "/" + id + "/suspend", reason).expect(200).json().path("status").asString())
                .isEqualTo("SUSPENDED");
        api.post("/api/v1/auth/refresh", body("refreshToken", login.path("refreshToken").asString()))
                .expect(401);
        api.as(support).post(url + "/" + id + "/suspend", reason).expect(409, "INVALID_STATE");
        api.as(support).post(url + "/" + id + "/reactivate").expect(200);
        assertThat(audited("customer.")).hasSize(2);
        assertThat(audited("customer.suspended").getFirst().path("after").path("reason").asString())
                .isEqualTo("Repeated fake orders");
    }

    @Test
    void anotherServiceSeesCurrentPermissions() {
        UserAccount a = admin("a@dishdash.test", "TEST_VIEWER");
        String path = "/internal/users/" + a.getId() + "/admin-access";
        JsonNode r = api.internal().get(path).expect(200).json();
        assertThat(r.path("active").asBoolean()).isTrue();
        assertThat(r.path("permissions").get(0).asString()).isEqualTo("admin_staff.view");
        suspend(a.getId().toString());
        assertThat(api.internal().get(path).json().path("active").asBoolean()).isFalse();
        clock.advance(Duration.ofSeconds(1));
    }
}
