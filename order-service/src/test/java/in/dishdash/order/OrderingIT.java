package in.dishdash.order;

import static in.dishdash.common.testing.Api.body;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;

import in.dishdash.common.auth.UserType;
import in.dishdash.common.error.AppException;
import in.dishdash.common.testing.Api;
import in.dishdash.common.testing.TestAuth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import tools.jackson.databind.JsonNode;

class OrderingIT extends OrderTest {
    Api.Response quote(Map<String, Object> cart, double latitude) {
        cart.put("latitude", latitude);
        cart.put("longitude", 80.648);
        return api.as(customer).post(ORDERS + "/quote", cart);
    }

    static List<String> texts(JsonNode list, String field) {
        return StreamSupport.stream(list.spliterator(), false)
                .map(n -> n.path(field).asString())
                .toList();
    }

    @Test
    void quotesFromTheMenuWhateverTheClientClaims() {
        JsonNode q = quote(cart(), 16.5232).expect(200).json();
        assertThat(List.of("subtotal", "deliveryFee", "platformFee", "tax", "total"))
                .extracting(f -> q.path(f).asString())
                .containsExactly("320.00", "25.00", "5.00", "16.00", "366.00");
        assertThat(q.path("lines").get(0).path("variantName").asString()).isEqualTo("Half");
        assertThat(q.path("restaurant").has("phone")).isFalse();
        quote(cart("lines", List.of(body("itemId", IDLI, "quantity", 1, "price", "1"))), 16.5232)
                .expect(400, "VALIDATION_ERROR");
        quote(cart("lines", List.of()), 16.5232).expect(400, "VALIDATION_ERROR");
    }

    @Test
    void explainsWhatCannotBeOrdered() {
        quote(cart("lines", List.of(body("itemId", SOLD, "quantity", 1))), 16.5232).expect(409, "ITEM_UNAVAILABLE");
        quote(cart("lines", List.of(body("itemId", BIRYANI, "quantity", 1))), 16.5232)
                .expect(400, "INVALID_SELECTION");
        quote(cart(), 17.2).expect(400, "OUT_OF_SERVICE_AREA");
        menu(false, "40.00");
        quote(cart(), 16.5232).expect(409, "RESTAURANT_CLOSED");
        Mockito.doThrow(AppException.notFound("RESTAURANT_NOT_FOUND", "Restaurant not found"))
                .when(restaurants)
                .forOrder(any());
        quote(cart(), 16.5232).expect(404, "RESTAURANT_NOT_FOUND");
    }

    @Test
    void placesACashOrderAndAnnouncesIt() {
        JsonNode o = place();
        assertThat(o.path("status").asString()).isEqualTo("PLACED");
        assertThat(o.path("number").asInt()).isPositive();
        assertThat(o.path("total").asString()).isEqualTo("366.00");
        assertThat(o.path("contactPhone").asString()).isEqualTo("+919848022338");
        assertThat(texts(o.path("items"), "name")).containsExactly("Biryani", "Idli");
        assertThat(o.path("items").get(0).path("addOns").toString())
                .isEqualTo("[{\"name\":\"Raita\",\"price\":\"20.00\"}]");
        assertThat(o.path("history").get(0).path("actor").asString()).isEqualTo("CUSTOMER");
        assertThat(o.path("nextStatuses").size()).isEqualTo(3);
        assertThat(o.has("customerId")).isFalse();
        JsonNode e = published("orders.order.placed").getFirst();
        assertThat(e.path("total").asString()).isEqualTo("366.00");
        assertThat(e.path("restaurantId").asString()).isEqualTo(RESTAURANT.toString());

        menu(true, "90.00");
        assertThat(api.as(customer).get(ORDERS + "/" + id(o)).expect(200).json())
                .as("the price is a snapshot")
                .isEqualTo(o);
    }

    @Test
    void retriesNeverOrderTwice() {
        api.as(customer).post(ORDERS, order()).expect(400, "IDEMPOTENCY_KEY_REQUIRED");
        place(order(), "short").expect(400, "IDEMPOTENCY_KEY_REQUIRED");
        String k = key();
        JsonNode first = place(order(), k).expect(201).json();
        active(false); // a replay changes nothing, so nothing is checked again
        assertThat(id(place(order(), k).expect(200).json())).isEqualTo(id(first));
        place(order("note", "extra spicy"), k).expect(409, "IDEMPOTENCY_KEY_REUSED");
        assertThat(count("orders.orders")).isEqualTo(1);
    }

    @Test
    void simultaneousRetriesMakeOneOrder() {
        String k = key();
        List<Api.Response> r = together(
                () -> place(order(), k), () -> place(order(), k), () -> place(order(), k), () -> place(order(), k));
        assertThat(r).extracting(Api.Response::status).containsOnly(200, 201);
        assertThat(r.stream().map(x -> id(x.json())).distinct()).hasSize(1);
        assertThat(count("orders.orders")).isEqualTo(1);
        assertThat(published("orders.order.placed")).hasSize(1);
    }

    @Test
    void refusesAStaleTotalAndShowsTheNewOne() {
        menu(true, "50.00");
        JsonNode e = place(order("expectedTotal", "366.00"), key())
                .expect(409, "PRICE_CHANGED")
                .json();
        assertThat(e.path("error").path("details").path("quote").path("total").asString()).isEqualTo("376.50");
        assertThat(count("orders.orders")).isZero();
        place("expectedTotal", "376.50");
    }

