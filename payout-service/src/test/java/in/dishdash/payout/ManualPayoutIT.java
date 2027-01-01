package in.dishdash.payout;

import static in.dishdash.common.testing.Api.body;
import static org.assertj.core.api.Assertions.assertThat;

import in.dishdash.common.testing.Api;
import in.dishdash.payout.payout.PayoutDtos.RunResult;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

@TestPropertySource(properties = "dishdash.payout.provider=manual")
class ManualPayoutIT extends PayoutTest {
    static final String MANUAL = ADMIN + "/manual";

    @BeforeEach
    void twoPayoutsWait() {
        verified(RESTAURANT, BANK);
        verified(COURIER, UPI);
        earn("RESTAURANT", "3500.00");
        earn("COURIER", "600.00");
        assertThat(payouts.runDaily()).isEqualTo(new RunResult(2, 0));
    }

    JsonNode queue() {
        return api.as(finance).get(MANUAL).expect(200).json();
    }

    JsonNode bank() {
        return queue().path("items").valueStream()
                .filter(i -> i.path("method").asString().equals("BANK")).findFirst().orElseThrow();
    }

    String bankPayout() {
        return bank().path("payout").path("id").asString();
    }

    void editBankAccount() {
        save(RESTAURANT, changed(BANK, "accountNumber", "999999999999"));
    }

    static Map<String, Object> item(Object id, String reference) {
        return body("payoutId", id, "reference", reference);
    }

    Api.Response paid(Object... items) {
        return api.as(finance).post(MANUAL + "/paid", body("items", List.of(items)));
    }

    @Test
    void payoutsWaitForAPerson() {
        payouts.reconcile();
        assertThat(count("payouts", "status = 'PROCESSING' AND provider = 'manual'")).isEqualTo(2);
        JsonNode q = queue();
        assertThat(q.path("count").asInt()).isEqualTo(2);
        assertThat(q.path("total").asString()).isEqualTo("4100.00");
        assertThat(q.toString()).doesNotContain("123456789012");
        JsonNode b = bank();
        assertThat(b.path("holderName").asString()).isEqualTo("Kalyani Biryani House");
        assertThat(b.path("accountLast4").asString()).isEqualTo("9012");
        assertThat(b.path("accountVerified").asBoolean()).isTrue();
        assertThat(b.path("orderCount").asInt()).isEqualTo(1);
        assertThat(b.path("payout").path("amount").asString()).isEqualTo("3500.00");
        api.as(ops).get(MANUAL).expect(403);
    }

    @Test
    void doesNotPileASecondPayoutOnAnUnpaidOne() {
        earn("RESTAURANT", "3200.00");
        assertThat(payouts.runDaily()).isEqualTo(new RunResult(0, 1));
        assertThat(count("payouts.payouts")).isEqualTo(2);
    }

    @Test
    void theExportHasFullDetailsAndIsAudited() {
        Api.Response r = api.as(finance).get(MANUAL + "/export").expect(200);
        assertThat(r.raw().getContentType()).startsWith("text/csv");
        assertThat(r.raw().getHeader("Content-Disposition"))
                .matches("attachment; filename=\"dishdash-payouts-\\d{4}-\\d{2}-\\d{2}\\.csv\"");
        assertThat(r.raw().getHeader("Cache-Control")).contains("no-store");
        assertThat(r.text().split("\r\n")).hasSize(3);
        assertThat(r.text())
                .contains("Kalyani Biryani House,BANK,123456789012,SBIN0001234,,3500.00,1,")
                .contains("suresh@okhdfc,600.00,");
        JsonNode a = audited("payout.manual_exported").getFirst();
        assertThat(a.path("actorId").asString()).isEqualTo(financeId.toString());
        assertThat(a.path("targetId").isNull() || a.path("targetId").isMissingNode()).isTrue();
        assertThat(a.path("after").path("count").asInt()).isEqualTo(2);
        assertThat(a.path("after").path("total").asString()).isEqualTo("4100.00");
        assertThat(a.toString()).doesNotContain("123456789012");
        api.as(ops).get(MANUAL + "/export").expect(403);
        api.get(MANUAL + "/export").expect(401);
    }

    @Test
    void anEditedAccountIsNotPaidUntilVerifiedAgain() {
        editBankAccount();
        String csv = api.as(finance).get(MANUAL + "/export").expect(200).text();
        assertThat(csv).doesNotContain("999999999999", "123456789012");
        assertThat(csv.split("\r\n")).hasSize(2);
        assertThat(bank().path("accountVerified").asBoolean(true)).isFalse();
        assertThat(paid(item(bankPayout(), "UTR-TOO-SOON")).expect(200).json().path("results").get(0).path("code").asString())
                .isEqualTo("ACCOUNT_NOT_VERIFIED");
        assertThat(count("payouts", "status = 'PROCESSING'")).isEqualTo(2);
    }

    @Test
    void recordsWhatWasPaidOnce() {
        String first = bankPayout();
        JsonNode r = paid(
                        item(UUID.randomUUID(), "UTR-NOPE"), item(first, "UTR20261111A"), item(first, "UTR-DUPLICATE"))
                .expect(200).json().path("results");
        assertThat(r).hasSize(2);
        assertThat(r.get(0).path("code").asString()).isEqualTo("NOT_AWAITING_PAYMENT");
        assertThat(r.get(1).toString()).isEqualTo("{\"payoutId\":\"" + first + "\",\"ok\":true}");
        assertThat(count("payouts", "status = 'PAID' AND bank_reference = 'UTR20261111A' AND paid_at IS NOT NULL")).isOne();
        assertThat(queue().path("count").asInt()).isEqualTo(1);
        assertThat(api.as(owner).get(RESTAURANT + "/summary").json().path("paid").asString()).isEqualTo("3500.00");
        assertThat(paid(item(first, "UTR20261111A")).json().path("results").get(0).path("ok").asBoolean(true)).isFalse();
        assertThat(audited("payout.manual_paid")).hasSize(1);
        assertThat(audited("payout.manual_paid").getFirst().path("after").path("reference").asString())
                .isEqualTo("UTR20261111A");
    }

    @Test
    void checksTheRequest() {
        paid().expect(400, "VALIDATION_ERROR");
        paid(item("not-a-uuid", "UTR12345")).expect(400, "VALIDATION_ERROR");
        paid(item(UUID.randomUUID(), "ab")).expect(400, "VALIDATION_ERROR");
        paid(item(UUID.randomUUID(), "bad reference!")).expect(400, "VALIDATION_ERROR");
        api.as(ops).post(MANUAL + "/paid", body("items", List.of(item(UUID.randomUUID(), "UTR12345")))).expect(403);
    }

    @Test
    void oneThatCouldNotBePaidIsTriedAgain() {
        String id = bankPayout();
        String url = MANUAL + "/" + id + "/failed";
        assertThat(api.as(finance).post(url, body("reason", "Account closed, bank returned it")).expect(200).text())
                .isEqualTo("{\"recorded\":true}");
        assertThat(count("payouts", "status = 'FAILED' AND failure_reason = 'Account closed, bank returned it'")).isOne();
        assertThat(count("earnings", "payout_id = '" + id + "'")).isZero();
        assertThat(audited("payout.manual_failed")).hasSize(1);
        api.as(finance).post(url, body("reason", "Trying again")).expect(409, "NOT_AWAITING_PAYMENT");
        assertThat(payouts.runDaily()).isEqualTo(new RunResult(1, 0));
        assertThat(count("payouts", "status = 'PROCESSING'")).isEqualTo(2);
    }
}
