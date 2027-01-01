package in.dishdash.order.order;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Changes are conditional updates that say how many rows they touched: 0 means somebody else was first. */
public interface OrderRepository extends JpaRepository<Order, UUID>, JpaSpecificationExecutor<Order> {
    /** Null means "any". */
    record Filter(UUID customerId, UUID restaurantId, UUID courierUserId, Collection<OrderStatus> statuses) {}

    record StatusCount(OrderStatus status, long count) {}

    record LiveOrder(
            UUID id, int number, String restaurantName, OrderStatus status, UUID courierUserId, Instant since) {}

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update FoodOrder o set o.status = :to, o.statusReason = :reason, o.version = o.version + 1
            where o.id = :id and o.status = :from""")
    int changeStatus(UUID id, OrderStatus from, OrderStatus to, String reason);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update FoodOrder o set o.courierUserId = :userId, o.courierName = :name, o.courierPhone = :phone,
              o.courierVehicle = :vehicle, o.courierAssignedAt = :at, o.version = o.version + 1
            where o.id = :id and o.courierUserId is null and o.status in :claimable""")
    int assignCourier(
            UUID id,
            UUID userId,
            String name,
            String phone,
            String vehicle,
            Instant at,
            Collection<OrderStatus> claimable);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update FoodOrder o set o.courierUserId = null, o.courierName = null, o.courierPhone = null,
              o.courierVehicle = null, o.courierAssignedAt = null, o.version = o.version + 1
            where o.id = :id and o.courierUserId = :userId and o.status in :releasable""")
    int releaseCourier(UUID id, UUID userId, Collection<OrderStatus> releasable);

    long countByCourierUserIdAndStatusIn(UUID courierUserId, Collection<OrderStatus> statuses);

    /** Held until the transaction ends: one claim at a time per partner. */
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(hashtext(:courierUserId))", nativeQuery = true)
    Integer lockClaims(String courierUserId);

    List<Order> findByCourierUserIdIsNullAndStatusInOrderByCreatedAtDesc(
            Collection<OrderStatus> statuses, Limit limit);

    @Query("""
            select o from FoodOrder o
            where o.status = PENDING_PAYMENT and o.paymentMethod = ONLINE and o.createdAt < :before
            order by o.createdAt""")
    List<Order> stalePendingPayment(Instant before, Limit limit);

    @Query("select o.status as status, count(o) as count from FoodOrder o where o.status in :statuses group by o.status")
    List<StatusCount> countByStatus(Collection<OrderStatus> statuses);

    /** Longest-waiting first. */
    @Query("""
            select o.id as id, o.number as number, o.restaurantName as restaurantName, o.status as status,
              o.courierUserId as courierUserId, o.updatedAt as since
            from FoodOrder o where o.status in :statuses order by o.updatedAt""")
    List<LiveOrder> live(Collection<OrderStatus> statuses, Limit limit);

    @Query(
            value = "SELECT request_hash || ' ' || order_id FROM orders.idempotency_keys WHERE user_id = :userId AND key = :key",
            nativeQuery = true)
    Optional<String> findIdempotent(UUID userId, String key);

    @Modifying(flushAutomatically = true)
    @Query(
            value =
                    """
            INSERT INTO orders.idempotency_keys (user_id, key, request_hash, order_id)
            VALUES (:userId, :key, :hash, :orderId)""",
            nativeQuery = true)
    void saveIdempotent(UUID userId, String key, String hash, UUID orderId);

    static Specification<Order> matching(Filter f) {
        return (o, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> all = new ArrayList<>();
            if (f.customerId != null) all.add(cb.equal(o.get("customerId"), f.customerId));
            if (f.restaurantId != null) all.add(cb.equal(o.get("restaurantId"), f.restaurantId));
            if (f.courierUserId != null) all.add(cb.equal(o.get("courierUserId"), f.courierUserId));
            if (f.statuses != null) all.add(o.get("status").in(f.statuses));
            return cb.and(all.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    }
}
