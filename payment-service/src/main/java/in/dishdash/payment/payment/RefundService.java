package in.dishdash.payment.payment;

import in.dishdash.common.clients.OrderClient;
import in.dishdash.common.crypto.Hashes;
import in.dishdash.common.events.OutboxService;
import in.dishdash.common.time.Times;
import in.dishdash.payment.gateway.PaymentProvider;
import in.dishdash.payment.gateway.PaymentProvider.RefundAnswer;
import in.dishdash.payment.gateway.PaymentProvider.RefundProgress;
import in.dishdash.payment.gateway.PaymentProvider.RefundState;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Full, automatic refunds. Nobody can start one by hand. */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefundService {
    private final PaymentRepository payments;
    private final PaymentProvider provider;
    private final OrderClient orders;
    private final OutboxService outbox;
    private final TransactionTemplate tx;
    private final Clock clock;

    /**
     * An order that had been paid online was rejected: refund it. Safe to repeat. The order waits in REFUND_PENDING; we only
     * know the gateway accepted the request, not when the money lands.
     */
    public void forOrder(UUID orderId) {
        Payment p = payments.findByOrderId(orderId).orElse(null);
        if (p == null || p.getStatus() != PaymentStatus.SUCCEEDED) return;
        boolean flagged = Boolean.TRUE.equals(tx.execute(s -> {
            if (payments.move(
                            p.getId(),
                            PaymentStatus.SUCCEEDED,
                            PaymentStatus.REFUND_REQUIRED,
                            null,
                            null,
                            Times.now(clock))
                    == 0) return false;
            orders.beginRefund(orderId);
            return true;
        }));
        if (flagged) request(p.getId());
    }

    /** Sends the refund request. A failure leaves the payment REFUND_REQUIRED, so the retry job picks it up. */
    void request(UUID paymentId) {
        Payment p = payments.findById(paymentId).orElseThrow();
        if (p.getStatus() != PaymentStatus.REFUND_REQUIRED) return;
        if (p.getGatewayPaymentId() == null) {
            log.error("Payment {} needs a refund but has no gateway payment id", paymentId);
            return;
        }
        // The same token on every retry keeps a payment from being refunded twice. PayU allows 23 characters. Hashed,
        // because ids made at the same moment start with the same characters.
        String token = "rf" + Hashes.sha256Hex(paymentId.toString()).substring(0, 20);
        try {
            RefundAnswer r = provider.refund(p.getGatewayPaymentId(), p.amountText(), token);
            if (r.accepted()) payments.refundRequested(paymentId, token, Times.now(clock));
            else log.error("Refund for payment {} was refused by the gateway: {}", paymentId, r.message());
        } catch (RuntimeException e) {
            log.error("Refund request for payment {} failed: {}", paymentId, e.getMessage());
        }
    }

    /** Retries refunds that could not be sent. */
    public int retry() {
        List<Payment> waiting = payments.findByStatusOrderByUpdatedAt(PaymentStatus.REFUND_REQUIRED, Limit.of(50));
        waiting.forEach(p -> request(p.getId()));
        return waiting.size();
    }

    /**
     * Follows every refund the gateway accepted until it ends. Success closes the payment and the order; a refund that failed
     * everywhere is flagged for a person. "Still moving" and "no answer" change nothing and are asked again next time.
     */
    public int settle() {
        int settled = 0;
        for (Payment p : payments.findByStatusOrderByRefundRequestedAt(PaymentStatus.REFUND_REQUESTED, Limit.of(100))) {
            try {
                RefundProgress r = provider.refundStatus(p.getGatewayPaymentId(), p.getRefundToken());
                if (r.state() != RefundState.SUCCEEDED && r.state() != RefundState.FAILED) {
                    log.debug("Refund of payment {} is {}: {}", p.getId(), r.state(), r.detail());
                } else if (Boolean.TRUE.equals(tx.execute(s -> end(p, r)))) {
                    settled++;
                }
            } catch (RuntimeException e) {
                log.warn("Could not follow the refund of payment {}: {}", p.getId(), e.getMessage());
            }
        }
        return settled;
    }

    private boolean end(Payment p, RefundProgress r) {
        boolean refunded = r.state() == RefundState.SUCCEEDED;
        int changed = refunded
                ? payments.refundEnded(p.getId(), PaymentStatus.REFUNDED, null)
                : payments.refundEnded(
                        p.getId(), PaymentStatus.REFUND_FAILED, "Refund failed at the gateway: " + r.detail());
        if (changed == 0) return false; // a parallel run settled it
        if (refunded) orders.finishRefund(p.getOrderId());
        else
            log.error(
                    "Refund of payment {} (order {}) failed at the gateway: {}",
                    p.getId(),
                    p.getOrderId(),
                    r.detail());
        PaymentService.announce(outbox, p, refunded ? "refunded" : "refund_failed");
        return true;
    }
}
