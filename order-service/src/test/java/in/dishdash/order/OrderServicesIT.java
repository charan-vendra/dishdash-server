package in.dishdash.order;

import static in.dishdash.common.testing.Api.body;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import in.dishdash.common.clients.DeliveryClient;
import in.dishdash.common.testing.Api;
import in.dishdash.common.testing.TestAuth;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** What payment-service, delivery-service and the operations screen do with orders. */
class OrderServicesIT extends OrderTest {
    final UUID courier = UUID.randomUUID();

    String settle(String id, boolean paid) {
        return api.internal()
                .post("/internal/orders/" + id + "/settle-payment", body("paid", paid, "reason", null))
                .expect(200)
                .json()
                .path("result")
                .asString();
    }

    Api.Response claim(String id, UUID courier) {
        return api.internal()
                .post("/internal/orders/" + id + "/claim",
                        body("userId", courier, "name", "Suresh", "phone", "+919000000009", "vehicle", "SCOOTER AP39AB1234"));
    }

    Api.Response job(String id, UUID courier, String action) {
        return api.internal().post("/internal/couriers/" + courier + "/orders/" + id + "/" + action);
    }

    String accepted() {
        String id = id(place());
        kitchen(id, "accept").expect(200);
        return id;
    }

    @Test
    void paymentPlacesTheOrderExactlyOnce() {
        String id = id(place("paymentMethod", "ONLINE"));
        assertThat(settle(id, true)).isEqualTo("APPLIED");
        assertThat(settle(id, true)).isEqualTo("ALREADY");
        assertThat(settle(id, false)).isEqualTo("NOT_PAYABLE");
        assertThat(status(id)).isEqualTo("PLACED");
        assertThat(published("orders.order.placed")).hasSize(1);
        assertThat(settle(UUID.randomUUID().toString(), true)).isEqualTo("NOT_PAYABLE");

        String failed = id(place("paymentMethod", "ONLINE"));
        assertThat(settle(failed, false)).isEqualTo("APPLIED");
        assertThat(settle(failed, true)).as("too late").isEqualTo("NOT_PAYABLE");
        api.as(customer).post("/internal/orders/" + id + "/settle-payment", body("paid", true)).expect(401);
    }

    @Test
    void findsOrdersNobodyPaidFor() {
        String id = id(place("paymentMethod", "ONLINE"));
        place();
        String url = "/internal/orders/stale-pending-payment?limit=10&before=";
        assertThat(api.internal().get(url + Instant.now().minusSeconds(60)).expect(200).json().size()).isZero();
        JsonNode stale = api.internal().get(url + Instant.now().plusSeconds(60)).expect(200).json();
        assertThat(stale.size()).isEqualTo(1);
        assertThat(id(stale.get(0))).isEqualTo(id);
    }

    @Test
    void refundsCloseRejectedOrdersOnly() {
        String id = id(place());
        for (String step : new String[] {"begin-refund", "finish-refund"})
            api.internal().post("/internal/orders/" + id + "/" + step).expect(204);
        assertThat(status(id)).isEqualTo("PLACED");
        kitchen(id, "reject", "reason", "No gas").expect(200);
        for (int i = 0; i < 2; i++) api.internal().post("/internal/orders/" + id + "/begin-refund").expect(204);
        assertThat(status(id)).isEqualTo("REFUND_PENDING");
        for (int i = 0; i < 2; i++) api.internal().post("/internal/orders/" + id + "/finish-refund").expect(204);
        assertThat(status(id)).isEqualTo("REFUNDED");
        assertThat(api.as(customer).get(ORDERS + "/" + id).json().path("statusReason").asString()).isEqualTo("No gas");
    }

