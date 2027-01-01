package in.dishdash.order;

import static in.dishdash.common.testing.Api.body;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import in.dishdash.common.auth.UserType;
import in.dishdash.common.clients.DeliveryClient;
import in.dishdash.common.clients.IdentityClient;
import in.dishdash.common.clients.IdentityClient.UserSummary;
import in.dishdash.common.clients.RestaurantClient;
import in.dishdash.common.clients.RestaurantClient.AddOn;
import in.dishdash.common.clients.RestaurantClient.ForOrder;
import in.dishdash.common.clients.RestaurantClient.MenuItem;
import in.dishdash.common.clients.RestaurantClient.Ref;
import in.dishdash.common.clients.RestaurantClient.Variant;
import in.dishdash.common.error.AppException;
import in.dishdash.common.testing.Api;
import in.dishdash.common.testing.ServiceTest;
import in.dishdash.common.testing.TestAuth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;

/** One open restaurant (Benz Circle, Vijayawada) with a small menu; the other services are stand-ins. */
@Import(TestAuth.class)
@TestPropertySource(properties = "dishdash.orders.cash-on-delivery-enabled=true")
abstract class OrderTest extends ServiceTest {
    static final String ORDERS = "/api/v1/orders";
    static final String KITCHEN = "/api/v1/restaurant/orders";

    static final UUID RESTAURANT = UUID.randomUUID();
    static final UUID BIRYANI = UUID.randomUUID(), HALF = UUID.randomUUID(), RAITA = UUID.randomUUID();
    static final UUID IDLI = UUID.randomUUID(), SOLD = UUID.randomUUID();

    final UUID customerId = UUID.randomUUID();
    final UUID ownerId = UUID.randomUUID();
    final String customer = TestAuth.token(customerId, UserType.CUSTOMER);
    final String owner = TestAuth.token(ownerId, UserType.RESTAURANT_STAFF);
    final String admin = TestAuth.admin("SUPER_ADMIN");

    @MockitoBean
    IdentityClient identity;

    @MockitoBean
    RestaurantClient restaurants;

    @MockitoBean
    DeliveryClient delivery;

    @BeforeEach
    void world() {
        active(true);
        AppException none = AppException.notFound("RESTAURANT_NOT_FOUND", "No restaurant");
        when(restaurants.ownedBy(any())).thenThrow(none);
        org.mockito.Mockito.doReturn(new Ref(RESTAURANT, ownerId)).when(restaurants).ownedBy(ownerId);
        menu(true, "40.00");
    }

    void active(boolean active) {
        when(identity.user(any()))
                .thenReturn(new UserSummary(customerId, UserType.CUSTOMER, "Ravi", "+919000000001", null, active, false));
    }

    void menu(boolean open, String idliPrice) {
        org.mockito.Mockito.doReturn(new ForOrder(
                        RESTAURANT, "Kalyani Biryani House", open, 25, "+919848022338",
                        "12-4-5, Eluru Road", 16.5062, 80.648,
                        List.of(
                                new MenuItem(BIRYANI, "Biryani", "199.00", "NON_VEG", true,
                                        List.of(new Variant(HALF, "Half", "120.00"),
                                                new Variant(UUID.randomUUID(), "Full", "199.00")),
                                        List.of(new AddOn(RAITA, "Raita", "20.00", true))),
                                new MenuItem(IDLI, "Idli", idliPrice, "VEG", true, List.of(), List.of()),
                                new MenuItem(SOLD, "Vada", "30.00", "VEG", false, List.of(), List.of()))))
                .when(restaurants)
                .forOrder(RESTAURANT);
    }

    static Map<String, Object> cart(Object... over) {
        Map<String, Object> m = body(
                "restaurantId", RESTAURANT,
                "lines", List.of(
                        body("itemId", BIRYANI, "variantId", HALF, "addOnIds", List.of(RAITA), "quantity", 2),
                        body("itemId", IDLI, "quantity", 1)));
        m.putAll(body(over));
        return m;
    }

    static Map<String, Object> address(Object... over) {
        Map<String, Object> m = body(
                "contactName", "Ravi",
                "contactPhone", "98480 22338",
                "addressLine", "Flat 4B, Sai Residency",
                "landmark", "Near the temple",
                "latitude", 16.5232, // about 2 km away
                "longitude", 80.648);
        m.putAll(body(over));
        return m;
    }

    static Map<String, Object> order(Object... over) {
        Map<String, Object> m = cart("paymentMethod", "COD", "address", address());
        m.putAll(body(over));
        return m;
    }

    static String key() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    Api.Response place(Map<String, Object> body, String key) {
        return api.as(customer).with("Idempotency-Key", key).post(ORDERS, body);
    }

    JsonNode place(Object... over) {
        return place(order(over), key()).expect(201).json();
    }

    static String id(JsonNode order) {
        return order.path("id").asString();
    }

    Api.Response kitchen(String id, String step, Object... body) {
        return api.as(owner).post(KITCHEN + "/" + id + "/" + step, body(body));
    }

    String status(String id) {
        return api.as(customer).get(ORDERS + "/" + id).expect(200).json().path("status").asString();
    }
}
