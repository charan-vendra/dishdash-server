package in.dishdash.order.order;

import static in.dishdash.order.order.OrderActor.ADMIN;
import static in.dishdash.order.order.OrderActor.CUSTOMER;
import static in.dishdash.order.order.OrderActor.DELIVERY;
import static in.dishdash.order.order.OrderActor.RESTAURANT;
import static in.dishdash.order.order.OrderActor.SYSTEM;
import static in.dishdash.order.order.OrderStatus.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OrderStatusTest {
    @Test
    void theHappyPathHasTheRightActorAtEachStep() {
        assertThat(PLACED.canBecome(ACCEPTED, RESTAURANT)).isTrue();
        assertThat(ACCEPTED.canBecome(PREPARING, RESTAURANT)).isTrue();
        assertThat(PREPARING.canBecome(READY_FOR_PICKUP, RESTAURANT)).isTrue();
        assertThat(READY_FOR_PICKUP.canBecome(PICKED_UP, DELIVERY)).isTrue();
        assertThat(PICKED_UP.canBecome(DELIVERED, DELIVERY)).isTrue();
    }

    @Test
    void finalStatesAreFinal() {
        for (OrderStatus s : List.of(DELIVERED, REFUNDED, PAYMENT_FAILED)) assertThat(s.next()).isEmpty();
    }

    @Test
    void customersCanCancelOnlyBeforeAcceptance() {
        assertThat(PLACED.canBecome(CANCELLED, CUSTOMER)).isTrue();
        for (OrderStatus s : List.of(ACCEPTED, PREPARING, READY_FOR_PICKUP, PICKED_UP))
            assertThat(s.canBecome(CANCELLED, CUSTOMER)).isFalse();
    }

    @Test
    void nobodySkipsStepsGoesBackOrDoesAnothersWork() {
        assertThat(PLACED.canBecome(ACCEPTED, CUSTOMER)).isFalse();
        assertThat(PLACED.canBecome(ACCEPTED, DELIVERY)).isFalse();
        assertThat(READY_FOR_PICKUP.canBecome(PICKED_UP, RESTAURANT)).isFalse();
        assertThat(PLACED.canBecome(DELIVERED, ADMIN)).isFalse();
        assertThat(PLACED.canBecome(PREPARING, RESTAURANT)).isFalse();
        assertThat(ACCEPTED.canBecome(PLACED, SYSTEM)).isFalse();
        assertThat(PREPARING.canBecome(ACCEPTED, RESTAURANT)).isFalse();
    }

    @Test
    void onlyRejectedAndCancelledOrdersAreRefunded() {
        assertThat(Arrays.stream(values()).filter(s -> s.next().contains(REFUND_PENDING)))
                .containsExactlyInAnyOrder(CANCELLED, REJECTED);
    }

    @Test
    void everyStatusCanBeReached() {
        Set<OrderStatus> reached = EnumSet.of(PENDING_PAYMENT, PLACED);
        for (int i = 0; i < values().length; i++) for (OrderStatus s : List.copyOf(reached)) reached.addAll(s.next());
        assertThat(reached).containsExactlyInAnyOrder(values());
    }

    @Test
    void nextStatusesKeepTheOrderTheAppsKnow() {
        assertThat(PENDING_PAYMENT.next()).containsExactly(PLACED, PAYMENT_FAILED, CANCELLED);
        assertThat(PLACED.next()).containsExactly(ACCEPTED, REJECTED, CANCELLED);
    }
}
