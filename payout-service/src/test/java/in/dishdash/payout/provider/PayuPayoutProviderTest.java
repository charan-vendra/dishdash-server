package in.dishdash.payout.provider;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import in.dishdash.common.web.ProviderHttp;
import in.dishdash.payout.account.PayoutMethod;
import in.dishdash.payout.provider.PayoutProvider.Answer;
import in.dishdash.payout.provider.PayoutProvider.State;
import in.dishdash.payout.provider.PayoutProvider.Status;
import in.dishdash.payout.provider.PayoutProvider.Transfer;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@WireMockTest
class PayuPayoutProviderTest {
    static final UUID ID = UUID.fromString("0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b");
    static final String REF = "0190a1b2c3d47e5f8a9b0c1d2e3f4a5b";
    static final Transfer BANK = new Transfer(
            ID, "3120.50", "Kalyani Biryani House", PayoutMethod.BANK, "123456789012", "SBIN0001234", null);
    static final Transfer UPI = new Transfer(ID, "500.00", "Suresh", PayoutMethod.UPI, null, null, "s@okhdfc");

    final JsonMapper json = JsonMapper.builder().build();
    WireMock wire;
    PayuPayoutProvider payu;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wm) {
        wire = wm.getWireMock();
        String base = wm.getHttpBaseUrl();
        payu = new PayuPayoutProvider(
                ProviderHttp.client(), json, Clock.systemUTC(),
                new PayuPayoutProvider.Settings(
                        "cid", "csecret", "pm1", base + "/transfer", base + "/status", base + "/token"));
        answers("/token", "{\"access_token\":\"tok\",\"expires_in\":3600}");
    }

    void answers(String path, String body) {
        wire.register(post(urlEqualTo(path)).willReturn(aResponse().withBody(body)));
    }

    LoggedRequest sent(String path) {
        return wire.find(postRequestedFor(urlEqualTo(path))).getLast();
    }

    JsonNode item() {
        JsonNode body = json.readTree(sent("/transfer").getBodyAsString());
        assertThat(body.isArray()).isTrue();
        return body.get(0);
    }

    @Test
    void sendsABankTransferWithAToken() {
        answers("/transfer", "{\"status\":0,\"msg\":\"Requests are in process\"}");
        assertThat(payu.transfer(BANK)).isEqualTo(new Answer(true, "Requests are in process"));
        LoggedRequest token = sent("/token");
        assertThat(token.formParameter("grant_type").firstValue()).isEqualTo("client_credentials");
        assertThat(token.formParameter("scope").firstValue()).isEqualTo("create_payout_transactions");
        assertThat(token.formParameter("client_id").firstValue()).isEqualTo("cid");
        LoggedRequest t = sent("/transfer");
        assertThat(t.getHeader("Authorization")).isEqualTo("Bearer tok");
        assertThat(t.getHeader("payoutMerchantId")).isEqualTo("pm1");
        assertThat(item().path("paymentType").asString()).isEqualTo("IMPS");
        assertThat(item().path("amount").asString()).isEqualTo("3120.50");
        assertThat(item().path("merchantRefId").asString()).isEqualTo(REF);
        assertThat(item().path("beneficiaryAccountNumber").asString()).isEqualTo("123456789012");
        assertThat(item().path("beneficiaryIfscCode").asString()).isEqualTo("SBIN0001234");
    }

    @Test
    void sendsAUpiTransferAndReusesTheToken() {
        answers("/transfer", "{\"status\":0}");
        payu.transfer(UPI);
        payu.transfer(UPI);
        wire.verifyThat(1, postRequestedFor(urlEqualTo("/token")));
        assertThat(item().path("paymentType").asString()).isEqualTo("UPI");
        assertThat(item().path("vpa").asString()).isEqualTo("s@okhdfc");
        assertThat(item().has("beneficiaryAccountNumber")).isFalse();
    }

    @Test
    void reportsARefusalWithPayusReason() {
        answers("/transfer", "{\"status\":1,\"data\":[{\"error\":\"Insufficient balance\",\"code\":[1004]}]}");
        assertThat(payu.transfer(UPI)).isEqualTo(new Answer(false, "Insufficient balance"));
    }

    @Test
    void failsClearlyWithoutATokenOrAUsableAnswer() {
        answers("/transfer", "<html>");
        assertThatThrownBy(() -> payu.transfer(UPI)).hasMessageContaining("unexpectedly");
        setUpWithoutToken();
        assertThatThrownBy(() -> payu.transfer(UPI)).hasMessageContaining("token");
    }

    private void setUpWithoutToken() {
        answers("/token", "{\"error\":\"invalid_client\"}");
        String base = sent("/transfer").getAbsoluteUrl().replace("/transfer", "");
        payu = new PayuPayoutProvider(
                ProviderHttp.client(), json, Clock.systemUTC(),
                new PayuPayoutProvider.Settings("c", "s", "m", base + "/transfer", base + "/status", base + "/token"));
    }

    @ParameterizedTest // unknown values are never "paid"
    @CsvSource({
        "SUCCESS, SUCCESS", "FAILED, FAILED", "REVERSED, REVERSED", "QUEUED, PENDING", "SOMETHING_NEW, PENDING"
    })
    void readsTheStatus(String said, State state) {
        answers("/status", ("{\"data\":{\"transactionDetails\":[{\"merchantRefId\":\"other\",\"txnStatus\":\"SUCCESS\"},"
                + "{\"merchantRefId\":\"%s\",\"txnStatus\":\"%s\",\"payuTransactionRefNo\":\"BNK1\"}]}}").formatted(REF, said));
        assertThat(payu.fetchStatus(ID)).isEqualTo(new Status(state, "BNK1", said));
        assertThat(sent("/status").formParameter("merchantRefId").firstValue()).isEqualTo(REF);
    }

    @Test
    void aMissingRecordIsPending() {
        answers("/status", "{\"data\":{\"transactionDetails\":[]}}");
        assertThat(payu.fetchStatus(ID).state()).isEqualTo(State.PENDING);
    }

    @Test
    void readsThePayoutOutOfAWebhook() {
        assertThat(payu.payoutIdFromWebhook(Map.of("merchantReferenceId", REF))).contains(ID);
        assertThat(payu.payoutIdFromWebhook(Map.of("merchantReferenceId", "zzz"))).isEmpty();
        assertThat(payu.payoutIdFromWebhook(Map.of())).isEmpty();
    }
}