    @Test
    void anOnlineOrderWaitsUnseenForPayment() {
        JsonNode o = place("paymentMethod", "ONLINE");
        assertThat(o.path("status").asString()).isEqualTo("PENDING_PAYMENT");
        assertThat(published("orders.order.placed")).isEmpty();
        assertThat(api.as(owner).get(KITCHEN).expect(200).json().path("total").asInt()).isZero();
        place(order("paymentMethod", "CARD"), key()).expect(400, "VALIDATION_ERROR");
    }

    @Test
    void checksTheCustomerAndTheAddress() {
        place(order("address", address("contactPhone", "12345")), key()).expect(400, "INVALID_PHONE");
        place(order("address", address("addressLine", "x")), key()).expect(400, "VALIDATION_ERROR");
        place(order("address", null), key()).expect(400, "VALIDATION_ERROR");
        active(false);
        place(order(), key()).expect(403, "ACCOUNT_SUSPENDED");
    }

    @Test
    void ordersArePrivate() {
        String id = id(place());
        String other = TestAuth.token(UUID.randomUUID(), UserType.CUSTOMER);
        api.as(other).get(ORDERS + "/" + id).expect(404, "ORDER_NOT_FOUND");
        api.as(other).get(ORDERS + "/" + UUID.randomUUID()).expect(404, "ORDER_NOT_FOUND");
        assertThat(api.as(other).get(ORDERS).expect(200).json().path("total").asInt()).isZero();

        UUID rivalId = UUID.randomUUID();
        String rival = TestAuth.token(rivalId, UserType.RESTAURANT_STAFF);
        api.as(rival).get(KITCHEN).expect(404, "RESTAURANT_NOT_FOUND");
        Mockito.doReturn(new in.dishdash.common.clients.RestaurantClient.Ref(UUID.randomUUID(), rivalId))
                .when(restaurants)
                .ownedBy(rivalId);
        api.as(rival).get(KITCHEN + "/" + id).expect(404, "ORDER_NOT_FOUND");
        api.as(rival).post(KITCHEN + "/" + id + "/accept").expect(404, "ORDER_NOT_FOUND");

        api.as(customer).get(KITCHEN).expect(403);
        api.as(owner).get(ORDERS).expect(403);
        api.as(customer).get("/api/v1/admin/orders").expect(403);
        api.get(ORDERS).expect(401);
    }

    @Test
    void theKitchenMovesAnOrderStepByStep() {
        String id = id(place());
        assertThat(texts(api.as(owner).get(KITCHEN + "?scope=active").json().path("items"), "id")).containsExactly(id);
        kitchen(id, "preparing").expect(409, "INVALID_STATE");
        kitchen(id, "accept").expect(200);
        kitchen(id, "accept").expect(409, "INVALID_STATE");
        kitchen(id, "preparing").expect(200);
        JsonNode ready = kitchen(id, "ready").expect(200).json();
        assertThat(texts(ready.path("history"), "status"))
                .containsExactly("PLACED", "ACCEPTED", "PREPARING", "READY_FOR_PICKUP");
        for (String e : List.of("placed", "accepted", "preparing", "ready"))
            assertThat(published("orders.order." + e)).as(e).hasSize(1);
        api.as(customer).post(ORDERS + "/" + id + "/cancel").expect(404);
    }

    @Test
    void rejectingNeedsAReasonTheCustomerSees() {
        String id = id(place());
        kitchen(id, "reject").expect(400, "VALIDATION_ERROR");
        kitchen(id, "reject", "reason", "Out of chicken today").expect(200);
        JsonNode seen = api.as(customer).get(ORDERS + "/" + id).json();
        assertThat(seen.path("status").asString()).isEqualTo("REJECTED");
        assertThat(seen.path("statusReason").asString()).isEqualTo("Out of chicken today");
        assertThat(api.as(owner).get(KITCHEN + "?scope=history").json().path("total").asInt()).isEqualTo(1);
        assertThat(api.as(owner).get(KITCHEN + "?scope=active").json().path("total").asInt()).isZero();
        api.as(owner).get(KITCHEN + "?scope=all").expect(400, "VALIDATION_ERROR");
    }

    @Test
    void ofTwoSimultaneousDecisionsOneWins() {
        String id = id(place());
        List<Api.Response> r = together(
                () -> kitchen(id, "accept"), () -> kitchen(id, "reject", "reason", "Out of stock today"));
        assertThat(r).extracting(Api.Response::status).containsExactlyInAnyOrder(200, 409);
        assertThat(status(id)).isEqualTo(r.getFirst().status() == 200 ? "ACCEPTED" : "REJECTED");
        assertThat(count("orders.order_status_history")).isEqualTo(2);
    }

    @Test
    void adminsWithPermissionSeeEverything() {
        String id = id(place());
        place();
        kitchen(id, "accept").expect(200);
        String url = "/api/v1/admin/orders";
        assertThat(api.as(admin).get(url).expect(200).json().path("total").asInt()).isEqualTo(2);
        assertThat(texts(api.as(admin).get(url + "?status=ACCEPTED").json().path("items"), "id")).containsExactly(id);
        assertThat(api.as(admin).get(url + "?customerId=" + UUID.randomUUID()).json().path("total").asInt()).isZero();
        api.as(admin).get(url + "/" + id).expect(200);
        api.as(admin).get(url + "?status=BOGUS").expect(400);
        api.as(TestAuth.admin("RESTAURANT_VERIFICATION_ADMIN")).get(url).expect(403);
    }
}
