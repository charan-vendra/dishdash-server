package in.dishdash.payout.account;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AccountRepository extends JpaRepository<PayoutAccount, UUID> {
    Optional<PayoutAccount> findByBeneficiaryTypeAndBeneficiaryId(BeneficiaryType type, UUID beneficiaryId);

    /** So that an edit and a verification at the same moment take turns. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from PayoutAccount a where a.beneficiaryType = :type and a.beneficiaryId = :beneficiaryId")
    Optional<PayoutAccount> lock(BeneficiaryType type, UUID beneficiaryId);

    List<PayoutAccount> findByBeneficiaryIdIn(Collection<UUID> beneficiaryIds);

    Page<PayoutAccount> findByStatus(AccountStatus status, Pageable page);

    /** 0 when it is not waiting for verification (any more). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update PayoutAccount a set a.status = :to, a.statusReason = :reason, a.reviewedBy = :admin, a.reviewedAt = :now
            where a.id = :id and a.status = PENDING_VERIFICATION""")
    int review(UUID id, AccountStatus to, String reason, UUID admin, Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update PayoutAccount a set a.status = PENDING_VERIFICATION, a.statusReason = :reason
            where a.beneficiaryType = :type and a.beneficiaryId = :beneficiaryId""")
    int sendBack(BeneficiaryType type, UUID beneficiaryId, String reason);
}
