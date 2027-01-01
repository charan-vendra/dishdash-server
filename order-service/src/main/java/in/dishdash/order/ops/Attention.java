package in.dishdash.order.ops;

import in.dishdash.order.order.OrderStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;

/** Why a running order needs a human's eyes. The minutes are placeholder operating targets, not promises. */
@RequiredArgsConstructor
public enum Attention {
    NOT_ACCEPTED(5),
    NO_COURIER(15),
    SLOW_DELIVERY(45),
    REFUND_PENDING(30);

    private final int afterMinutes;

    /** {@code since}: when the order last changed. */
    public static Optional<Attention> of(OrderStatus status, UUID courierUserId, Instant since, Instant now) {
        Attention a =
                switch (status) {
                    case PLACED -> NOT_ACCEPTED;
                    case ACCEPTED, PREPARING, READY_FOR_PICKUP -> courierUserId == null ? NO_COURIER : null;
                    case PICKED_UP -> SLOW_DELIVERY;
                    case REFUND_PENDING -> REFUND_PENDING;
                    default -> null;
                };
        return Optional.ofNullable(a)
                .filter(x -> Duration.between(since, now).compareTo(Duration.ofMinutes(x.afterMinutes)) >= 0);
    }
}
