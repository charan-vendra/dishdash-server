package in.dishdash.payout;

import static in.dishdash.common.testing.Api.body;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import in.dishdash.common.clients.OrderView;
import in.dishdash.common.events.Inbox;
import in.dishdash.common.testing.Events;
import in.dishdash.payout.payout.PayoutDtos.RunResult;
import in.dishdash.payout.provider.PayoutProvider;
import in.dishdash.payout.provider.PayoutProvider.Answer;
import in.dishdash.payout.provider.PayoutProvider.State;
import in.dishdash.payout.provider.PayoutProvider.Status;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;

class PayoutIT extends PayoutTest {
    @MockitoSpyBean
    PayoutProvider provider;

    @Autowired
    Inbox inbox;

    // ── what a delivered order earns

    UUID order(String status, UUID courier, String fee) {
        UUID id = UUID.randomUUID();
        when(orders.find(id))
                .thenReturn(Optional.of(new OrderView(
                        id, 1042, UUID.randomUUID(), restaurantId, "Kalyani", "x", "x", 16.5, 80.6, courier, null,
                        status, null, "ONLINE", "538.00", fee, "600.00", null, "+919848011111", "x", null, 16.5, 80.6,
                        2, null, Instant.now(), List.of())));
        return id;
    }

    void delivered(UUID order) {
        new Events(inbox).deliver("orders.order.delivered", order, Map.of());
    }

    @Test
    void aDeliveredOrderEarnsBothSidesOnce() {
        UUID id = order("DELIVERED", courierId, "40.00");
        delivered(id);
        delivered(id);
        assertThat(count("payouts.earnings")).isEqualTo(2);
        JsonNode r = api.as(owner).get(RESTAURANT + "/earnings").expect(200).json().path("items").get(0);
        assertThat(r.path("orderNumber").asInt()).isEqualTo(1042);
        assertThat(r.path("gross").asString()).isEqualTo("538.00");
        assertThat(r.path("commissionPercent").asString()).isEqualTo("10.00");
        assertThat(r.path("commission").asString()).isEqualTo("53.80");
        assertThat(r.path("net").asString()).isEqualTo("484.20");
        assertThat(r.path("inPayout").asBoolean(true)).isFalse();
        assertThat(api.as(owner).get(RESTAURANT + "/summary").expect(200).json().toString())
                .isEqualTo("{\"owed\":\"484.20\",\"inPayout\":\"0.00\",\"paid\":\"0.00\",\"minimumPayout\":\"3000.00\"}");
        assertThat(api.as(courier).get(COURIER + "/summary").expect(200).json().toString())
                .isEqualTo("{\"owed\":\"38.00\",\"inPayout\":\"0.00\",\"paid\":\"0.00\",\"minimumPayout\":\"500.00\"}");
        api.as(courier).get(RESTAURANT + "/summary").expect(403);
        api.get(RESTAURANT + "/summary").expect(401);
    }

    @Test
    void earnsNothingWithoutADeliveryOrACourier() {
        delivered(order("PICKED_UP", courierId, "40.00"));
        assertThat(count("payouts.earnings")).isZero();
        delivered(order("DELIVERED", null, "40.00"));
        delivered(order("DELIVERED", courierId, "0.00"));
        assertThat(count("earnings", "beneficiary_type = 'RESTAURANT'")).isEqualTo(2);
        assertThat(count("earnings", "beneficiary_type = 'COURIER'")).isZero();
    }

    // ── accounts

    @Test
    void theAccountNumberIsEncryptedAndNeverShown() {
        api.as(owner).get(RESTAURANT + "/account").expect(404, "PAYOUT_ACCOUNT_NOT_FOUND");
        JsonNode a = api.as(owner).put(RESTAURANT + "/account", changed(BANK, "accountNumber", "1234 5678 9012"))
                .expect(200).json();
        assertThat(a.path("accountLast4").asString()).isEqualTo("9012");
        assertThat(a.path("ifsc").asString()).isEqualTo("SBIN0001234");
        assertThat(a.path("status").asString()).isEqualTo("PENDING_VERIFICATION");
        assertThat(a.toString()).doesNotContain("123456789012");
        assertThat(db.sql("SELECT account_number_enc FROM payouts.payout_accounts").query(String.class).single())
                .isNotBlank()
                .doesNotContain("123456789012");
        assertThat(api.as(owner).get(RESTAURANT + "/account").expect(200).json()).isEqualTo(a);
    }

    @Test
    void refusesAccountsThatCannotBePaid() {
        for (Map<String, Object> bad : List.of(
                changed(BANK, "ifsc", "NOPE"),
                changed(BANK, "accountNumber", "123"),
                changed(UPI, "upiId", "not a upi"),
                body("holderName", "X Y", "method", "BANK")))
            api.as(owner).put(RESTAURANT + "/account", bad).expect(400, "INVALID_PAYOUT_ACCOUNT");
        api.as(owner).put(RESTAURANT + "/account", changed(UPI, "method", "CASH")).expect(400, "VALIDATION_ERROR");
    }

