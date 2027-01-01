package in.dishdash.payout.provider;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * SIMULATED payouts for development and staging: every accepted transfer "succeeds"; no money moves. What was "sent" is
 * remembered in Redis, not in memory, because another replica may ask later how it went.
 */
@Slf4j
@RequiredArgsConstructor
public class DevPayoutProvider implements PayoutProvider {
    private final StringRedisTemplate redis;

    private static String key(UUID id) {
        return "dev:payout:" + id;
    }

    @Override
    public String name() {
        return "dev";
    }

    @Override
    public Answer transfer(Transfer t) {
        redis.opsForValue().set(key(t.payoutId()), "1", Duration.ofDays(7));
        log.warn("[DEV PAYOUT] {} to {} ({}); no money moves", t.amount(), t.holderName(), t.method());
        return new Answer(true, "Simulated transfer");
    }

    @Override
    public Status fetchStatus(UUID payoutId) {
        boolean sent = Boolean.TRUE.equals(redis.hasKey(key(payoutId)));
        return new Status(
                sent ? State.SUCCESS : State.PENDING,
                sent ? "DEV" + payoutId.toString().substring(0, 8) : null,
                "Simulated");
    }

    @Override
    public Optional<UUID> payoutIdFromWebhook(Map<String, ?> body) {
        try {
            return body.get("payoutId") instanceof String s ? Optional.of(UUID.fromString(s)) : Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
