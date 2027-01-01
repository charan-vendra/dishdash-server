package in.dishdash.identity.staff;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Pure rules for managing admin staff. */
public final class StaffRules {
    private StaffRules() {}

    /**
     * An admin may only hand out roles whose permissions they hold themselves. Without this, anyone with
     * admin_staff.manage could create a Super Admin.
     */
    public static List<String> rolesBeyondGrantor(Set<String> grantorPermissions, Collection<Role> roles) {
        return roles.stream()
                .filter(r -> !grantorPermissions.containsAll(r.getPermissions()))
                .map(Role::getKey)
                .toList();
    }

    public static List<String> unknownRoleKeys(Collection<String> requested, Collection<Role> known) {
        LinkedHashSet<String> missing = new LinkedHashSet<>(requested);
        known.forEach(r -> missing.remove(r.getKey()));
        return List.copyOf(missing);
    }

    /** {@code others}: how many OTHER active Super Admins there are. */
    public static boolean wouldLeaveNoSuperAdmin(boolean isActiveSuper, boolean staysSuper, long others) {
        return isActiveSuper && !staysSuper && others == 0;
    }
}