    @Test
    void onlyFinanceReviewsAndAnEditStartsOver() {
        String id = save(COURIER, BANK);
        String url = ADMIN + "/accounts/" + id;
        JsonNode waiting = api.as(finance).get(ADMIN + "/accounts?status=PENDING_VERIFICATION").expect(200).json();
        assertThat(waiting.path("total").asInt()).isEqualTo(1);
        assertThat(waiting.toString()).doesNotContain("123456789012");
        api.as(ops).post(url + "/verify").expect(403);
        api.as(finance).post(url + "/verify").expect(200);
        api.as(finance).post(url + "/verify").expect(409, "INVALID_STATE");
        api.as(finance).post(ADMIN + "/accounts/" + UUID.randomUUID() + "/verify").expect(404, "PAYOUT_ACCOUNT_NOT_FOUND");
        assertThat(audited("payout_account.verified")).hasSize(1);

        assertThat(save(COURIER, UPI)).as("the same account, edited").isEqualTo(id);
        assertThat(count("payout_accounts", "status = 'PENDING_VERIFICATION' AND account_number_enc IS NULL")).isOne();
        api.as(finance).post(url + "/reject", body("reason", "no")).expect(400);
        JsonNode r = api.as(finance).post(url + "/reject", body("reason", "The name does not match")).expect(200).json();
        assertThat(r.path("status").asString()).isEqualTo("REJECTED");
        assertThat(r.path("statusReason").asString()).isEqualTo("The name does not match");
    }

    // ── the daily run

    RunResult run() {
        return payouts.runDaily();
    }

    @Test
    void paysOnlyFromTheMinimum() {
        verified(RESTAURANT, BANK);
        verified(COURIER, UPI);
        earn("RESTAURANT", "1200.00");
        earn("RESTAURANT", "1799.99");
        earn("COURIER", "499.99");
        assertThat(run()).isEqualTo(new RunResult(0, 0));
        earn("RESTAURANT", "0.01");
        earn("COURIER", "0.01");
        assertThat(run()).isEqualTo(new RunResult(2, 0));
        assertThat(db.sql("SELECT amount::text FROM payouts.payouts p ORDER BY p.amount DESC").query(String.class).list())
                .containsExactly("3000.00", "500.00");
    }

    @Test
    void sendsOnceAndIsPaidWhenTheProviderConfirms() {
        verified(RESTAURANT, BANK);
        earn("RESTAURANT", "3100.00");
        run();
        verify(provider).transfer(argThat(t -> t.amount().equals("3100.00")
                && t.accountNumber().equals("123456789012")
                && t.ifsc().equals("SBIN0001234")));
        assertThat(payout("status")).isEqualTo("PROCESSING");
        assertThat(payout("submitted_at")).isNotNull();
        payouts.reconcile();
        assertThat(payout("status")).isEqualTo("PAID");
        assertThat(payout("bank_reference")).startsWith("DEV");
        assertThat(payout("paid_at")).isNotNull();
        assertThat(run()).isEqualTo(new RunResult(0, 0));
        verify(provider, times(1)).transfer(any());
        JsonNode s = api.as(owner).get(RESTAURANT + "/summary").json();
        assertThat(s.path("owed").asString()).isEqualTo("0.00");
        assertThat(s.path("paid").asString()).isEqualTo("3100.00");
    }

    @Test
    void overlappingRunsPayOnce() {
        verified(RESTAURANT, BANK);
        earn("RESTAURANT", "3500.00");
        List<RunResult> r = together(this::run, this::run, this::run);
        assertThat(r.stream().mapToInt(RunResult::started).sum()).isEqualTo(1);
        assertThat(count("payouts.payouts")).isEqualTo(1);
        verify(provider, times(1)).transfer(any());
    }

    @Test
    void keepsAccruingUntilTheAccountIsVerified() {
        earn("RESTAURANT", "3500.00");
        assertThat(run()).isEqualTo(new RunResult(0, 1));
        String id = save(RESTAURANT, BANK);
        assertThat(run()).isEqualTo(new RunResult(0, 1));
        api.as(finance).post(ADMIN + "/accounts/" + id + "/verify").expect(200);
        assertThat(run()).isEqualTo(new RunResult(1, 0));
    }

    @Test
    void aRefusedTransferIsOwedAgain() {
        verified(RESTAURANT, BANK);
        earn("RESTAURANT", "3500.00");
        doReturn(new Answer(false, "Insufficient balance")).when(provider).transfer(any());
        run();
        assertThat(payout("status")).isEqualTo("FAILED");
        assertThat(payout("failure_reason")).isEqualTo("Refused by the payout provider: Insufficient balance");
        assertThat(count("earnings", "payout_id IS NULL")).isEqualTo(1);
        reset(provider);
        assertThat(run()).isEqualTo(new RunResult(1, 0));
    }

