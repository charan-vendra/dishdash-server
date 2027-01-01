package in.dishdash.payout.payout;

import in.dishdash.payout.account.BeneficiaryType;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

/** The updates return 0 when the payout had already moved on. */
public interface PayoutRepository extends JpaRepository<Payout, UUID>, JpaSpecificationExecutor<Payout> {
    List<Payout> findByStatusAndProviderOrderByCreatedAt(PayoutStatus status, String provider, Limit limit);

    boolean existsByBeneficiaryTypeAndBeneficiaryIdAndProviderAndStatus(
            BeneficiaryType type, UUID beneficiaryId, String provider, PayoutStatus status);

    @Query("""
            select sum(p.amount) from Payout p
            where p.beneficiaryType = :type and p.beneficiaryId = :beneficiaryId and p.status = :status""")
    BigDecimal total(BeneficiaryType type, UUID beneficiaryId, PayoutStatus status);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Payout p set p.submittedAt = :now where p.id = :id and p.status = PROCESSING and p.submittedAt is null")
    int submitted(UUID id, Instant now);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Payout p set p.status = PAID, p.paidAt = :now, p.bankReference = :reference
            where p.id = :id and p.status = PROCESSING and p.provider = :provider""")
    int paid(UUID id, String provider, String reference, Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Payout p set p.status = FAILED, p.failureReason = :reason
            where p.id = :id and p.status = PROCESSING and p.provider = :provider""")
    int failed(UUID id, String provider, String reason);

    /** It was paid, whether or not we had heard of that yet, and then came back. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Payout p set p.status = REVERSED, p.failureReason = :reason, p.paidAt = coalesce(p.paidAt, :now)
            where p.id = :id and p.status in (PROCESSING, PAID)""")
    int reversed(UUID id, String reason, Instant now);

    static Specification<Payout> matching(PayoutStatus status, BeneficiaryType type, UUID beneficiaryId) {
        return (r, query, cb) -> {
            List<Predicate> all = new ArrayList<>();
            if (status != null) all.add(cb.equal(r.get("status"), status));
            if (type != null) all.add(cb.equal(r.get("beneficiaryType"), type));
            if (beneficiaryId != null) all.add(cb.equal(r.get("beneficiaryId"), beneficiaryId));
            return cb.and(all.toArray(Predicate[]::new));
        };
    }
}