    @Test
    void aCourierClaimsPicksUpAndDelivers() {
        String id = id(place());
        claim(id, courier).expect(409, "JOB_NOT_AVAILABLE");
        kitchen(id, "accept").expect(200);
        assertThat(api.internal().get("/internal/orders/claimable").json().size()).isEqualTo(1);
        JsonNode view = claim(id, courier).expect(200).json();
        assertThat(view.path("courierUserId").asString()).isEqualTo(courier.toString());
        assertThat(view.path("items").size()).isEqualTo(2);
        assertThat(api.internal().get("/internal/orders/claimable").json().size()).isZero();
        assertThat(published("orders.order.courier_assigned").getFirst().path("courierUserId").asString())
                .isEqualTo(courier.toString());
        assertThat(api.as(customer).get(ORDERS + "/" + id).json().path("courierName").asString()).isEqualTo("Suresh");

        job(id, courier, "pickup").expect(409, "INVALID_STATE");
        job(id, courier, "release").expect(204);
        job(id, courier, "release").expect(409, "INVALID_STATE");
        claim(id, courier).expect(200);
        kitchen(id, "preparing").expect(200);
        kitchen(id, "ready").expect(200);
        job(id, UUID.randomUUID(), "pickup").expect(404, "ORDER_NOT_FOUND");
        job(id, courier, "pickup").expect(200);
        job(id, courier, "release").expect(409, "INVALID_STATE");
        job(id, courier, "deliver").expect(200);
        assertThat(published("orders.order.delivered")).hasSize(1);
        String jobs = "/internal/couriers/" + courier + "/orders?page=1&pageSize=20&scope=";
        assertThat(api.internal().get(jobs + "history").expect(200).json().path("total").asInt()).isEqualTo(1);
        assertThat(api.internal().get(jobs + "active").expect(200).json().path("total").asInt()).isZero();
    }

    @Test
    void oneCourierPerOrderAndOneOrderPerCourier() {
        String id = accepted();
        UUID other = UUID.randomUUID();
        assertThat(together(() -> claim(id, courier), () -> claim(id, other)))
                .extracting(Api.Response::status)
                .containsExactlyInAnyOrder(200, 409);
        claim(id, UUID.randomUUID()).expect(409, "JOB_ALREADY_TAKEN");

        UUID greedy = UUID.randomUUID();
        String a = accepted();
        String b = accepted();
        var r = together(() -> claim(a, greedy), () -> claim(b, greedy));
        assertThat(r).extracting(Api.Response::status).containsExactlyInAnyOrder(200, 409);
        r.stream().filter(x -> x.status() == 409).forEach(x -> x.expect(409, "ACTIVE_JOB_EXISTS"));
    }

    private UUID row(String status, int minutesAgo, UUID courier) {
        UUID id = UUID.randomUUID();
        db.sql("""
                INSERT INTO orders.orders (id, customer_id, restaurant_id, restaurant_name, status, payment_method, subtotal,
                  delivery_fee, platform_fee, tax, total, contact_phone, address_line, address_latitude, address_longitude,
                  distance_km, courier_user_id, updated_at)
                VALUES (:id, :id, :id, 'Kalyani', :status, 'ONLINE', 100, 25, 5, 5, 135, 'x', 'x', 16.5, 80.6, 2,
                  :courier, :at)""")
                .param("id", id)
                .param("status", status)
                .param("courier", courier, java.sql.Types.OTHER)
                .param("at", java.sql.Timestamp.from(clock.instant().minusSeconds(minutesAgo * 60L)))
                .update();
        return id;
    }

    @Test
    void theLiveScreenCountsAndFlagsStuckOrders() {
        when(delivery.available()).thenReturn(new DeliveryClient.Count(3));
        UUID waiting = row("PLACED", 9, null);
        row("PLACED", 1, null);
        UUID alone = row("ACCEPTED", 20, null);
        row("ACCEPTED", 20, courier);
        UUID slow = row("PICKED_UP", 50, courier);
        row("DELIVERED", 500, null);
        row("PENDING_PAYMENT", 500, null);

        JsonNode live = api.as(TestAuth.admin("OPERATIONS_ADMIN")).get("/api/v1/admin/ops/live").expect(200).json();
        assertThat(live.path("counts").toString())
                .isEqualTo("[{\"status\":\"PLACED\",\"count\":2},{\"status\":\"ACCEPTED\",\"count\":2},"
                        + "{\"status\":\"PREPARING\",\"count\":0},{\"status\":\"READY_FOR_PICKUP\",\"count\":0},"
                        + "{\"status\":\"PICKED_UP\",\"count\":1},{\"status\":\"REFUND_PENDING\",\"count\":0}]");
        assertThat(live.path("attentionTotal").asInt()).isEqualTo(3);
        JsonNode a = live.path("attention");
        assertThat(java.util.List.of(id(a.get(0)), id(a.get(1)), id(a.get(2))))
                .containsExactly(slow.toString(), alone.toString(), waiting.toString());
        assertThat(a.get(1).path("reason").asString()).isEqualTo("NO_COURIER");
        assertThat(live.path("availablePartners").asInt()).isEqualTo(3);
        assertThat(live.path("truncated").asBoolean(true)).isFalse();
        api.as(TestAuth.admin("FINANCE_ADMIN")).get("/api/v1/admin/ops/live").expect(403);
        api.get("/api/v1/admin/ops/live").expect(401);
    }
}
