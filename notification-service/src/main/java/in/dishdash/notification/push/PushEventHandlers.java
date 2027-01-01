package in.dishdash.notification.push;

import in.dishdash.common.clients.DeliveryClient;
import in.dishdash.common.clients.OrderClient;
import in.dishdash.common.clients.OrderView;
import in.dishdash.common.clients.RestaurantClient;
import in.dishdash.common.events.OnDomainEvent;
import in.dishdash.common.events.StoredEvent;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Turns what happens to an order into notifications. Delivered at least once, so an event that arrives twice can mean two
 * notifications; that is acceptable. Everything needed is looked up before the first one is sent, so a service that does
 * not answer causes a retry and not a repeat.
 */
@Component
@RequiredArgsConstructor
public class PushEventHandlers {
    private final PushService push;
    private final OrderClient orders;
    private final RestaurantClient restaurants;
    private final DeliveryClient delivery;

    private UUID owner(OrderView o) {
        return restaurants.byId(o.restaurantId()).ownerUserId();
    }

    private void tell(OrderView o, Message m, UUID... users) {
        String courier = o.courierName() == null ? "" : o.courierName();
        push.notify(
                Arrays.asList(users),
                m,
                Map.of("number", o.number(), "courier", courier),
                Map.of("type", "order", "orderId", o.id().toString()));
    }

    @OnDomainEvent("orders.order.placed")
    public void onPlaced(StoredEvent e) {
        orders.find(e.aggregateUuid()).ifPresent(o -> tell(o, Message.RESTAURANT_NEW_ORDER, owner(o)));
    }

    @OnDomainEvent("orders.order.accepted")
    public void onAccepted(StoredEvent e) {
        orders.find(e.aggregateUuid()).ifPresent(o -> {
            // Partners pick their own jobs: tell the ones who could take it that there is something to claim.
            List<UUID> near = delivery.near(o.restaurantLatitude(), o.restaurantLongitude());
            tell(o, Message.CUSTOMER_ACCEPTED, o.customerId());
            push.notify(near, Message.DELIVERY_NEW_JOB, Map.of("number", o.number()), Map.of("type", "jobs"));
        });
    }

    @OnDomainEvent("orders.order.courier_assigned")
    public void onCourierAssigned(StoredEvent e) {
        orders.find(e.aggregateUuid()).ifPresent(o -> {
            UUID owner = owner(o);
            tell(o, Message.CUSTOMER_COURIER_ASSIGNED, o.customerId());
            tell(o, Message.RESTAURANT_COURIER_ASSIGNED, owner);
        });
    }

    @OnDomainEvent("orders.order.ready")
    public void onReady(StoredEvent e) {
        orders.find(e.aggregateUuid()).ifPresent(o -> {
            tell(o, Message.CUSTOMER_READY, o.customerId());
            push.notify(
                    Arrays.asList(o.courierUserId()),
                    Message.DELIVERY_READY,
                    Map.of("number", o.number()),
                    Map.of("type", "job", "orderId", o.id().toString()));
        });
    }

    @OnDomainEvent("orders.order.picked_up")
    public void onPickedUp(StoredEvent e) {
        orders.find(e.aggregateUuid()).ifPresent(o -> tell(o, Message.CUSTOMER_PICKED_UP, o.customerId()));
    }

    @OnDomainEvent("orders.order.delivered")
    public void onDelivered(StoredEvent e) {
        orders.find(e.aggregateUuid()).ifPresent(o -> tell(o, Message.CUSTOMER_DELIVERED, o.customerId()));
    }

    @OnDomainEvent("orders.order.rejected")
    public void onRejected(StoredEvent e) {
        orders.find(e.aggregateUuid()).ifPresent(o -> tell(o, Message.CUSTOMER_REJECTED, o.customerId()));
    }

    @OnDomainEvent("payments.payment.failed")
    public void onPaymentFailed(StoredEvent e) {
        String orderId = e.text("orderId");
        if (orderId == null) return;
        orders.find(UUID.fromString(orderId))
                .ifPresent(o -> tell(o, Message.CUSTOMER_PAYMENT_FAILED, o.customerId()));
    }
}
