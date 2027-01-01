package in.dishdash.identity;

import static in.dishdash.common.testing.Api.body;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import in.dishdash.common.auth.UserType;
import in.dishdash.common.clients.NotificationClient;
import in.dishdash.common.testing.Api;
import in.dishdash.common.testing.ServiceTest;
import in.dishdash.identity.access.AccessService;
import in.dishdash.identity.staff.Role;
import in.dishdash.identity.staff.RoleRepository;
import in.dishdash.identity.user.UserAccount;
import in.dishdash.identity.user.UserRepository;
import in.dishdash.identity.user.UserStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;

abstract class IdentityTest extends ServiceTest {
    static final String PASSWORD = "correct-horse-battery-9";

    @MockitoBean
    NotificationClient notifications;

    final List<NotificationClient.Otp> sms = new ArrayList<>();
    final List<NotificationClient.Email> emails = new ArrayList<>();

    @Autowired
    UserRepository users;

    @Autowired
    RoleRepository roles;

    @Autowired
    PasswordEncoder passwords;

    @Autowired
    AccessService access;

    @Override
    protected List<String> keepTables() {
        return List.of("identity.roles", "identity.permissions", "identity.role_permissions", "identity.users",
                "identity.user_roles", "identity.refresh_tokens", "identity.password_reset_tokens");
    }

    @BeforeEach
    void setUp() {
        // users is referenced by kept tables' rows, so it is emptied with DELETE (cascades to roles and tokens of users).
        db.sql("DELETE FROM identity.users").update();
        doAnswer(i -> sms.add(i.getArgument(0))).when(notifications).sendOtp(any());
        doAnswer(i -> emails.add(i.getArgument(0))).when(notifications).sendEmail(any());
    }

    String lastOtp() {
        return sms.getLast().code();
    }

    JsonNode login(String phone, String type) {
        api.post("/api/v1/auth/otp/request", body("phone", phone, "userType", type)).expect(202);
        return api.post("/api/v1/auth/otp/verify", body("phone", phone, "userType", type, "code", lastOtp()))
                .expect(200)
                .json();
    }

    JsonNode login() {
        return login("9848022338", "CUSTOMER");
    }

    UserAccount admin(String email, String roleKey) {
        UserAccount u = new UserAccount(UserType.ADMIN);
        u.setEmail(email);
        u.setName(roleKey);
        u.setPasswordHash(passwords.encode(PASSWORD));
        u.setRoles(Set.<Role>of(roles.findByKey(roleKey).orElseThrow()));
        return users.save(u);
    }

    Api.Response adminLogin(String email, String password, String totp) {
        return api.post("/api/v1/admin/auth/login", body("email", email, "password", password, "totpCode", totp));
    }

    String token(UserAccount admin) {
        return adminLogin(admin.getEmail(), PASSWORD, null).expect(200).json().path("accessToken").asString();
    }

    String adminToken(String roleKey) {
        return token(admin(roleKey.toLowerCase() + "@dishdash.test", roleKey));
    }

    void suspend(String id) {
        users.changeStatus(
                java.util.UUID.fromString(id),
                users.findById(java.util.UUID.fromString(id)).orElseThrow().getType(),
                UserStatus.ACTIVE,
                UserStatus.SUSPENDED);
    }
}
