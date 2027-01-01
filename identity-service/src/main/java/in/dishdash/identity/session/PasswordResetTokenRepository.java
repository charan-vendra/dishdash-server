package in.dishdash.identity.session;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, UUID> {
    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    /** Single use: 0 when it was used or has expired. */
    @Transactional
    @Modifying
    @Query("update PasswordResetToken t set t.usedAt = :at where t.id = :id and t.usedAt is null and t.expiresAt > :at")
    int consume(UUID id, Instant at);
}
