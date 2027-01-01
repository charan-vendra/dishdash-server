package in.dishdash.order.order;

import static in.dishdash.order.order.OrderActor.ADMIN;
import static in.dishdash.order.order.OrderActor.CUSTOMER;
import static in.dishdash.order.order.OrderActor.DELIVERY;
import static in.dishdash.order.order.OrderActor.RESTAURANT;
import static in.dishdash.order.order.OrderActor.SYSTEM;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public enum OrderStatus {
    PENDING_PAYMENT,
    PAYMENT_FAILED,
    PLACED,
    ACCEPTED,
    PREPARING,
    READY_FOR_PICKUP,
    PICKED_UP,
    DELIVERED,
    REJECTED,
    CANCELLED,
    REFUND_PENDING,
    REFUNDED;

    /**
     * Every legal move, and who may make it. Anything not listed is illegal. The database update is also conditional on the
     * status we read, so two simultaneous actors cannot both win.
     *
     * <pre>
     *  PENDING_PAYMENT ─pay ok─► PLACED ─► ACCEPTED ─► PREPARING ─► READY_FOR_PICKUP ─► PICKED_UP ─► DELIVERED
     *        │ fail               │ ╲reject
     *        ▼                    ▼  ╲cancel
     *  PAYMENT_FAILED         REJECTED  CANCELLED ─► REFUND_PENDING ─► REFUNDED
     * </pre>
     */
    private static final Map<OrderStatus, Map<OrderStatus, Set<OrderActor>>> MOVES = new EnumMap<>(OrderStatus.class);

    static {
        move(PENDING_PAYMENT, PLACED, SYSTEM);
        move(PENDING_PAYMENT, PAYMENT_FAILED, SYSTEM);
        move(PENDING_PAYMENT, CANCELLED, CUSTOMER, SYSTEM);
        move(PLACED, ACCEPTED, RESTAURANT);
        move(PLACED, REJECTED, RESTAURANT);
        // A customer may cancel only until the restaurant has accepted; after that it needs support.
        move(PLACED, CANCELLED, CUSTOMER, ADMIN, SYSTEM);
        move(ACCEPTED, PREPARING, RESTAURANT);
        move(ACCEPTED, CANCELLED, ADMIN, RESTAURANT);
        move(PREPARING, READY_FOR_PICKUP, RESTAURANT);
        move(PREPARING, CANCELLED, ADMIN);
        move(READY_FOR_PICKUP, PICKED_UP, DELIVERY, ADMIN);
        move(READY_FOR_PICKUP, CANCELLED, ADMIN);
        move(PICKED_UP, DELIVERED, DELIVERY, ADMIN);
        move(REJECTED, REFUND_PENDING, SYSTEM);
        move(CANCELLED, REFUND_PENDING, SYSTEM);
        move(REFUND_PENDING, REFUNDED, SYSTEM, ADMIN);
    }

    /** What a restaurant sees on its live board. */
    public static final List<OrderStatus> ACTIVE_FOR_RESTAURANT =
            List.of(PLACED, ACCEPTED, PREPARING, READY_FOR_PICKUP, PICKED_UP);

    public static final List<OrderStatus> HISTORY_FOR_RESTAURANT =
            List.of(DELIVERED, REJECTED, CANCELLED, PAYMENT_FAILED, REFUNDED, REFUND_PENDING);

    /** An order can be claimed or given up: accepted, not yet in a partner's hands. */
    public static final List<OrderStatus> DISPATCHABLE = List.of(ACCEPTED, PREPARING, READY_FOR_PICKUP);

    /** A partner is busy from claiming until delivery. */
    public static final List<OrderStatus> COURIER_ACTIVE = List.of(ACCEPTED, PREPARING, READY_FOR_PICKUP, PICKED_UP);

    /** Running right now. */
    public static final List<OrderStatus> LIVE =
            List.of(PLACED, ACCEPTED, PREPARING, READY_FOR_PICKUP, PICKED_UP, REFUND_PENDING);

    private static void move(OrderStatus from, OrderStatus to, OrderActor... who) {
        MOVES.computeIfAbsent(from, k -> new LinkedHashMap<>()).put(to, Set.of(who));
    }

    public boolean canBecome(OrderStatus to, OrderActor actor) {
        return MOVES.getOrDefault(this, Map.of()).getOrDefault(to, Set.of()).contains(actor);
    }

    /** For any actor, in the order the moves are listed above. */
    public List<OrderStatus> next() {
        return List.copyOf(MOVES.getOrDefault(this, Map.of()).keySet());
    }
}
