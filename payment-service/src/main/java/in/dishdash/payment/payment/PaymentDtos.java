package in.dishdash.payment.payment;

import in.dishdash.common.money.Money;
import in.dishdash.common.paging.PageQuery;
import in.dishdash.payment.gateway.PaymentProvider.Action;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class PaymentDtos {
    private PaymentDtos() {}

    /** For the paying customer. {@code action} is present while the payment waits for them. */
    public record PaymentView(
            UUID id,
            UUID orderId,
            PaymentStatus status,
            String amount,
            String currency,
            String provider,
            String failureReason,
            Action action) {
        static PaymentView of(Payment p) {
            Action action = null;
            if (p.getStatus() == PaymentStatus.CREATED) {
                if (p.getIntentUri() != null) action = Action.upi(p.getIntentUri());
                else if ("dev".equals(p.getProvider())) action = Action.SIMULATOR;
            }
            return new PaymentView(
                    p.getId(),
                    p.getOrderId(),
                    p.getStatus(),
                    p.amountText(),
                    p.getCurrency(),
                    p.getProvider(),
                    p.getFailureReason(),
                    action);
        }
    }

    public static class AdminQuery extends PageQuery {
        public PaymentStatus status;

        @Size(max = 100)
        public String q;
    }

    /** Deliberately leaves out the UPI link and the refund token. */
    public record AdminPayment(
            UUID id,
            UUID orderId,
            UUID customerId,
            String amount,
            String currency,
            String provider,
            String providerRef,
            String gatewayPaymentId,
            PaymentStatus status,
            String failureReason,
            Instant refundRequestedAt,
            Instant settledAt,
            Instant createdAt) {
        static AdminPayment of(Payment p) {
            return new AdminPayment(
                    p.getId(),
                    p.getOrderId(),
                    p.getCustomerId(),
                    p.amountText(),
                    p.getCurrency(),
                    p.getProvider(),
                    p.getProviderRef(),
                    p.getGatewayPaymentId(),
                    p.getStatus(),
                    p.getFailureReason(),
                    p.getRefundRequestedAt(),
                    p.getSettledAt(),
                    p.getCreatedAt());
        }
    }

    public record Total(PaymentStatus status, long count, String amount) {
        static Total of(PaymentRepository.StatusTotal t) {
            return new Total(t.status(), t.count(), Money.format(t.amount()));
        }
    }
}
