package in.dishdash.restaurant.profile;

import in.dishdash.common.jpa.Like;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.query.criteria.HibernateCriteriaBuilder;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface RestaurantRepository extends JpaRepository<Restaurant, UUID>, JpaSpecificationExecutor<Restaurant> {
    record Filter(RestaurantStatus status, String q, Cuisine cuisine, boolean pureVegOnly) {}

    Optional<Restaurant> findByOwnerUserId(UUID ownerUserId);

    @Query("select r.id from Restaurant r where r.ownerUserId = :ownerUserId")
    Optional<UUID> findIdByOwner(UUID ownerUserId);

    /**
     * Moves the status only if it is still {@code from}, so of two admins acting at once exactly one succeeds. Whatever the
     * change, the restaurant ends up closed: it is suspended, or it was not open to begin with.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Restaurant r set r.status = :to, r.statusReason = :reason, r.open = false,
              r.reviewedBy = coalesce(:reviewer, r.reviewedBy), r.reviewedAt = coalesce(:at, r.reviewedAt)
            where r.id = :id and r.status = :from""")
    int changeStatus(UUID id, RestaurantStatus from, RestaurantStatus to, String reason, UUID reviewer, Instant at);

    /** 0 when the restaurant is not approved. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Restaurant r set r.open = :open where r.ownerUserId = :ownerUserId and r.status = ACTIVE")
    int setOpen(UUID ownerUserId, boolean open);

    static Specification<Restaurant> matching(Filter f) {
        return (r, query, cb) -> {
            List<Predicate> all = new ArrayList<>();
            if (f.status != null) all.add(cb.equal(r.get("status"), f.status));
            if (f.pureVegOnly) all.add(cb.isTrue(r.get("pureVeg")));
            if (f.cuisine != null)
                all.add(((HibernateCriteriaBuilder) cb)
                        .collectionContains(r.<List<String>>get("cuisines"), f.cuisine.getLabel()));
            if (f.q != null && !f.q.isEmpty())
                all.add(cb.or(
                        Like.contains(cb, r.get("name"), f.q),
                        Like.contains(cb, r.get("area"), f.q),
                        Like.contains(cb, r.get("city"), f.q)));
            return cb.and(all.toArray(Predicate[]::new));
        };
    }
}
