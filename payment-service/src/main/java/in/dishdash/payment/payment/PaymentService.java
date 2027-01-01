package in.dishdash.payment.payment;

import static in.dishdash.common.audit.AuditEntry.fields;

import in.dishdash.common.clients.IdentityClient;
import in.dishdash.common.clients.IdentityClient.UserSummary;
import in.dishdash.common.clients.OrderClient;
import in.dishdash.common.clients.OrderClient.SettleRequest;
import in.dishdash.common.clients.OrderClient.Settlement;
import in.dishdash.common.clients.OrderView;
import in.dishdash.common.error.AppException;
import in.dishdash.common.events.DomainEvent;
import in.dishdash.common.events.OutboxService;
import in.dishdash.common.events.Topics;
import in.dishdash.common.time.Times;
import in.dishdash.common.web.DbErrors;
import in.dishdash.common.web.RequestContext;
import in.dishdash.payment.PaymentProperties;
import in.dishdash.payment.gateway.PaymentProvider;
import in.dishdash.payment.gateway.PaymentProvider.Action;
import in.dishdash.payment.gateway.PaymentProvider.Created;
import in.dishdash.payment.gateway.PaymentProvider.Customer;
import in.dishdash.payment.gateway.PaymentProvider.Device;
import in.dishdash.payment.gateway.PaymentProvider.Outcome;
import in.dishdash.payment.gateway.PaymentProvider.Verdict;
import in.dishdash.payment.payment.PaymentDtos.PaymentView;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Customers paying for their orders.
 *
 * <p>A payment and its order live in two databases. The payment row is changed (and so locked) first, then order-service is
 * told, then the payment is committed. If anything fails in between, the payment rolls back and the next attempt repeats the
 * whole step; order-service answers ALREADY to a repeat, so nothing happens twice.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {
    /** An online order that is not paid within this long is given up on. */
    static final Duration WINDOW = Duration.ofMinutes(15);

    private final PaymentRepository payments;
    private final PaymentProvider provider;
    private final RefundService refunds;
    private final OrderClient orders;
    private final IdentityClient identity;
    private final OutboxService outbox;
    private final TransactionTemplate tx;
    private final PaymentProperties settings;
    private final Clock clock;

    /**
     * Starts (or resumes) the payment for the customer's own ONLINE order. The amount is always the order's total as the
     * server stored it; the app never sends a price. Safe to call twice.
     */
    public PaymentView start(UUID customerId, UUID orderId, RequestContext device) {
        OrderView order = ownOrder(customerId, orderId)
                .orElseThrow(() -> AppException.notFound("ORDER_NOT_FOUND", "Order not found"));
        if (!"ONLINE".equals(order.paymentMethod()))
            throw AppException.conflict("NOT_AN_ONLINE_ORDER", "This order is paid in cash on delivery");
        Optional<Payment> existing = payments.findByOrderId(orderId);
        if (existing.isPresent()) return PaymentView.of(reconcile(existing.get()));
        if (!"PENDING_PAYMENT".equals(order.status()))
            throw AppException.conflict(
                    "INVALID_STATE",
                    "This order is no longer waiting for payment",
                    fields("status", order.status()));

        Created gateway = provider.create(
                order.number(),
                order.total(),
                payer(customerId, order),
                new Device(
                        device.ip() == null ? "0.0.0.0" : device.ip(),
                        device.userAgent() == null ? "DishDash" : device.userAgent()));
        try {
            return PaymentView.of(payments.saveAndFlush(new Payment(
                    orderId,
                    customerId,
                    order.total(),
                    provider.name(),
                    gateway.providerRef(),
                    gateway.action().type() == Action.Type.UPI_INTENT
                            ? gateway.action().intentUri()
                            : null)));
        } catch (DataIntegrityViolationException e) {
            // A parallel start for the same order committed first: use its payment.
            if (!DbErrors.isUniqueViolation(e)) throw e;
            return PaymentView.of(payments.findByOrderId(orderId).orElseThrow(() -> e));
        }
    }

    /** While the payment is open, asks the gateway for the latest. */
    public PaymentView forOrder(UUID customerId, UUID orderId) {
        return PaymentView.of(reconcile(ownPayment(customerId, orderId)));
    }

    /**
     * Development only: plays the gateway's part with a correctly signed callback for the customer's own payment. Refused
     * when a real gateway is configured.
     */
    public PaymentView simulate(UUID customerId, UUID orderId, boolean success) {
        if (provider.simulateCallback("", success).isEmpty()) throw AppException.notFound("NOT_FOUND", "Not found");
        Payment p = ownPayment(customerId, orderId);
        handleCallback(provider.simulateCallback(p.getProviderRef(), success).orElseThrow());
        return forOrder(customerId, orderId);
    }

    /**
     * A gateway callback arrived. Its signature only identifies the payment; the verdict is then read from the gateway
     * itself. A forged callback is rejected before anything is looked up.
     */
    public void handleCallback(Map<String, ?> body) {
        reconcile(payments.findByProviderRef(provider.parseCallback(body)).orElseThrow(PaymentService::notFound));
    }

    /**
     * Brings one payment up to date with the gateway. Safe to run any number of times, in parallel: every change is a
     * conditional update, so it applies at most once. Gateway errors leave the payment as it was.
     */
    Payment reconcile(Payment p) {
        // A payment we already gave up on can still turn out to have been paid (the customer paid late).
        if (p.getStatus() != PaymentStatus.CREATED && p.getStatus() != PaymentStatus.FAILED) return p;
        Verdict v;
        try {
            v = provider.fetchVerdict(p.getProviderRef(), p.amountText());
        } catch (RuntimeException e) {
            log.warn("Could not read payment {} from the gateway: {}", p.getId(), e.getMessage());
            return p;
        }
        boolean paid = v.outcome() == Outcome.PAID;
        if (v.outcome() == Outcome.PENDING || (p.getStatus() == PaymentStatus.FAILED && !paid)) return p;

        boolean refund = Boolean.TRUE.equals(tx.execute(s -> settle(p, v, paid)));
        if (refund) refunds.request(p.getId());
        return payments.findById(p.getId()).orElseThrow();
    }

    /** True when the money has to go back. */
    private boolean settle(Payment p, Verdict v, boolean paid) {
        PaymentStatus to = paid ? PaymentStatus.SUCCEEDED : PaymentStatus.FAILED;
        boolean late = p.getStatus() == PaymentStatus.FAILED; // paid after we had given up on the order
        if (late) to = PaymentStatus.REFUND_REQUIRED;
        if (payments.move(p.getId(), p.getStatus(), to, v.failureReason(), v.gatewayPaymentId(), Times.now(clock)) == 0)
            return false; // a parallel run settled it
        boolean refund = late;
        if (!late) {
            Settlement order = orders.settlePayment(p.getOrderId(), new SettleRequest(paid, v.failureReason()))
                    .result();
            // Money was taken for an order that can no longer be fulfilled: it is refunded automatically.
            refund = paid && order == Settlement.NOT_PAYABLE;
            if (refund)
                payments.move(
                        p.getId(), to, PaymentStatus.REFUND_REQUIRED, null, null, Times.now(clock));
        }
        announce(outbox, p, refund ? "refund_required" : paid ? "succeeded" : "failed");
        return refund;
    }

    /**
     * Online orders nobody paid for in time are given up on. The gateway is asked first, because the customer may have paid
     * just now. There are no cancellations, so this is the only way an abandoned unpaid order ends.
     */
    public int expireUnpaid() {
        Instant cutoff = clock.instant().minus(WINDOW);
        Set<UUID> stale = new LinkedHashSet<>();
        orders.stalePendingPayment(cutoff, 100).forEach(o -> stale.add(o.id()));
        // Normally the same orders. Also catches a payment left open because we stopped halfway through the last time.
        payments.findByStatusAndCreatedAtBeforeOrderByCreatedAt(PaymentStatus.CREATED, cutoff, Limit.of(100))
                .forEach(p -> stale.add(p.getOrderId()));
        int expired = 0;
        for (UUID orderId : stale) {
            try {
                if (giveUp(orderId)) expired++;
            } catch (RuntimeException e) {
                log.warn("Could not expire unpaid order {}, trying again next time: {}", orderId, e.getMessage());
            }
        }
        return expired;
    }

    private boolean giveUp(UUID orderId) {
        Payment p = payments.findByOrderId(orderId).map(this::reconcile).orElse(null);
        if (p != null && p.getStatus() != PaymentStatus.CREATED) return false; // paid or failed just now
        String reason = "Payment was not completed in time";
        return Boolean.TRUE.equals(tx.execute(s -> {
            if (p != null
                    && payments.move(
                                    p.getId(),
                                    PaymentStatus.CREATED,
                                    PaymentStatus.FAILED,
                                    reason,
                                    null,
                                    Times.now(clock))
                            == 0) return false;
            return orders.settlePayment(orderId, new SettleRequest(false, reason)).result() == Settlement.APPLIED;
        }));
    }

    private Customer payer(UUID customerId, OrderView order) {
        UserSummary u = identity.user(customerId);
        String phone = u.phone() == null ? order.contactPhone() : u.phone();
        return new Customer(
                customerId,
                u.name() == null ? "Customer" : u.name(),
                // Customers sign in by phone only; the gateway insists on an email address.
                u.email() == null ? customerId + "@" + settings.placeholderEmailDomain() : u.email(),
                phone.startsWith("+91") ? phone.substring(3) : phone);
    }

    private Optional<OrderView> ownOrder(UUID customerId, UUID orderId) {
        return orders.find(orderId).filter(o -> o.customerId().equals(customerId));
    }

    private Payment ownPayment(UUID customerId, UUID orderId) {
        return payments.findByOrderId(orderId)
                .filter(p -> p.getCustomerId().equals(customerId))
                .orElseThrow(PaymentService::notFound);
    }

    static void announce(OutboxService outbox, Payment p, String what) {
        outbox.add(
                Topics.PAYMENTS,
                new DomainEvent(
                        "payments.payment." + what,
                        "payment",
                        p.getId().toString(),
                        fields(
                                "orderId", p.getOrderId(),
                                "customerId", p.getCustomerId(),
                                "amount", p.amountText())));
    }

    static AppException notFound() {
        return AppException.notFound("PAYMENT_NOT_FOUND", "Payment not found");
    }
}
