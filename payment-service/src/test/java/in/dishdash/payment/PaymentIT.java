package in.dishdash.payment;

import static in.dishdash.common.testing.Api.body;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import in.dishdash.common.auth.UserType;
import in.dishdash.common.clients.IdentityClient;
import in.dishdash.common.clients.IdentityClient.UserSummary;
import in.dishdash.common.clients.OrderClient;
import in.dishdash.common.clients.OrderClient.SettleRequest;
import in.dishdash.common.clients.OrderClient.SettleResult;
import in.dishdash.common.clients.OrderClient.Settlement;
import in.dishdash.common.clients.OrderView;
import in.dishdash.common.error.AppException;
import in.dishdash.common.events.Inbox;
import in.dishdash.common.testing.Api;
import in.dishdash.common.testing.Events;
import in.dishdash.common.testing.ServiceTest;
import in.dishdash.common.testing.TestAuth;
import in.dishdash.payment.gateway.PaymentProvider;
import in.dishdash.payment.gateway.PaymentProvider.RefundProgress;
import in.dishdash.payment.gateway.PaymentProvider.RefundState;
import in.dishdash.payment.payment.PaymentService;
import in.dishdash.payment.payment.RefundService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;

@Import(TestAuth.class)
class PaymentIT extends ServiceTest {
    static final String PAY = "/api/v1/payments/orders/";
    static final SettleRequest PAID = new SettleRequest(true, null);

    final UUID customerId = UUID.randomUUID();
    final String customer = TestAuth.token(customerId, UserType.CUSTOMER);

    @MockitoBean
    OrderClient orders;

    @MockitoBean
    IdentityClient identity;

    @MockitoSpyBean
    PaymentProvider provider;

    @Autowired
    PaymentService payments;

    @Autowired
    RefundService refunds;

    @Autowired
    Inbox inbox;

    @BeforeEach
    void world() {
        when(identity.user(any()))
                .thenReturn(new UserSummary(customerId, UserType.CUSTOMER, null, "+919000000001", null, true, false));
        orderAnswers(Settlement.APPLIED);
    }

    void orderAnswers(Settlement s) {
        doReturn(new SettleResult(s)).when(orders).settlePayment(any(), any());
    }

    UUID order(String method, String status) {
        UUID id = UUID.randomUUID();
        when(orders.find(id))
                .thenReturn(Optional.of(new OrderView(
                        id, 1042, customerId, UUID.randomUUID(), "Kalyani", "x", "x", 16.5, 80.6, null, null, status,
                        null, method, "80.00", "25.00", "114.00", null, "+919848011111", "x", null, 16.5, 80.6, 2, null,
                        Instant.now(), List.of())));
        return id;
    }

    Api.Response start(UUID order) {
        return api.as(customer).post(PAY + order + "/start");
    }

    UUID started() {
        UUID id = order("ONLINE", "PENDING_PAYMENT");
        start(id).expect(200);
        return id;
    }

    Api.Response pay(UUID order, String outcome) {
        return api.as(customer).post(PAY + order + "/simulate/" + outcome);
    }

    UUID paid() {
        UUID id = started();
        pay(id, "success").expect(200);
        return id;
    }

    String column(UUID order, String column) {
        return db.sql("SELECT " + column + "::text FROM payments.payments WHERE order_id = :o")
                .param("o", order)
                .query(String.class)
                .optional()
                .orElse(null);
    }

    String status(UUID order) {
        return column(order, "status");
    }

    void gatewayRefund(RefundState state, String detail) {
        doReturn(new RefundProgress(state, detail)).when(provider).refundStatus(any(), any());
    }

    void rejected(UUID order) {
        new Events(inbox).deliver("orders.order.rejected", order, Map.of());
    }

    // ── paying

    @Test
    void startsForTheStoredTotalAndResumes() {
        UUID id = order("ONLINE", "PENDING_PAYMENT");
        JsonNode p = start(id).expect(200).json();
        assertThat(p.path("status").asString()).isEqualTo("CREATED");
        assertThat(p.path("amount").asString()).isEqualTo("114.00");
        assertThat(p.path("action").toString()).isEqualTo("{\"type\":\"DEV_SIMULATOR\"}");
        assertThat(p.path("failureReason").isNull()).isTrue();
        assertThat(start(id).expect(200).json()).isEqualTo(p);
        verify(provider)
                .create(eq(1042), eq("114.00"), org.mockito.ArgumentMatchers.argThat(c -> c.phone().equals("9000000001")
                        && c.email().equals(customerId + "@customers.dishdash.in")
                        && c.name().equals("Customer")), any());
    }

