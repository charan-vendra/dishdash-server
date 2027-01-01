package in.dishdash.identity.staff;

import in.dishdash.common.web.EmailAddress;
import in.dishdash.identity.user.UserAccount;
import in.dishdash.identity.user.UserStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class StaffDtos {
    private StaffDtos() {}

    public record StaffRole(UUID id, String key, String name) {}

    public record StaffMember(
            UUID id,
            String email,
            String name,
            UserStatus status,
            boolean totpEnabled,
            boolean passwordSet,
            Instant lastLoginAt,
            Instant createdAt,
            List<StaffRole> roles) {

        static StaffMember of(UserAccount u) {
            return new StaffMember(
                    u.getId(),
                    u.getEmail() == null ? "" : u.getEmail(),
                    u.getName(),
                    u.getStatus(),
                    u.isTotpEnabled(),
                    u.getPasswordHash() != null,
                    u.getLastLoginAt(),
                    u.getCreatedAt(),
                    u.getRoles().stream()
                            .map(r -> new StaffRole(r.getId(), r.getKey(), r.getName()))
                            .sorted(Comparator.comparing(StaffRole::name))
                            .toList());
        }
    }

    public record RoleView(
            UUID id,
            String key,
            String name,
            String description,
            boolean isSystem,
            List<String> permissions,
            long memberCount) {}

    public record Invite(
            @NotNull @EmailAddress @Size(max = 200) String email,
            @NotNull @Size(min = 2, max = 100) String name,
            @NotNull @Size(min = 1, max = 10) List<@NotNull @Size(max = 100) String> roleKeys) {}

    /** The link is shown once: it lets whoever holds it set this admin's password (72 hours). */
    public record Invited(StaffMember member, String setupLink) {
        @Override
        public String toString() {
            return "Invited[" + member.id() + "]";
        }
    }

    public record SetRoles(@NotNull @Size(min = 1, max = 10) List<@NotNull @Size(max = 100) String> roleKeys) {}
}
