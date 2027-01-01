package in.dishdash.payment.gateway;

import in.dishdash.common.crypto.Hashes;
import in.dishdash.common.error.AppException;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * PayU, UPI Intent, server-to-server (no PayU SDK). We POST {@code _payment} with pg=UPI, bankcode=INTENT, txn_s2s_flow=4;
 * PayU answers with {@code intentURIData}; the customer's app opens it in a UPI app; PayU calls our webhook; we confirm with
 * {@code verify_payment} before marking anything paid.
 *
 * <p>Ported from the previous server. This Java version has only run against a stub: try it on PayU's sandbox before going
 * live, in particular the field names marked "unverified".
 */
@Slf4j
@RequiredArgsConstructor
public class PayuPaymentProvider implements PaymentProvider {
    public record Settings(String key, String salt, String paymentUrl, String verifyUrl, String publicApiUrl) {
        /** Never prints the salt. */
        @Override
        public String toString() {
            return "PayU settings";
        }
    }

    private static final Set<String> FAILURES = Set.of("failure", "failed", "usercancelled", "bounced", "dropped");
    private static final List<String> SIGNED =
            List.of("key", "txnid", "status", "hash", "amount", "productinfo", "firstname", "email");
    private static final Pattern TOKEN_KNOWN = Pattern.compile("token already used", Pattern.CASE_INSENSITIVE);

    private final RestClient http;
    private final JsonMapper json;
    private final Clock clock;
    private final Settings payu;

    @Override
    public String name() {
        return "payu";
    }

    @Override
    public Created create(int orderNumber, String amount, Customer customer, Device device) {
        // PayU transaction ids: letters and digits, at most 25 characters, unique per attempt.
        String txnid = "dd" + Long.toString(clock.millis(), 36) + Hashes.randomHex(5);
        String name = clean(customer.name(), 60);
        Map<String, String> fields = new HashMap<>(Map.of(
                "key", payu.key,
                "txnid", txnid,
                "amount", amount,
                "productinfo", "DishDash order " + orderNumber,
                "firstname", name.isEmpty() ? "Customer" : name,
                "email", customer.email(),
                "phone", customer.phone()));
        fields.put("hash", PayuHashes.request(fields, payu.salt));
        String base = payu.publicApiUrl + "/api/v1/payments";
        fields.putAll(Map.of(
                "surl", base + "/return",
                "furl", base + "/return",
                "notifyurl", base + "/webhook",
                "pg", "UPI",
                "bankcode", "INTENT",
                "txn_s2s_flow", "4",
                "s2s_client_ip", device.ip(),
                "s2s_device_info", first(device.userAgent(), 250)));
        // Unverified field path: the docs show result.intentURIData and metaData.unmappedStatus="pending".
        String intent = post(payu.paymentUrl, fields, "create").path("result").path("intentURIData").asString("");
        if (intent.isEmpty()) {
            log.error("PayU _payment answered without intentURIData for {}", txnid);
            throw gatewayError();
        }
        return new Created(txnid, Action.upi("upi://pay?" + (intent.startsWith("?") ? intent.substring(1) : intent)));
    }

    @Override
    public String parseCallback(Map<String, ?> body) {
        Map<String, String> f = new HashMap<>();
        body.forEach((k, v) -> {
            if (v instanceof String s) f.put(k, s);
        });
        if (!f.keySet().containsAll(SIGNED) || !payu.key.equals(f.get("key"))) throw invalid();
        String expected = PayuHashes.response(f, payu.salt, f.get("additionalCharges"));
        if (!Hashes.safeEquals(expected, f.get("hash").toLowerCase(Locale.ROOT))) throw invalid();
        return f.get("txnid");
    }

    @Override
    public Verdict fetchVerdict(String providerRef, String expectedAmount) {
        JsonNode body = command("verify_payment", providerRef, Map.of(), "verify");
        // status 0 right after creation just means PayU has no record yet: still pending.
        JsonNode tx = body.path("transaction_details").path(providerRef);
        if (!ok(body) || !tx.isObject()) return new Verdict(Outcome.PENDING, null, null);

        String status = text(tx, "status").toLowerCase(Locale.ROOT);
        String id = text(tx, "mihpayid");
        String gatewayPaymentId = id.isEmpty() ? null : id;
        if ("success".equals(status)) {
            // Unverified field names: the amount PayU captured. Only enforced when PayU reports it.
            String paid = Stream.of("transaction_amount", "amt", "amount")
                    .map(n -> text(tx, n))
                    .filter(s -> !s.isEmpty())
                    .findFirst()
                    .orElse(expectedAmount);
            if (!sameAmount(paid, expectedAmount)) {
                log.error("PayU reports {} for {}, expected {}: not marking paid", paid, providerRef, expectedAmount);
                return new Verdict(Outcome.PENDING, null, gatewayPaymentId);
            }
            return new Verdict(Outcome.PAID, null, gatewayPaymentId);
        }
        return FAILURES.contains(status)
                ? new Verdict(Outcome.FAILED, "PayU: " + status, gatewayPaymentId)
                : new Verdict(Outcome.PENDING, null, gatewayPaymentId);
    }

