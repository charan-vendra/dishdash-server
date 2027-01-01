package in.dishdash.media;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface UploadRepository extends JpaRepository<Upload, UUID> {
    long countByOwnerUserIdAndStatus(UUID ownerUserId, Upload.Status status);

    @Transactional
    @Modifying
    @Query("update Upload u set u.status = READY, u.completedAt = :at where u.id = :id and u.status = PENDING")
    int markReady(UUID id, Instant at);

    @Transactional
    @Modifying
    @Query("delete from Upload u where u.id = :id")
    void remove(UUID id);

    List<Upload> findTop200ByStatusAndCreatedAtBeforeOrderByCreatedAt(Upload.Status status, Instant before);
}
