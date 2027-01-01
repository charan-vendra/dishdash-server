package in.dishdash.payout.provider;

import in.dishdash.payout.account.PayoutMethod;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The seam between DishDash and the service that moves money to bank accounts. Same trust model as payments: a webhook only
 * names a payout; its real state is read from the provider ({@link #fetchStatus}).
 */
public interface PayoutProvider {
    /** {@code payoutId} is the provider's unique reference, so a repeated request cannot pay twice. */
    record Transfer(
            UUID payoutId,
            String amount,
            String holderName,
            PayoutMethod method,
            String accountNumber,
            String ifsc,
            String upiId) {
        /** Never prints bank details. */
        @Override
        public String toString() {
            return "Transfer[" + payoutId + "]";
        }
    }

    /** {@code accepted = false}: the provider refused the request outright. */
    record Answer(boolean accepted, String message) {}

    enum State {
        SUCCESS,
        FAILED,
        REVERSED,
        PENDING
    }

    record Status(State state, String bankReference, String message) {}

    String name();

    Answer transfer(Transfer t);

    Status fetchStatus(UUID payoutId);

    /** Which payout a webhook is about. The webhook is NOT trusted for anything else. */
    Optional<UUID> payoutIdFromWebhook(Map<String, ?> body);
}
