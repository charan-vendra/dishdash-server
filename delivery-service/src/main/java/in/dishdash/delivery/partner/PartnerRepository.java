package in.dishdash.delivery.partner;

import in.dishdash.common.jpa.Like;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface PartnerRepository extends JpaRepository<Partner, UUID>, JpaSpecificationExecutor<Partner> {
    Optional<Partner> findByUserId(UUID userId);

    /** Approved partners who are online and reported a position since then. */
    @Query("""
            select p from Partner p where p.status = ACTIVE and p.online = true and p.lastSeenAt >= :since
              and p.lastLatitude is not null and p.lastLongitude is not null""")
    List<Partner> findAvailable(Instant since, Limit limit);

    /** 0 when the partner is no longer {@code from}. Only an active partner stays online. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Partner p set p.status = :to, p.statusReason = :reason, p.reviewedBy = :reviewer, p.reviewedAt = :at,
              p.online = false
            where p.id = :id and p.status = :from""")
    int changeStatus(UUID id, PartnerStatus from, PartnerStatus to, String reason, UUID reviewer, Instant at);

    /** 0 when the partner is not approved, for example because they were suspended a moment ago. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Partner p set p.online = :online where p.userId = :userId and p.status = ACTIVE")
    int setOnline(UUID userId, boolean online);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Partner p set p.lastLatitude = :latitude, p.lastLongitude = :longitude, p.lastSeenAt = :at
            where p.userId = :userId and p.status = ACTIVE""")
    int setPosition(UUID userId, double latitude, double longitude, Instant at);

    static Specification<Partner> matching(PartnerStatus status, String q) {
        return (r, query, cb) -> {
            List<Predicate> all = new ArrayList<>();
            if (status != null) all.add(cb.equal(r.get("status"), status));
            if (q != null && !q.isEmpty())
                all.add(cb.or(Like.contains(cb, r.get("name"), q), Like.contains(cb, r.get("phone"), q)));
            return cb.and(all.toArray(Predicate[]::new));
        };
    }
}
