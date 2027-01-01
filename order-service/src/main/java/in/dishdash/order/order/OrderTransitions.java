package in.dishdash.order.order;

import static in.dishdash.common.audit.AuditEntry.fields;

import in.dishdash.common.error.AppException;
import in.dishdash.common.events.DomainEvent;
import in.dishdash.common.events.OutboxService;
import in.dishdash.common.events.Topics;
import in.dishdash.common.money.Money;
import in.dishdash.common.time.Times;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moves orders from one status to the next. The change is a conditional update committed together with its history row and
 * event, inside the caller's transaction. When two actors race, the loser is told no.
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class OrderTransitions {
    private static final Map<OrderStatus, String> EVENT = Map.of(
            OrderStatus.ACCEPTED, "accepted",
            OrderStatus.REJECTED, "rejected",
            OrderStatus.PREPARING, "preparing",
            OrderStatus.READY_FOR_PICKUP, "ready",
            OrderStatus.CANCELLED, "cancelled",
            OrderStatus.PICKED_UP, "picked_up",
            OrderStatus.DELIVERED, "delivered");

    private final OrderRepository orders;
    private final OrderHistoryRepository history;
    private final OutboxService outbox;
    private final Clock clock;

    /** {@code visible}: an order the caller may not know about is "not found", like one that does not exist. */
    Order move(UUID id, Predicate<Order> visible, OrderStatus to, OrderActor actor, UUID actorId, String reason) {
        Order o = orders.findById(id).filter(visible).orElseThrow(OrderTransitions::notFound);
        OrderStatus from = o.getStatus();
        if (!from.canBecome(to, actor))
            throw AppException.conflict(
                    "INVALID_STATE",
                    "An order that is %s cannot be moved to %s by this action".formatted(from, to),
                    fields("status", from));
        if (!change(id, from, to, actor, actorId, reason))
            throw AppException.conflict(
                    "INVALID_STATE", "The order was just changed by someone else, please reload");
        announce(o, EVENT.get(to), fields(
                "number", o.getNumber(),
                "restaurantId", o.getRestaurantId(),
                "customerId", o.getCustomerId(),
                "reason", reason));
        return orders.findById(id).orElseThrow();
    }

    /** False when the order was no longer {@code from}. */
    boolean change(UUID id, OrderStatus from, OrderStatus to, OrderActor actor, UUID actorId, String reason) {
        if (orders.changeStatus(id, from, to, reason) == 0) return false;
        remember(id, from, to, actor, actorId, reason);
        return true;
    }

    void remember(UUID id, OrderStatus from, OrderStatus to, OrderActor actor, UUID actorId, String reason) {
        // Flushed, because reading the order's history (a lazy collection) does not flush by itself.
        history.saveAndFlush(new OrderHistory(id, from, to, actor, actorId, reason, Times.now(clock)));
    }

    /** The restaurant should hear about it: at once for cash, on payment for online orders. */
    void announcePlaced(Order o) {
        announce(o, "placed", fields(
                "number", o.getNumber(),
                "restaurantId", o.getRestaurantId(),
                "customerId", o.getCustomerId(),
                "total", Money.format(o.getTotal())));
    }

    void announce(Order o, String what, Map<String, Object> payload) {
        outbox.add(
                Topics.ORDERS,
                new DomainEvent("orders.order." + what, "order", o.getId().toString(), payload));
    }

    static AppException notFound() {
        return AppException.notFound("ORDER_NOT_FOUND", "Order not found");
    }
}
