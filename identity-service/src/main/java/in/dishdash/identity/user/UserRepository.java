package in.dishdash.identity.user;

import in.dishdash.common.auth.UserType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changes are single conditional UPDATE statements that return how many rows they touched: when two requests race, exactly
 * one sees 1.
 */
public interface UserRepository extends JpaRepository<UserAccount, UUID>, JpaSpecificationExecutor<UserAccount> {
    Optional<UserAccount> findByTypeAndPhone(UserType type, String phone);

    Optional<UserAccount> findByTypeAndEmail(UserType type, String email);

    Optional<UserAccount> findByIdAndType(UUID id, UserType type);

    @Query(
            value =
                    """
            SELECT DISTINCT rp.permission_key FROM identity.role_permissions rp
            JOIN identity.user_roles ur ON ur.role_id = rp.role_id WHERE ur.user_id = :userId""",
            nativeQuery = true)
    List<String> permissionKeys(UUID userId);

    @Query("""
            select count(u) from UserAccount u join u.roles r
            where u.type = ADMIN and u.status = ACTIVE and r.key = :roleKey and u.id <> :excluding""")
    long countOtherActiveWithRole(String roleKey, UUID excluding);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update UserAccount u set u.name = :name, u.email = :email where u.id = :id")
    int updateProfile(UUID id, String name, String email);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update UserAccount u set u.failedLoginCount = u.failedLoginCount + 1,
              u.lockedUntil = coalesce(:lockUntil, u.lockedUntil) where u.id = :id""")
    int recordLoginFailure(UUID id, Instant lockUntil);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update UserAccount u set u.failedLoginCount = 0, u.lockedUntil = null, u.lastLoginAt = :at where u.id = :id")
    int recordLoginSuccess(UUID id, Instant at);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update UserAccount u set u.totpSecretEnc = :secretEnc, u.totpEnabled = :enabled where u.id = :id")
    int setTotp(UUID id, String secretEnc, boolean enabled);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update UserAccount u set u.passwordHash = :hash, u.failedLoginCount = 0, u.lockedUntil = null
            where u.id = :id""")
    int setPasswordHash(UUID id, String hash);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update UserAccount u set u.status = :to where u.id = :id and u.type = :type and u.status = :from")
    int changeStatus(UUID id, UserType type, UserStatus from, UserStatus to);
}
