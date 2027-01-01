package in.dishdash.identity.staff;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RoleRepository extends JpaRepository<Role, UUID> {
    interface Members {
        UUID getRoleId();

        long getMembers();
    }

    Optional<Role> findByKey(String key);

    @EntityGraph(attributePaths = "permissions")
    List<Role> findByKeyIn(Collection<String> keys);

    @EntityGraph(attributePaths = "permissions")
    List<Role> findAllByOrderBySystemDescNameAsc();

    @Query("select r.id as roleId, count(u) as members from UserAccount u join u.roles r group by r.id")
    List<Members> memberCounts();

    /** Serialises staff changes, so two admins cannot together remove the last Super Admin. */
    @Query(value = "SELECT CAST(pg_advisory_xact_lock(hashtext('identity.staff')) AS text)", nativeQuery = true)
    String lockStaffChanges();
}
