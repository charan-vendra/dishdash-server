package in.dishdash.delivery.document;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface DocumentRepository extends JpaRepository<PartnerDocument, UUID> {
    List<PartnerDocument> findByPartnerUserIdOrderByKind(UUID partnerUserId);

    Optional<PartnerDocument> findByPartnerUserIdAndKind(UUID partnerUserId, DocumentKind kind);

    /** Two replacements at once take turns, so each old file is deleted. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from PartnerDocument d where d.partnerUserId = :partnerUserId and d.kind = :kind")
    Optional<PartnerDocument> lock(UUID partnerUserId, DocumentKind kind);
}
