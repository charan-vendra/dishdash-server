package in.dishdash.payout.earning;

import in.dishdash.payout.account.BeneficiaryType;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface EarningRepository extends JpaRepository<Earning, UUID> {
    record OrderCount(UUID payoutId, long orders) {}

    boolean existsByOrderIdAndBeneficiaryType(UUID orderId, BeneficiaryType type);

    Page<Earning> findByBeneficiaryTypeAndBeneficiaryId(BeneficiaryType type, UUID beneficiaryId, Pageable page);

    @Query("""
            select sum(e.net) from Earning e
            where e.beneficiaryType = :type and e.beneficiaryId = :beneficiaryId and e.payoutId is null""")
    BigDecimal owed(BeneficiaryType type, UUID beneficiaryId);

    @Query("""
            select e.beneficiaryId from Earning e where e.beneficiaryType = :type and e.payoutId is null
            group by e.beneficiaryId having sum(e.net) >= :minimum""")
    List<UUID> owingAtLeast(BeneficiaryType type, BigDecimal minimum);

    /** Locked: a second run waits here, and then finds them taken. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select e from Earning e
            where e.beneficiaryType = :type and e.beneficiaryId = :beneficiaryId and e.payoutId is null""")
    List<Earning> lockOwed(BeneficiaryType type, UUID beneficiaryId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Earning e set e.payoutId = :payoutId where e.id in :ids and e.payoutId is null")
    int claim(UUID payoutId, Collection<UUID> ids);

    /** The payout did not arrive: its earnings are owed again, and the next daily run pays them. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Earning e set e.payoutId = null where e.payoutId = :payoutId")
    int release(UUID payoutId);

    @Query("""
            select new in.dishdash.payout.earning.EarningRepository$OrderCount(e.payoutId, count(e))
            from Earning e where e.payoutId in :payoutIds group by e.payoutId""")
    List<OrderCount> countOrders(Collection<UUID> payoutIds);
}
