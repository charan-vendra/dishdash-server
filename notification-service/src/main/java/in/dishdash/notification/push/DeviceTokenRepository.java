package in.dishdash.notification.push;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

public interface DeviceTokenRepository extends JpaRepository<DeviceToken, UUID> {
    /** A phone belongs to whoever registered it last (phones change hands); registering also switches it on again. */
    @Transactional
    @Modifying
    @Query(
            value =
                    """
            INSERT INTO push.device_tokens (id, user_id, app_kind, token, platform, locale)
            VALUES (:id, :userId, :appKind, :token, :platform, :locale)
            ON CONFLICT (token) DO UPDATE SET user_id = excluded.user_id, app_kind = excluded.app_kind,
              platform = excluded.platform, locale = excluded.locale, last_seen_at = now(), disabled_at = NULL""",
            nativeQuery = true)
    void upsert(UUID id, UUID userId, String appKind, String token, String platform, String locale);

    /** Only this user's own phone, so nobody can switch off somebody else's notifications. */
    @Transactional
    @Modifying
    @Query("delete from DeviceToken d where d.token = :token and d.userId = :userId")
    void remove(UUID userId, String token);

    List<DeviceToken> findByUserIdInAndDisabledAtIsNull(Collection<UUID> userIds);

    @Transactional
    @Modifying
    @Query("update DeviceToken d set d.disabledAt = instant where d.token in :tokens")
    void disable(Collection<String> tokens);
}
