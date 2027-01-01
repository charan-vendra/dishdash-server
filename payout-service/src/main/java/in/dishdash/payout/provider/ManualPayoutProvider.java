package in.dishdash.payout.provider;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * MANUAL payouts: nothing is sent anywhere. The daily run creates the payout as usual and it waits (PROCESSING) until an
 * admin has paid it by bank or UPI and marks it paid or failed in the console.
 *
 * <p>Moving to automatic payouts later is one setting (PAYOUT_PROVIDER=payu): payouts already waiting stay manual (each one
 * remembers the provider that created it) and new ones are sent by PayU.
 */
public class ManualPayoutProvider implements PayoutProvider {
    public static final String NAME = "manual";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public Answer transfer(Transfer t) {
        return new Answer(true, "Waiting for a manual transfer");
    }

    @Override
    public Status fetchStatus(UUID payoutId) {
        return new Status(State.PENDING, null, "Waiting for a manual transfer");
    }

    @Override
    public Optional<UUID> payoutIdFromWebhook(Map<String, ?> body) {
        return Optional.empty(); // nothing calls us back for a manual transfer
    }
}