    @Test
    void simultaneousStartsShareOnePayment() {
        UUID id = order("ONLINE", "PENDING_PAYMENT");
        List<Api.Response> r = together(() -> start(id), () -> start(id), () -> start(id));
        assertThat(r).extracting(Api.Response::status).containsOnly(200);
        assertThat(r.stream().map(x -> x.json().path("id")).distinct()).hasSize(1);
        assertThat(count("payments.payments")).isEqualTo(1);
    }

    @Test
    void refusesWhatCannotBePaid() {
        start(order("COD", "PLACED")).expect(409, "NOT_AN_ONLINE_ORDER");
        start(order("ONLINE", "PAYMENT_FAILED")).expect(409, "INVALID_STATE");
        UUID id = started();
        String other = TestAuth.token(UUID.randomUUID(), UserType.CUSTOMER);
        api.as(other).post(PAY + id + "/start").expect(404, "ORDER_NOT_FOUND");
        api.as(other).post(PAY + id + "/simulate/success").expect(404, "PAYMENT_NOT_FOUND");
        api.as(other).get(PAY + id).expect(404, "PAYMENT_NOT_FOUND");
        api.as(customer).get(PAY + order("ONLINE", "PENDING_PAYMENT")).expect(404, "PAYMENT_NOT_FOUND");
        api.as(TestAuth.token(UUID.randomUUID(), UserType.RESTAURANT_STAFF)).get(PAY + id).expect(403);
        api.get(PAY + id).expect(401);
    }

    @Test
    void successIsAppliedOnceHoweverOftenItIsReported() {
        UUID id = started();
        List<Api.Response> r = together(
                () -> pay(id, "success"), () -> pay(id, "success"), () -> pay(id, "success"), () -> pay(id, "success"));
        assertThat(r).extracting(Api.Response::status).containsOnly(200);
        pay(id, "success").expect(200);
        assertThat(status(id)).isEqualTo("SUCCEEDED");
        verify(orders, times(1)).settlePayment(id, PAID);
        JsonNode e = published("payments.payment.succeeded").getFirst();
        assertThat(published("payments.payment.succeeded")).hasSize(1);
        assertThat(e.path("orderId").asString()).isEqualTo(id.toString());
        assertThat(e.path("amount").asString()).isEqualTo("114.00");
    }

    @Test
    void failureFailsTheOrder() {
        UUID id = started();
        JsonNode p = pay(id, "failure").expect(200).json();
        assertThat(p.path("status").asString()).isEqualTo("FAILED");
        assertThat(p.path("failureReason").asString()).isEqualTo("Payment failed (simulated)");
        assertThat(p.path("action").isNull()).isTrue();
        verify(orders).settlePayment(id, new SettleRequest(false, "Payment failed (simulated)"));
        assertThat(published("payments.payment.failed")).hasSize(1);
    }

    @Test
    void nothingIsLostWhenOrderServiceIsDown() {
        UUID id = started();
        doThrow(AppException.unavailable()).when(orders).settlePayment(any(), any());
        pay(id, "success").expect(503);
        assertThat(status(id)).as("rolled back").isEqualTo("CREATED");
        assertThat(published("payments.payment.succeeded")).isEmpty();
        orderAnswers(Settlement.ALREADY); // it did arrive, only the answer was lost
        assertThat(api.as(customer).get(PAY + id).expect(200).json().path("status").asString()).isEqualTo("SUCCEEDED");
        assertThat(published("payments.payment.succeeded")).hasSize(1);
    }

    @Test
    void forgedCallbacksChangeNothing() {
        UUID id = started();
        String ref = column(id, "provider_ref");
        String url = "/api/v1/payments/webhook";
        api.post(url, body("providerRef", ref, "status", "SUCCESS", "signature", "f".repeat(64)))
                .expect(400, "INVALID_SIGNATURE");
        api.post(url, body()).expect(400, "INVALID_SIGNATURE");
        assertThat(status(id)).isEqualTo("CREATED");
        verify(orders, never()).settlePayment(any(), any());
        api.post(url, provider.simulateCallback(ref, true).orElseThrow()).expect(200);
        assertThat(status(id)).isEqualTo("SUCCEEDED");
    }

    @Autowired
    org.springframework.test.web.servlet.MockMvc mvc;

