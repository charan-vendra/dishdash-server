package in.dishdash.order.ops;

import static org.assertj.core.api.Assertions.assertThat;

import in.dishdash.order.order.OrderStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AttentionTest {
    static final Instant NOW = Instant.parse("2026-11-09T12:00:00Z");

    private static Attention after(int minutes, OrderStatus status, boolean courier) {
        return Attention.of(status, courier ? UUID.randomUUID() : null, NOW.minusSeconds(minutes * 60L), NOW)
                .orElse(null);
    }

    @Test
    void flagsOrdersThatWaitTooLong() {
        assertThat(after(4, OrderStatus.PLACED, false)).isNull();
        assertThat(after(5, OrderStatus.PLACED, false)).isEqualTo(Attention.NOT_ACCEPTED);
        for (OrderStatus s : OrderStatus.DISPATCHABLE) {
            assertThat(after(14, s, false)).isNull();
            assertThat(after(15, s, false)).isEqualTo(Attention.NO_COURIER);
            assertThat(after(90, s, true)).isNull();
        }
        assertThat(after(46, OrderStatus.PICKED_UP, true)).isEqualTo(Attention.SLOW_DELIVERY);
        assertThat(after(31, OrderStatus.REFUND_PENDING, false)).isEqualTo(Attention.REFUND_PENDING);
    }

    @Test
    void ignoresFinishedAndUnpaidOrders() {
        for (OrderStatus s : List.of(
                OrderStatus.DELIVERED, OrderStatus.REJECTED, OrderStatus.PENDING_PAYMENT, OrderStatus.REFUNDED))
            assertThat(after(999, s, false)).isNull();
    }
}