    @Override
    public RefundAnswer refund(String gatewayPaymentId, String amount, String token) {
        JsonNode body = command(
                "cancel_refund_transaction", gatewayPaymentId, Map.of("var2", token, "var3", amount), "refund");
        String message = text(body, "msg");
        // A retry with a token PayU already has means the first request went through.
        return new RefundAnswer(ok(body) || TOKEN_KNOWN.matcher(message).find(), message);
    }

    /**
     * {@code check_action_status} by PayU id lists every capture and refund on a payment. Our refund is the entries whose
     * {@code token} is ours. PayU may try an instant UPI credit first and, when that fails, retry as a bank refund under the
     * same token, so one failed entry is not the end: only "all failed" is. Statuses come in mixed case.
     */
    @Override
    public RefundProgress refundStatus(String gatewayPaymentId, String token) {
        JsonNode body = command("check_action_status", gatewayPaymentId, Map.of("var2", "payuid"), "refund status");
        JsonNode entries = body.path("transaction_details").path(gatewayPaymentId);
        if (!ok(body) || !entries.isContainer())
            return new RefundProgress(RefundState.UNKNOWN, body.path("msg").asString("No answer"));
        List<String> statuses = entries.valueStream()
                .filter(e -> "refund".equals(text(e, "action")) && token.equals(text(e, "token")))
                .map(e -> text(e, "status").trim().toLowerCase(Locale.ROOT))
                .toList();
        if (statuses.isEmpty())
            return new RefundProgress(RefundState.UNKNOWN, "PayU has no refund with our token");
        RefundState state = statuses.contains("success")
                ? RefundState.SUCCEEDED
                : Set.of("failure", "failed").containsAll(statuses)
                        ? RefundState.FAILED
                        // queued, requested (bank offline processing, days), od_hit and anything new: still moving.
                        : RefundState.IN_PROGRESS;
        return new RefundProgress(state, String.join(", ", statuses));
    }

    private JsonNode command(String command, String var1, Map<String, String> more, String what) {
        Map<String, String> form = new HashMap<>(more);
        form.put("key", payu.key);
        form.put("command", command);
        form.put("var1", var1);
        form.put("hash", PayuHashes.command(payu.key, command, var1, payu.salt));
        return post(payu.verifyUrl, form, what);
    }

    private JsonNode post(String url, Map<String, String> fields, String what) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        fields.forEach(form::add);
        String text;
        try {
            text = http.post()
                    .uri(URI.create(url))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(form)
                    .retrieve()
                    .onStatus(s -> true, (req, res) -> {}) // the body says what happened, whatever the HTTP status
                    .body(String.class);
        } catch (RestClientException e) {
            log.error("PayU {} request failed: {}", what, e.getMessage());
            throw gatewayError();
        }
        try {
            return json.readTree(text == null ? "" : text);
        } catch (JacksonException e) {
            // Never log the body: it can echo customer details.
            log.error("PayU {} answered with something that is not JSON", what);
            throw gatewayError();
        }
    }

    private static boolean ok(JsonNode body) {
        return "1".equals(text(body, "status"));
    }

    /** PayU sends ids and amounts as strings or numbers; anything else counts as absent. */
    private static String text(JsonNode n, String field) {
        JsonNode v = n.path(field);
        return v.isString() || v.isNumber() ? v.asString() : "";
    }

    private static boolean sameAmount(String a, String b) {
        try {
            return new BigDecimal(a.trim()).compareTo(new BigDecimal(b)) == 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** PayU wants letters, digits and spaces only in these fields. */
    private static String clean(String s, int max) {
        return first(s.replaceAll("[^A-Za-z0-9 ]", " ").replaceAll("\\s+", " ").trim(), max);
    }

    private static String first(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static AppException gatewayError() {
        return new AppException(
                502,
                "PAYMENT_GATEWAY_ERROR",
                "The payment service is not reachable right now. Please try again.",
                null);
    }

    private static AppException invalid() {
        return AppException.badRequest("INVALID_SIGNATURE", "The payment callback could not be verified");
    }
}