    @Test
    void anUnreachableProviderIsNeverAskedToPayTwice() {
        verified(RESTAURANT, BANK);
        earn("RESTAURANT", "3500.00");
        doThrow(new IllegalStateException("timeout")).when(provider).transfer(any());
        run();
        assertThat(payout("status")).isEqualTo("PROCESSING");
        assertThat(payout("submitted_at")).isNull();
        assertThat(run()).isEqualTo(new RunResult(0, 0));
        verify(provider, times(1)).transfer(any());
        doThrow(new IllegalStateException("timeout")).when(provider).fetchStatus(any());
        payouts.reconcile();
        assertThat(payout("status")).isEqualTo("PROCESSING");
        doReturn(new Status(State.SUCCESS, "UTR1", "ok")).when(provider).fetchStatus(any());
        payouts.reconcile();
        assertThat(payout("status")).isEqualTo("PAID");
    }

    @Test
    void aFailedTransferIsOwedAgain() {
        verified(RESTAURANT, BANK);
        earn("RESTAURANT", "3500.00");
        run();
        doReturn(new Status(State.FAILED, null, "")).when(provider).fetchStatus(any());
        payouts.reconcile();
        assertThat(payout("failure_reason")).isEqualTo("Transfer failed");
        assertThat(count("earnings", "payout_id IS NULL")).isEqualTo(1);
        assertThat(run()).as("the account is still good").isEqualTo(new RunResult(1, 0));
    }

    @Test
    void aReversalSendsTheAccountBackToReview() {
        verified(RESTAURANT, BANK);
        earn("RESTAURANT", "3500.00");
        run();
        doReturn(new Status(State.REVERSED, null, "Returned by bank")).when(provider).fetchStatus(any());
        payouts.reconcile();
        assertThat(payout("status")).isEqualTo("REVERSED");
        assertThat(payout("paid_at")).isNotNull();
        assertThat(count("earnings", "payout_id IS NULL")).isEqualTo(1);
        JsonNode a = api.as(owner).get(RESTAURANT + "/account").json();
        assertThat(a.path("status").asString()).isEqualTo("PENDING_VERIFICATION");
        assertThat(a.path("statusReason").asString()).startsWith("The last transfer was returned by the bank.");
        assertThat(run()).isEqualTo(new RunResult(0, 1));
    }

    // ── admin, history, webhook

    @Test
    void financeCanRunItNowAndListPayouts() {
        verified(RESTAURANT, BANK);
        earn("RESTAURANT", "3500.00");
        api.as(ops).post(ADMIN + "/run").expect(403);
        api.as(ops).get(ADMIN).expect(403);
        assertThat(api.as(finance).post(ADMIN + "/run").expect(200).text()).isEqualTo("{\"started\":1,\"skipped\":0}");
        JsonNode list = api.as(finance).get(ADMIN + "?type=RESTAURANT&status=PROCESSING").expect(200).json();
        assertThat(list.path("total").asInt()).isEqualTo(1);
        JsonNode p = list.path("items").get(0);
        assertThat(p.path("amount").asString()).isEqualTo("3500.00");
        assertThat(p.path("provider").asString()).isEqualTo("dev");
        assertThat(api.as(finance).get(ADMIN + "?type=COURIER").json().path("total").asInt()).isZero();
        assertThat(api.as(owner).get(RESTAURANT + "/history").expect(200).json().path("items").get(0)).isEqualTo(p);
        assertThat(api.as(courier).get(COURIER + "/history").json().path("items")).isEmpty();
    }

    @Test
    void aWebhookIsNeverBelieved() {
        String url = "/api/v1/payouts/webhook";
        assertThat(api.post(url, body("payoutId", UUID.randomUUID())).expect(200).text()).isEqualTo("{\"received\":true}");
        api.post(url, body("payoutId", "nonsense")).expect(200);
        api.post(url).expect(200);
        verify(provider, never()).fetchStatus(any());
        verified(RESTAURANT, BANK);
        earn("RESTAURANT", "3500.00");
        doThrow(new IllegalStateException("timeout")).when(provider).transfer(any());
        run();
        Map<String, Object> claim = body("payoutId", payout("id"), "event", "TRANSFER_SUCCESS");
        api.post(url, claim).expect(200);
        assertThat(payout("status")).as("the provider never confirmed it").isEqualTo("PROCESSING");
        doReturn(new Status(State.SUCCESS, "UTR1", "ok")).when(provider).fetchStatus(any());
        api.post(url, claim).expect(200);
        assertThat(payout("status")).isEqualTo("PAID");
    }
}
