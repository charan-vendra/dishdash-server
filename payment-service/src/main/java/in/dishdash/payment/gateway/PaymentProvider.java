package in.dishdash.payment.gateway;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The seam between DishDash and a payment gateway. Everything gateway-specific lives behind this interface.
 *
 * <p>Trust model: a callback only ever tells us WHICH payment to look at. The state of that payment is then read from the
 * gateway over our own authenticated request ({@link #fetchVerdict}). Nothing the customer's phone or an incoming request
 * claims can mark an order paid.
 */
public interface PaymentProvider {
    /**
     * What the customer's app does next. UPI_INTENT: open the {@code upi://pay?...} link in a UPI app, then wait for the
     * server to confirm. DEV_SIMULATOR (development only): show buttons that call the simulate endpoints.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Action(Type type, String intentUri) {
        public enum Type {
            DEV_SIMULATOR,
            UPI_INTENT
        }

        public static final Action SIMULATOR = new Action(Type.DEV_SIMULATOR, null);

        public static Action upi(String intentUri) {
            return new Action(Type.UPI_INTENT, intentUri);
        }
    }

    /** {@code email} is a generated placeholder when the customer gave none; {@code phone} has 10 digits. */
    record Customer(UUID id, String name, String email, String phone) {}

    /** The paying device, which the gateway wants for its fraud checks. */
    record Device(String ip, String userAgent) {}

    record Created(String providerRef, Action action) {}

    enum Outcome {
        PAID,
        FAILED,
        PENDING
    }

    /** The gateway's own statement about one payment. {@code gatewayPaymentId} is needed to refund it. */
    record Verdict(Outcome outcome, String failureReason, String gatewayPaymentId) {}

    record RefundAnswer(boolean accepted, String message) {}

    enum RefundState {
        /** Money returned. */
        SUCCEEDED,
        /** Still moving; a bank can take days. */
        IN_PROGRESS,
        /** Every attempt failed. */
        FAILED,
        /** The gateway has no record of it, or gave no usable answer. */
        UNKNOWN
    }

    /** {@code detail} is the gateway's own wording, for logs and for a person; never shown to customers. */
    record RefundProgress(RefundState state, String detail) {}

    String name();

    Created create(int orderNumber, String amount, Customer customer, Device device);

    /** Checks the signature and returns which payment (our reference) the callback is about. Throws if it is not genuine. */
    String parseCallback(Map<String, ?> body);

    Verdict fetchVerdict(String providerRef, String expectedAmount);

    /** Refunds a captured payment in full. The same token twice is still one refund. */
    RefundAnswer refund(String gatewayPaymentId, String amount, String token);

    RefundProgress refundStatus(String gatewayPaymentId, String token);

    /** Only the simulator answers; a real gateway must not. */
    default Optional<Map<String, Object>> simulateCallback(String providerRef, boolean success) {
        return Optional.empty();
    }
}
