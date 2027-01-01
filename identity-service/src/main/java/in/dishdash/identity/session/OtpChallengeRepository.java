package in.dishdash.identity.session;

import in.dishdash.common.auth.UserType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface OtpChallengeRepository extends JpaRepository<OtpChallenge, UUID> {
    Optional<OtpChallenge> findFirstByPhoneAndUserTypeAndConsumedAtIsNullOrderByCreatedAtDescIdDesc(
            String phone, UserType userType);

    /** Counts an attempt only while attempts remain, so parallel guesses cannot get past the limit. */
    @Transactional
    @Modifying
    @Query("update OtpChallenge o set o.attempts = o.attempts + 1 where o.id = :id and o.attempts < :max")
    int countAttempt(UUID id, int max);

    /** 0 if the code was already used (two requests with the same code). */
    @Transactional
    @Modifying
    @Query("update OtpChallenge o set o.consumedAt = :at where o.id = :id and o.consumedAt is null")
    int consume(UUID id, Instant at);

    @Transactional
    @Modifying
    @Query("delete from OtpChallenge o where o.expiresAt < :cutoff")
    int purge(Instant cutoff);
}