    @Test
    void theGatewayMayPostAForm() throws Exception {
        UUID id = started();
        var post = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/payments/webhook")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED);
        provider.simulateCallback(column(id, "provider_ref"), true).orElseThrow()
                .forEach((k, v) -> post.param(k, v.toString()));
        assertThat(mvc.perform(post).andReturn().getResponse().getContentAsString()).isEqualTo("{\"received\":true}");
        assertThat(status(id)).isEqualTo("SUCCEEDED");
        var back = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                                "/api/v1/payments/return")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("status", "success"))
                .andReturn()
                .getResponse();
        assertThat(back.getStatus()).isEqualTo(200);
        assertThat(back.getContentType()).startsWith("text/plain");
    }

    @Test
    void aRealGatewayCannotBeSimulated() {
        UUID id = started();
        doReturn(Optional.empty()).when(provider).simulateCallback(any(), org.mockito.ArgumentMatchers.anyBoolean());
        pay(id, "success").expect(404, "NOT_FOUND");
    }

    // ── giving up

    void stale(UUID... ids) {
        List<OrderView> views = java.util.Arrays.stream(ids).map(i -> orders.find(i).orElseThrow()).toList();
        when(orders.stalePendingPayment(any(), anyInt())).thenReturn(views);
    }

    @Test
    void unpaidOrdersAreGivenUpOn() {
        UUID started = started();
        UUID neverStarted = order("ONLINE", "PENDING_PAYMENT");
        stale(started, neverStarted);
        assertThat(payments.expireUnpaid()).isEqualTo(2);
        assertThat(status(started)).isEqualTo("FAILED");
        assertThat(column(started, "failure_reason")).isEqualTo("Payment was not completed in time");
        verify(orders).settlePayment(neverStarted, new SettleRequest(false, "Payment was not completed in time"));
    }

    @Test
    void theGatewayIsAskedBeforeGivingUpAndOneFailureDoesNotStopTheRest() {
        UUID paidJustNow = started();
        provider.parseCallback(provider.simulateCallback(column(paidJustNow, "provider_ref"), true).orElseThrow());
        UUID broken = order("ONLINE", "PENDING_PAYMENT");
        UUID unpaid = started();
        doThrow(AppException.unavailable()).when(orders).settlePayment(eq(broken), any());
        stale(broken, paidJustNow, unpaid);
        assertThat(payments.expireUnpaid()).isEqualTo(1);
        assertThat(status(paidJustNow)).isEqualTo("SUCCEEDED");
        assertThat(status(unpaid)).isEqualTo("FAILED");
    }

    @Test
    void aPaymentLeftOpenByACrashIsClosedLater() {
        UUID id = started();
        orderAnswers(Settlement.ALREADY); // the order was already given up on, so it is no longer listed as stale
        assertThat(payments.expireUnpaid()).isZero();
        assertThat(status(id)).isEqualTo("CREATED");
        clock.advance(Duration.ofMinutes(16));
        payments.expireUnpaid();
        assertThat(status(id)).isEqualTo("FAILED");
    }

    // ── refunds

    @Test
    void moneyThatArrivesTooLateIsRefunded() {
        UUID id = started();
        stale(id);
        payments.expireUnpaid();
        assertThat(pay(id, "success").expect(200).json().path("status").asString()).isEqualTo("REFUND_REQUESTED");
        assertThat(column(id, "refund_token")).matches("^rf[0-9a-f]{20}$");
        verify(orders, never()).settlePayment(id, PAID);
        assertThat(published("payments.payment.refund_required")).hasSize(1);
        assertThat(refunds.settle()).isEqualTo(1);
        assertThat(status(id)).isEqualTo("REFUNDED");
    }

    @Test
    void moneyForAnOrderThatEndedMeanwhileIsRefunded() {
        UUID id = started();
        orderAnswers(Settlement.NOT_PAYABLE);
        assertThat(pay(id, "success").expect(200).json().path("status").asString()).isEqualTo("REFUND_REQUESTED");
        assertThat(published("payments.payment.succeeded")).isEmpty();
    }

    @Test
    void aRejectedPaidOrderIsRefundedOnce() {
        UUID id = paid();
        rejected(id);
        assertThat(status(id)).isEqualTo("REFUND_REQUESTED");
        rejected(id);
        rejected(order("COD", "REJECTED"));
        verify(orders, times(1)).beginRefund(id);
        verify(provider, times(1)).refund(any(), eq("114.00"), any());
        verify(orders, times(1)).beginRefund(any());

        gatewayRefund(RefundState.IN_PROGRESS, "requested");
        assertThat(refunds.settle()).isZero();
        gatewayRefund(RefundState.UNKNOWN, "no answer");
        assertThat(refunds.settle()).isZero();
        doThrow(new IllegalStateException("timeout")).when(provider).refundStatus(any(), any());
        assertThat(refunds.settle()).isZero();
        verify(orders, never()).finishRefund(any());
        gatewayRefund(RefundState.SUCCEEDED, "success");
        assertThat(refunds.settle()).isEqualTo(1);
        assertThat(status(id)).isEqualTo("REFUNDED");
        verify(orders).finishRefund(id);
        assertThat(published("payments.payment.refunded")).hasSize(1);
        assertThat(refunds.settle()).isZero();
    }

    @Test
    void aRefundThatCouldNotBeSentIsRetriedWithTheSameToken() {
        UUID id = paid();
        doThrow(new IllegalStateException("timeout")).when(provider).refund(any(), any(), any());
        rejected(id);
        assertThat(status(id)).isEqualTo("REFUND_REQUIRED");
        refunds.retry();
        doReturn(new PaymentProvider.RefundAnswer(true, "")).when(provider).refund(any(), any(), any());
        assertThat(refunds.retry()).isEqualTo(1);
        assertThat(status(id)).isEqualTo("REFUND_REQUESTED");
        verify(provider, times(3)).refund(any(), any(), eq(column(id, "refund_token")));
    }

    @Test
    void aRefundThatFailedEverywhereIsFlaggedForAPerson() {
        UUID id = paid();
        rejected(id);
        gatewayRefund(RefundState.FAILED, "failure, failed");
        assertThat(refunds.settle()).isEqualTo(1);
        assertThat(status(id)).isEqualTo("REFUND_FAILED");
        assertThat(column(id, "failure_reason")).contains("failure, failed");
        verify(orders, never()).finishRefund(any());
        assertThat(published("payments.payment.refund_failed")).hasSize(1);
        assertThat(refunds.settle()).isZero();
    }

    // ── back office

    @Test
    void financeSeesPaymentsButNotTheirSecrets() {
        UUID first = started();
        UUID second = paid();
        db.sql("UPDATE payments.payments SET intent_uri = 'upi://pay?x', refund_token = 'refund-secret'").update();
        String finance = TestAuth.admin("FINANCE_ADMIN");
        String url = "/api/v1/admin/payments";
        Api.Response all = api.as(finance).get(url).expect(200);
        assertThat(all.json().path("items").get(0).path("orderId").asString()).isEqualTo(second.toString());
        assertThat(all.json().path("total").asInt()).isEqualTo(2);
        assertThat(all.json().toString()).doesNotContain("upi://", "refund-secret");
        String gatewayId = column(second, "gateway_payment_id");
        for (String q : List.of(
                "status=CREATED",
                "q=" + first,
                "q=" + column(first, "id"),
                "q=" + column(first, "provider_ref").substring(0, 14).toUpperCase())) {
            JsonNode r = api.as(finance).get(url + "?" + q).expect(200).json();
            assertThat(r.path("total").asInt()).as(q).isEqualTo(1);
            assertThat(r.path("items").get(0).path("orderId").asString()).isEqualTo(first.toString());
        }
        assertThat(api.as(finance).get(url + "?q=" + gatewayId).json().path("total").asInt()).isEqualTo(1);
        assertThat(api.as(finance).get(url + "?q=nothing").json().path("total").asInt()).isZero();
        api.as(finance).get(url + "?status=BOGUS").expect(400);
        api.as(finance).get(url + "/" + column(first, "id")).expect(200);
        api.as(finance).get(url + "/" + UUID.randomUUID()).expect(404, "PAYMENT_NOT_FOUND");

        assertThat(api.as(finance).get(url + "/summary").expect(200).json().toString())
                .startsWith("[{\"status\":\"CREATED\",\"count\":1,\"amount\":\"114.00\"},"
                        + "{\"status\":\"SUCCEEDED\",\"count\":1,\"amount\":\"114.00\"},"
                        + "{\"status\":\"FAILED\",\"count\":0,\"amount\":\"0.00\"}")
                .contains("REFUND_FAILED");
        String ops = TestAuth.admin("OPERATIONS_ADMIN");
        for (String path : List.of("", "/summary", "/" + UUID.randomUUID())) api.as(ops).get(url + path).expect(403);
        api.get(url).expect(401);
    }
}
