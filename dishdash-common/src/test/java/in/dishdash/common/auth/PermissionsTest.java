package in.dishdash.common.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class PermissionsTest {
    private static List<String> of(String role) {
        return Permissions.SYSTEM_ROLES.stream()
                .filter(r -> r.key().equals(role))
                .findFirst()
                .orElseThrow()
                .permissions();
    }

    @Test
    void onlySuperAdminHoldsEverything() {
        assertThat(Permissions.SYSTEM_ROLES)
                .filteredOn(r -> r.permissions().containsAll(Permissions.ALL.keySet()))
                .extracting(Permissions.RoleDefinition::key)
                .containsExactly("SUPER_ADMIN");
        assertThat(Permissions.ALL).hasSize(35);
    }

    @Test
    void rolesUseKnownPermissionsOnce() {
        assertThat(Permissions.SYSTEM_ROLES).allSatisfy(r -> assertThat(r.permissions())
                .doesNotHaveDuplicates()
                .isSubsetOf(Permissions.ALL.keySet()));
    }

    @Test
    void sensitivePermissionsStayWithTheRightRoles() {
        assertThat(of("MARKETING_ADMIN")).doesNotContain("settlements.process");
        assertThat(of("CUSTOMER_SUPPORT_ADMIN")).doesNotContain("refunds.approve");
        assertThat(of("OPERATIONS_ADMIN")).doesNotContain("admin_staff.manage");
        assertThat(of("RESTAURANT_VERIFICATION_ADMIN")).doesNotContain("commission.manage");
        assertThat(of("FINANCE_ADMIN")).contains("refunds.approve");
    }
}
