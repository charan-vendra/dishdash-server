package in.dishdash.identity.seed;

import in.dishdash.common.auth.Permissions;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.config.DishDashProperties;
import in.dishdash.common.demo.DemoOwners;
import in.dishdash.identity.config.IdentityProperties;
import in.dishdash.identity.staff.Role;
import in.dishdash.identity.staff.RoleRepository;
import in.dishdash.identity.user.UserAccount;
import in.dishdash.identity.user.UserRepository;
import in.dishdash.identity.user.UserService;
import java.util.HashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs at every start and changes nothing when there is nothing to do: brings the permission catalogue and system roles in
 * line with the code, and creates the first Super Admin when SEED_ADMIN_EMAIL and SEED_ADMIN_PASSWORD are set.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class Seeder implements ApplicationRunner {
    private final JdbcClient db;
    private final RoleRepository roles;
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final IdentityProperties config;
    private final DishDashProperties app;

    @Value("${dishdash.demo-seed:false}")
    private boolean demo;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        roles.lockStaffChanges(); // several replicas may start together
        Permissions.ALL.forEach((key, description) -> db.sql("""
                        INSERT INTO identity.permissions (key, description) VALUES (:key, :description)
                        ON CONFLICT (key) DO UPDATE SET description = excluded.description""")
                .param("key", key)
                .param("description", description)
                .update());
        for (Permissions.RoleDefinition def : Permissions.SYSTEM_ROLES) {
            Role role = roles.findByKey(def.key()).orElseGet(() -> new Role(def.key(), def.name()));
            role.setName(def.name());
            role.setDescription(def.description());
            role.setSystem(true);
            Set<String> wanted = new HashSet<>(def.permissions());
            if (!role.getPermissions().equals(wanted)) role.setPermissions(wanted);
            roles.save(role);
        }
        roles.flush();
        log.info("Seeded {} permissions and {} roles", Permissions.ALL.size(), Permissions.SYSTEM_ROLES.size());
        seedAdmin();
        if (demo) seedDemoOwners();
    }

    private void seedAdmin() {
        String email = config.seedAdminEmail();
        String password = config.seedAdminPassword();
        if (email == null || email.isBlank() || password == null || password.isBlank()) return;
        email = UserService.normalizeEmail(email);
        if (users.findByTypeAndEmail(UserType.ADMIN, email).isPresent()) return;
        UserAccount admin = new UserAccount(UserType.ADMIN);
        admin.setEmail(email);
        admin.setName("Super Admin");
        admin.setPasswordHash(passwords.encode(password));
        admin.setRoles(new HashSet<>(Set.of(roles.findByKey(Role.SUPER_ADMIN).orElseThrow())));
        users.save(admin);
        log.info("Created the first Super Admin");
    }

    /** Owners of the demo restaurants (restaurant-service creates the restaurants with the same ids). */
    private void seedDemoOwners() {
        DemoOwners.refuseInProduction(app);
        DemoOwners.ALL.forEach(o -> {
            if (users.findByTypeAndPhone(UserType.RESTAURANT_STAFF, o.phone()).isPresent()) return;
            UserAccount owner = new UserAccount(o.id(), UserType.RESTAURANT_STAFF);
            owner.setPhone(o.phone());
            owner.setName(o.restaurant() + " owner");
            users.save(owner);
        });
    }
}
