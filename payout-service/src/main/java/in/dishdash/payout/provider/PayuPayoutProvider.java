package in.dishdash.payout.provider;

import in.dishdash.payout.account.PayoutMethod;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * PayU Payouts (OAuth client-credentials token, then a transfer, then status by merchant reference).
 *
 * <p>Written from PayU's published docs (docs.payu.in) and NOT yet run against PayU. Known doc conflicts and gaps, to settle
 * on the first sandbox run: the transfer body is shown both as a JSON array and as a form field {@code BODY} (JSON is used
 * here); {@code payoutMerchantId} is shown both as a header and a {@code pid} query parameter (header is used); the full list
 * of transfer status values is not published (unknown values stay PENDING, never "paid").
 */
@Slf4j
@RequiredArgsConstructor
public class PayuPayoutProvider implements PayoutProvider {
    public record Settings(
            String clientId,
            String clientSecret,
            String merchantId,
            String transferUrl,
            String statusUrl,
            String tokenUrl) {
        @Override
        public String toString() {
            return "PayU payout settings";
        }
    }

    private record Token(String value, Instant expiresAt) {}

    private final RestClient http;
    private final JsonMapper json;
    private final Clock clock;
    private final Settings payu;
    private Token token;

    /** PayU wants a short merchant reference: our payout id without its hyphens (32 characters, limit 40). */
    static String toRef(UUID payoutId) {
        return payoutId.toString().replace("-", "");
    }

    static Optional<UUID> fromRef(String ref) {
        return ref.matches("(?i)[0-9a-f]{32}")
                ? Optional.of(UUID.fromString(ref.replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5")))
                : Optional.empty();
    }

    @Override
    public String name() {
        return "payu";
    }

    @Override
    public Answer transfer(Transfer t) {
        String ref = toRef(t.payoutId());
        Map<String, Object> item = new LinkedHashMap<>(Map.of(
                "beneficiaryName", t.holderName(),
                "purpose", "DishDash payout",
                "amount", t.amount(),
                "batchId", ref,
                "merchantRefId", ref));
        if (t.method() == PayoutMethod.UPI) {
            item.put("paymentType", "UPI");
            item.put("vpa", t.upiId());
        } else {
            item.put("paymentType", "IMPS");
            item.put("beneficiaryAccountNumber", t.accountNumber());
            item.put("beneficiaryIfscCode", t.ifsc());
        }
        JsonNode r = call(payu.transferUrl, MediaType.APPLICATION_JSON, List.of(item));
        String message = text(r, "msg");
        if ("0".equals(text(r, "status"))) return new Answer(true, message.isEmpty() ? "In process" : message);
        String error = text(r.path("data").path(0), "error");
        return new Answer(false, !error.isEmpty() ? error : !message.isEmpty() ? message : "Refused");
    }

    @Override
    public Status fetchStatus(UUID payoutId) {
        String ref = toRef(payoutId);
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("merchantRefId", ref);
        form.add("page", "1");
        form.add("pageSize", "10");
        JsonNode tx = call(payu.statusUrl, MediaType.APPLICATION_FORM_URLENCODED, form)
                .path("data")
                .path("transactionDetails")
                .valueStream()
                .filter(n -> ref.equals(text(n, "merchantRefId")))
                .findFirst()
                .orElse(null);
        // No record yet: PayU says to treat it as unidentified or pending.
        if (tx == null) return new Status(State.PENDING, null, "Not found yet");
        String status = text(tx, "txnStatus").toUpperCase(Locale.ROOT);
        State state = switch (status) {
            case "SUCCESS", "COMPLETED", "PAID" -> State.SUCCESS;
            case "FAILED", "FAILURE", "REJECTED", "CANCELLED" -> State.FAILED;
            case "REVERSED" -> State.REVERSED;
            default -> State.PENDING;
        };
        String message = text(tx, "msg");
        return new Status(
                state,
                firstOf(tx, "bankReferenceId", "payuTransactionRefNo").orElse(null),
                message.isEmpty() ? status : message);
    }

    @Override
    public Optional<UUID> payoutIdFromWebhook(Map<String, ?> body) {
        return Stream.of("merchantReferenceId", "merchantRefId")
                .map(body::get)
                .filter(v -> v instanceof String || v instanceof Number)
                .map(String::valueOf)
                .findFirst()
                .flatMap(PayuPayoutProvider::fromRef);
    }

    private synchronized String accessToken() {
        Instant now = clock.instant();
        if (token != null && token.expiresAt.isAfter(now.plusSeconds(30))) return token.value;
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", payu.clientId);
        form.add("client_secret", payu.clientSecret);
        form.add("scope", "create_payout_transactions");
        JsonNode r = post(payu.tokenUrl, MediaType.APPLICATION_FORM_URLENCODED, form, null);
        String value = text(r, "access_token");
        if (value.isEmpty()) {
            log.error("PayU payout token request failed");
            throw new IllegalStateException("Could not get a PayU payout token");
        }
        token = new Token(value, now.plusSeconds(r.path("expires_in").asLong(300)));
        return token.value;
    }

    private JsonNode call(String url, MediaType type, Object body) {
        return post(url, type, body, accessToken());
    }

    private JsonNode post(String url, MediaType type, Object body, String bearer) {
        String text = http.post()
                .uri(URI.create(url))
                .contentType(type)
                .headers(h -> {
                    if (bearer == null) return;
                    h.setBearerAuth(bearer);
                    h.set("payoutMerchantId", payu.merchantId);
                })
                .body(body)
                .retrieve()
                .onStatus(s -> true, (req, res) -> {}) // the body says what happened, whatever the HTTP status
                .body(String.class);
        try {
            return json.readTree(text == null ? "" : text);
        } catch (JacksonException e) {
            // Never log the body: it can echo bank details.
            log.error("A PayU payout call answered with something that is not JSON");
            throw new IllegalStateException("PayU payout service answered unexpectedly");
        }
    }

    private static Optional<String> firstOf(JsonNode n, String... fields) {
        return Stream.of(fields).map(f -> text(n, f)).filter(s -> !s.isEmpty()).findFirst();
    }

    private static String text(JsonNode n, String field) {
        JsonNode v = n.path(field);
        return v.isString() || v.isNumber() ? v.asString() : "";
    }
}
