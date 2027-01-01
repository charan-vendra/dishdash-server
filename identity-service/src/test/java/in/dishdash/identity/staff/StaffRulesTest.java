package in.dishdash.identity.staff;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class StaffRulesTest {
    private static Role role(String key, String... permissions) {
        Role r = new Role(key, key);
        r.setPermissions(Set.of(permissions));
        return r;
    }

    private final Role support = role("SUPPORT", "orders.view", "support.view");
    private final Role finance = role("FINANCE", "orders.view", "payments.view");

    @Test
    void youCanOnlyHandOutWhatYouHold() {
        Set<String> grantor = Set.of("orders.view", "support.view");
        assertThat(StaffRules.rolesBeyondGrantor(grantor, List.of(support))).isEmpty();
        assertThat(StaffRules.rolesBeyondGrantor(grantor, List.of(support, finance))).containsExactly("FINANCE");
        assertThat(StaffRules.rolesBeyondGrantor(Set.of(), List.of(role("EMPTY")))).isEmpty();
    }

    @Test
    void listsUnknownRolesOnce() {
        assertThat(StaffRules.unknownRoleKeys(List.of("SUPPORT", "X", "X"), List.of(support, finance)))
                .containsExactly("X");
    }

    @Test
    void theLastSuperAdminStays() {
        assertThat(StaffRules.wouldLeaveNoSuperAdmin(true, false, 0)).isTrue();
        assertThat(StaffRules.wouldLeaveNoSuperAdmin(true, false, 1)).isFalse();
        assertThat(StaffRules.wouldLeaveNoSuperAdmin(true, true, 0)).isFalse();
        assertThat(StaffRules.wouldLeaveNoSuperAdmin(false, false, 0)).isFalse();
    }
}
