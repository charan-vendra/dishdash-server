package in.dishdash.order.order;

import in.dishdash.common.clients.OrderClient.Settlement;
import in.dishdash.common.clients.OrderView;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What payment-service does with orders. Everything here can be repeated without harm. */
@Service
@Transactional
@RequiredArgsConstructor
public class OrderPayments {
    private final OrderRepository orders;
    private final OrderTransitions transitions;

    /** Applies the payment gateway's verdict. */
    public Settlement settle(UUID id, boolean paid, String reason) {
        OrderStatus to = paid ? OrderStatus.PLACED : OrderStatus.PAYMENT_FAILED;
        Order o = orders.findById(id).orElse(null);
        if (o == null) return Settlement.NOT_PAYABLE;
        if (o.getStatus() == to) return Settlement.ALREADY;
        if (o.getStatus() != OrderStatus.PENDING_PAYMENT) return Settlement.NOT_PAYABLE;
        if (!transitions.change(id, OrderStatus.PENDING_PAYMENT, to, OrderActor.SYSTEM, null, reason))
            return Settlement.NOT_PAYABLE;
        if (paid) transitions.announcePlaced(o);
        return Settlement.APPLIED;
    }

    @Transactional(readOnly = true)
    public List<OrderView> stalePendingPayment(Instant before, int limit) {
        return orders.stalePendingPayment(before, Limit.of(limit)).stream()
                .map(OrderDtos::forServices)
                .toList();
    }

    /** A rejected or cancelled order that was paid online now waits for its automatic refund. */
    public void beginRefund(UUID id) {
        orders.findById(id)
                .filter(o -> o.getStatus() == OrderStatus.REJECTED || o.getStatus() == OrderStatus.CANCELLED)
                .ifPresent(o -> transitions.change(
                        id, o.getStatus(), OrderStatus.REFUND_PENDING, OrderActor.SYSTEM, null, o.getStatusReason()));
    }

    /**
     * The gateway finished the refund: close the order. Does nothing unless the order waits for exactly that, so a refund for
     * any other reason (a late payment) cannot move an order.
     */
    public void finishRefund(UUID id) {
        orders.findById(id)
                .filter(o -> o.getStatus() == OrderStatus.REFUND_PENDING)
                .ifPresent(o -> transitions.change(
                        id,
                        OrderStatus.REFUND_PENDING,
                        OrderStatus.REFUNDED,
                        OrderActor.SYSTEM,
                        null,
                        o.getStatusReason()));
    }
}
