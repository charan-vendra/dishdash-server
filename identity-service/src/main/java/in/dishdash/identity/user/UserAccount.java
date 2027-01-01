package in.dishdash.identity.user;

import in.dishdash.common.auth.UserType;
import in.dishdash.common.jpa.BaseEntity;
import in.dishdash.common.time.Times;
import in.dishdash.identity.staff.Role;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One login. The same phone number may have one account per type. */
@Entity
@Table(schema = "identity", name = "users")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserAccount extends BaseEntity {
    public static final int MAX_FAILED_LOGINS = 5;
    public static final int LOCKOUT_MINUTES = 15;

    @Enumerated(EnumType.STRING)
    @Column(updatable = false)
    private UserType type;

    @Enumerated(EnumType.STRING)
    private UserStatus status = UserStatus.ACTIVE;

    private String phone;
    private String email;
    private String name;
    private String passwordHash;
    private String totpSecretEnc;
    private boolean totpEnabled;
    private int failedLoginCount;
    private Instant lockedUntil;
    private Instant lastLoginAt;

    @Column(updatable = false)
    private Instant createdAt = Times.now();

    @ManyToMany
    @JoinTable(
            schema = "identity",
            name = "user_roles",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id"))
    private Set<Role> roles = new HashSet<>();

    public UserAccount(UserType type) {
        this.type = type;
    }

    public UserAccount(UUID id, UserType type) {
        this(type);
        useId(id);
    }

    public boolean isActive() {
        return status == UserStatus.ACTIVE;
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }
}
