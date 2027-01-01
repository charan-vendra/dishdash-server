package in.dishdash.payment.gateway;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import in.dishdash.common.crypto.Hashes;
import in.dishdash.common.error.AppException;
import in.dishdash.common.web.ProviderHttp;
import in.dishdash.payment.gateway.PaymentProvider.Action;
import in.dishdash.payment.gateway.PaymentProvider.Created;
import in.dishdash.payment.gateway.PaymentProvider.Customer;
import in.dishdash.payment.gateway.PaymentProvider.Device;
import in.dishdash.payment.gateway.PaymentProvider.Outcome;
import in.dishdash.payment.gateway.PaymentProvider.RefundProgress;
import in.dishdash.payment.gateway.PaymentProvider.RefundState;
import in.dishdash.payment.gateway.PaymentProvider.Verdict;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

@WireMockTest
class PayuPaymentProviderTest {
    static final String KEY = "testkey", SALT = "testsalt", ID = "31543686460", TOKEN = "rf40f35113690a44b7852c";
    static final Customer RAVI = new Customer(UUID.randomUUID(), "Ravi K.", "r@x.in", "9848022338");

    PayuPaymentProvider payu;
    com.github.tomakehurst.wiremock.client.WireMock wire;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wm) {
        wire = wm.getWireMock();
        payu = new PayuPaymentProvider(
                ProviderHttp.client(),
                JsonMapper.builder().build(),
                Clock.systemUTC(),
                new PayuPaymentProvider.Settings(
                        KEY, SALT, wm.getHttpBaseUrl() + "/_payment",
                        wm.getHttpBaseUrl() + "/postservice.php?form=2", "https://api.example.com"));
    }

    void answers(int status, String body) {
        wire.register(any(anyUrl()).willReturn(aResponse().withStatus(status).withBody(body)));
    }

    String sent(String field) {
        LoggedRequest r = wire.getServeEvents().getFirst().getRequest();
        return r.formParameter(field).isPresent() ? r.formParameter(field).firstValue() : null;
    }

    Created create() {
        return payu.create(1042, "10.00", RAVI, new Device("1.2.3.4", "okhttp"));
    }

    // ── hashes (formulas from docs.payu.in)

    static Map<String, String> fields(String... more) {
        Map<String, String> f = new HashMap<>(Map.of(
                "key", KEY, "txnid", "T1", "amount", "10.00", "productinfo", "Order 1", "firstname", "Ravi",
                "email", "r@x.in", "status", "success"));
        for (int i = 0; i < more.length; i += 2) f.put(more[i], more[i + 1]);
        return f;
    }

    @Test
    void hashesFollowTheDocumentedFormulas() {
        assertThat(PayuHashes.request(fields(), SALT))
                .isEqualTo(Hashes.sha512Hex(KEY + "|T1|10.00|Order 1|Ravi|r@x.in|||||||||||" + SALT));
        String response = SALT + "|success|||||||||||r@x.in|Ravi|Order 1|10.00|T1|" + KEY;
        assertThat(PayuHashes.response(fields(), SALT, null)).isEqualTo(Hashes.sha512Hex(response));
        assertThat(PayuHashes.response(fields(), SALT, "2.00")).isEqualTo(Hashes.sha512Hex("2.00|" + response));
        assertThat(PayuHashes.command(KEY, "verify_payment", "T1", SALT))
                .isEqualTo(Hashes.sha512Hex(KEY + "|verify_payment|T1|" + SALT));
    }

    // ── creating

    @Test
    void createsAUpiIntentPayment() {
        answers(200, "{\"result\":{\"intentURIData\":\"pa=m@bank&pn=DishDash&tr=abc&am=10.00&cu=INR\"}}");
        Created c = create();
        assertThat(c.action()).isEqualTo(Action.upi("upi://pay?pa=m@bank&pn=DishDash&tr=abc&am=10.00&cu=INR"));
        assertThat(c.providerRef()).matches("^dd[a-z0-9]{1,23}$").isEqualTo(sent("txnid"));
        assertThat(sent("pg")).isEqualTo("UPI");
        assertThat(sent("bankcode")).isEqualTo("INTENT");
        assertThat(sent("txn_s2s_flow")).isEqualTo("4");
        assertThat(sent("s2s_client_ip")).isEqualTo("1.2.3.4");
        assertThat(sent("firstname")).as("punctuation stripped").isEqualTo("Ravi K");
        assertThat(sent("notifyurl")).isEqualTo("https://api.example.com/api/v1/payments/webhook");
        assertThat(sent("hash"))
                .isEqualTo(Hashes.sha512Hex(KEY + "|" + c.providerRef()
                        + "|10.00|DishDash order 1042|Ravi K|r@x.in|||||||||||" + SALT));
        assertThat(sent("salt")).as("the salt is never sent").isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {"200;{\"result\":{}}", "500;<html>"})
    void failsClearlyWithoutAUsableAnswer(int status, String body) {
        answers(status, body);
        assertThat(catchThrowableOfType(AppException.class, this::create).code()).isEqualTo("PAYMENT_GATEWAY_ERROR");
    }

    // ── callbacks

    static Map<String, String> signed(String... more) {
        Map<String, String> f = fields(more);
        f.put("hash", PayuHashes.response(f, SALT, null));
        return f;
    }

    @Test
    void onlyGenuineCallbacksNameAPayment() {
        assertThat(payu.parseCallback(signed())).isEqualTo("T1");
        Map<String, String> tampered = signed();
        tampered.put("status", "failure");
        Map<String, String> wrong = signed();
        wrong.put("hash", "f".repeat(128));
        for (Map<String, String> bad :
                java.util.List.of(tampered, wrong, signed("key", "other"), Map.of("key", KEY, "txnid", "T1")))
            assertThat(catchThrowableOfType(AppException.class, () -> payu.parseCallback(bad)).code())
                    .isEqualTo("INVALID_SIGNATURE");
    }

    // ── verdicts

    Verdict verdict(String tx) {
        answers(200, "{\"status\":1,\"transaction_details\":{\"T1\":" + tx + "}}");
        return payu.fetchVerdict("T1", "10.00");
    }

    @Test
    void onlySuccessIsPaid() {
        assertThat(verdict("{\"status\":\"success\",\"mihpayid\":123}"))
                .isEqualTo(new Verdict(Outcome.PAID, null, "123"));
        assertThat(sent("command")).isEqualTo("verify_payment");
        assertThat(sent("var1")).isEqualTo("T1");
        assertThat(sent("hash")).isEqualTo(PayuHashes.command(KEY, "verify_payment", "T1", SALT));
        for (String s : new String[] {"failure", "userCancelled", "bounced"})
            assertThat(verdict("{\"status\":\"" + s + "\"}").outcome()).isEqualTo(Outcome.FAILED);
        for (String s : new String[] {"pending", "initiated"})
            assertThat(verdict("{\"status\":\"" + s + "\"}").outcome()).isEqualTo(Outcome.PENDING);
        answers(200, "{\"status\":0,\"transaction_details\":{}}");
        assertThat(payu.fetchVerdict("T1", "10.00").outcome()).isEqualTo(Outcome.PENDING);
    }

    @Test
    void aDifferentAmountIsNotPaid() {
        assertThat(verdict("{\"status\":\"success\",\"transaction_amount\":\"1.00\"}").outcome())
                .isEqualTo(Outcome.PENDING);
        assertThat(verdict("{\"status\":\"success\",\"amt\":\"10.0\"}").outcome()).isEqualTo(Outcome.PAID);
    }

    // ── refunds

    @Test
    void asksForARefundOncePerToken() {
        answers(200, "{\"status\":1,\"msg\":\"Cancel Request Queued\"}");
        assertThat(payu.refund("123", "10.00", "rf1").accepted()).isTrue();
        assertThat(sent("command")).isEqualTo("cancel_refund_transaction");
        assertThat(new String[] {sent("var1"), sent("var2"), sent("var3")}).containsExactly("123", "rf1", "10.00");
        answers(200, "{\"status\":0,\"msg\":\"token already used or request pending\"}");
        assertThat(payu.refund("123", "10.00", "rf1").accepted()).isTrue();
        answers(200, "{\"status\":0,\"msg\":\"Invalid amount\"}");
        assertThat(payu.refund("123", "10.00", "rf1").accepted()).isFalse();
    }

    /** "token:status" entries next to the capture PayU always lists. */
    RefundProgress progress(String... refunds) {
        int[] n = {0};
        String entries = java.util.stream.Stream.of(refunds)
                .map(r -> ",\"%d\":{\"action\":\"refund\",\"token\":\"%s\",\"status\":\"%s\"}"
                        .formatted(n[0]++, r.split(":")[0], r.split(":")[1]))
                .collect(Collectors.joining());
        answers(200, "{\"status\":1,\"transaction_details\":{\"" + ID
                + "\":{\"c\":{\"action\":\"capture\",\"token\":\"\",\"status\":\"SUCCESS\"}" + entries + "}}}");
        return payu.refundStatus(ID, TOKEN);
    }

    @Test
    void anInstantRefundThatFailedIsFollowedByABankRefund() { // what PayU's sandbox really answered
        assertThat(progress(TOKEN + ":failure", TOKEN + ":requested"))
                .isEqualTo(new RefundProgress(RefundState.IN_PROGRESS, "failure, requested"));
        assertThat(sent("command")).isEqualTo("check_action_status");
        assertThat(sent("var1")).isEqualTo(ID);
        assertThat(sent("var2")).isEqualTo("payuid");
    }

    @ParameterizedTest
    @ValueSource(strings = {"success", "SUCCESS", " Success "})
    void anySuccessUnderOurTokenIsSuccess(String word) {
        assertThat(progress(TOKEN + ":failure", TOKEN + ":" + word).state()).isEqualTo(RefundState.SUCCEEDED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"queued", "in progress", "requested", "od_hit", "something new"})
    void anythingElseIsStillMoving(String word) {
        assertThat(progress(TOKEN + ":" + word).state()).isEqualTo(RefundState.IN_PROGRESS);
    }

    @Test
    void failedOnlyWhenAllFailedAndUnknownWithoutOurs() {
        assertThat(progress(TOKEN + ":failure", TOKEN + ":failed").state()).isEqualTo(RefundState.FAILED);
        assertThat(progress("someoneelse:success").state()).isEqualTo(RefundState.UNKNOWN);
        answers(200, "{\"status\":0,\"msg\":\"0 fetched\",\"transaction_details\":{\"" + ID + "\":\"No action\"}}");
        assertThat(payu.refundStatus(ID, TOKEN)).isEqualTo(new RefundProgress(RefundState.UNKNOWN, "0 fetched"));
    }
}
