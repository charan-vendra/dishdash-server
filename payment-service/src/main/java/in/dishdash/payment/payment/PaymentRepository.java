package in.dishdash.payment.payment;

import in.dishdash.common.jpa.Like;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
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
import org.springframework.transaction.annotation.Transactional;

public interface PaymentRepository extends JpaRepository<Payment, UUID>, JpaSpecificationExecutor<Payment> {
    record StatusTotal(PaymentStatus status, long count, BigDecimal amount) {}

    Optional<Payment> findByOrderId(UUID orderId);

    Optional<Payment> findByProviderRef(String providerRef);

    /** Started before then and still waiting for the customer. */
    List<Payment> findByStatusAndCreatedAtBeforeOrderByCreatedAt(PaymentStatus status, Instant before, Limit limit);

    List<Payment> findByStatusOrderByUpdatedAt(PaymentStatus status, Limit limit);

    List<Payment> findByStatusOrderByRefundRequestedAt(PaymentStatus status, Limit limit);

    /**
     * Moves the payment only if it is still {@code from}, so a repeated or racing callback settles at most once. 0 = someone
     * else already moved it. A null reason or gateway id keeps what is stored.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Payment p set p.status = :to, p.settledAt = :now, p.failureReason = coalesce(:reason, p.failureReason),
              p.gatewayPaymentId = coalesce(:gatewayPaymentId, p.gatewayPaymentId)
            where p.id = :id and p.status = :from""")
    int move(
            UUID id, PaymentStatus from, PaymentStatus to, String reason, String gatewayPaymentId, Instant now);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Payment p set p.status = REFUND_REQUESTED, p.refundToken = :token, p.refundRequestedAt = :now
            where p.id = :id and p.status = REFUND_REQUIRED""")
    int refundRequested(UUID id, String token, Instant now);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Payment p set p.status = :to, p.failureReason = :reason
            where p.id = :id and p.status = REFUND_REQUESTED""")
    int refundEnded(UUID id, PaymentStatus to, String reason);

    @Query("""
            select new in.dishdash.payment.payment.PaymentRepository$StatusTotal(p.status, count(p), sum(p.amount))
            from Payment p group by p.status""")
    List<StatusTotal> totals();

    /** {@code q}: part of our reference, or exactly a gateway payment id, an order id or a payment id. */
    static Specification<Payment> matching(PaymentStatus status, String q) {
        return (r, query, cb) -> {
            List<Predicate> all = new ArrayList<>();
            if (status != null) all.add(cb.equal(r.get("status"), status));
            String text = q == null ? "" : q.trim();
            if (!text.isEmpty()) {
                List<Predicate> any = new ArrayList<>(List.of(
                        Like.contains(cb, r.get("providerRef"), text), cb.equal(r.get("gatewayPaymentId"), text)));
                uuid(text).ifPresent(id -> {
                    any.add(cb.equal(r.get("orderId"), id));
                    any.add(cb.equal(r.get("id"), id));
                });
                all.add(cb.or(any.toArray(Predicate[]::new)));
            }
            return cb.and(all.toArray(Predicate[]::new));
        };
    }

    private static Optional<UUID> uuid(String s) {
        try {
            return s.length() == 36 ? Optional.of(UUID.fromString(s)) : Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
