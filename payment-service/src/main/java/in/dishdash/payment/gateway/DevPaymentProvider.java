package in.dishdash.payment.gateway;

import in.dishdash.common.crypto.Hashes;
import in.dishdash.common.error.AppException;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;

/**
 * SIMULATED gateway for development and staging. No money moves and nothing leaves this process. It still signs and verifies
 * its callbacks and answers "what happened to this payment" the way a real gateway would, so the real callback path is
 * exercised end to end.
 */
@Slf4j
public class DevPaymentProvider implements PaymentProvider {
    private final String secret = Hashes.randomToken();
    private final Map<String, Outcome> verdicts = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return "dev";
    }

    @Override
    public Created create(int orderNumber, String amount, Customer customer, Device device) {
        return new Created("dev_" + Hashes.randomHex(16), Action.SIMULATOR);
    }

    @Override
    public Optional<Map<String, Object>> simulateCallback(String providerRef, boolean success) {
        String status = success ? "SUCCESS" : "FAILURE";
        return Optional.of(Map.of(
                "providerRef", providerRef, "status", status, "signature", sign(providerRef, status)));
    }

    @Override
    public String parseCallback(Map<String, ?> body) {
        if (!(body.get("providerRef") instanceof String ref)
                || !(body.get("status") instanceof String status)
                || !(body.get("signature") instanceof String signature)
                || !Hashes.safeEquals(sign(ref, status), signature))
            throw AppException.badRequest("INVALID_SIGNATURE", "The payment callback could not be verified");
        verdicts.put(ref, "SUCCESS".equals(status) ? Outcome.PAID : Outcome.FAILED);
        return ref;
    }

    @Override
    public Verdict fetchVerdict(String providerRef, String expectedAmount) {
        return switch (verdicts.getOrDefault(providerRef, Outcome.PENDING)) {
            case PAID -> new Verdict(Outcome.PAID, null, "devpay_" + providerRef);
            case FAILED -> new Verdict(Outcome.FAILED, "Payment failed (simulated)", null);
            case PENDING -> new Verdict(Outcome.PENDING, null, null);
        };
    }

    @Override
    public RefundAnswer refund(String gatewayPaymentId, String amount, String token) {
        log.warn("[DEV REFUND] {} for {} (token {}); no money moves", amount, gatewayPaymentId, token);
        return new RefundAnswer(true, "Simulated refund");
    }

    @Override
    public RefundProgress refundStatus(String gatewayPaymentId, String token) {
        return new RefundProgress(RefundState.SUCCEEDED, "Simulated refund completed");
    }

    private String sign(String providerRef, String status) {
        return Hashes.hmacHex(secret, providerRef + "|" + status);
    }
}
