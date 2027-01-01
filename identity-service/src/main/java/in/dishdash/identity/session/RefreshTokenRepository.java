package in.dishdash.identity.session;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /** 0 means it had already been used or revoked. */
    @Transactional
    @Modifying
    @Query("update RefreshToken t set t.usedAt = :at where t.id = :id and t.usedAt is null and t.revokedAt is null")
    int markUsed(UUID id, Instant at);

    @Transactional
    @Modifying
    @Query("update RefreshToken t set t.revokedAt = :at where t.familyId = :familyId and t.revokedAt is null")
    int revokeFamily(UUID familyId, Instant at);

    @Transactional
    @Modifying
    @Query("update RefreshToken t set t.revokedAt = :at where t.userId = :userId and t.revokedAt is null")
    int revokeAllForUser(UUID userId, Instant at);

    @Transactional
    @Modifying
    @Query("delete from RefreshToken t where t.expiresAt < :cutoff")
    int purge(Instant cutoff);
}
