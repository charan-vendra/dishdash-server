package in.dishdash.restaurant;

import static in.dishdash.common.testing.Api.body;

import in.dishdash.common.auth.UserType;
import in.dishdash.common.testing.Api;
import in.dishdash.common.testing.ServiceTest;
import in.dishdash.common.testing.TestAuth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

@Import(TestAuth.class)
abstract class RestaurantTest extends ServiceTest {
    static final String PROFILE = "/api/v1/restaurant/profile";
    static final String ADMIN = "/api/v1/admin/restaurants";
    static final String MENU = "/api/v1/restaurant/menu";
    static final String DISCOVERY = "/api/v1/discovery/restaurants";

    record Owner(UUID userId, String token, String id) {}

    static String staff() {
        return TestAuth.token(UUID.randomUUID(), UserType.RESTAURANT_STAFF);
    }

    static String customer() {
        return TestAuth.token(UUID.randomUUID(), UserType.CUSTOMER);
    }

    static Map<String, Object> payload(Object... over) {
        Map<String, Object> m = body(
                "name", "Kalyani Biryani House",
                "description", "Dum biryani, the Vijayawada way",
                "phone", "98480 22338",
                "addressLine", "12-4-5, Eluru Road",
                "landmark", "Opp. Benz Circle flyover",
                "area", "Benz Circle",
                "city", "Vijayawada",
                "pincode", "520010",
                "latitude", 16.5062,
                "longitude", 80.648,
                "cuisines", List.of("Biryani", "Andhra Meals"),
                "isPureVeg", false,
                "prepTimeMinutes", 25);
        m.putAll(body(over));
        return m;
    }

    Api.Response register(String token, Object... over) {
        return api.as(token).post(PROFILE, payload(over));
    }

    /** Registered, and unless told otherwise approved and open. */
    Owner restaurant(Object... over) {
        Owner o = pending(over);
        api.as(TestAuth.admin("SUPER_ADMIN")).post(ADMIN + "/" + o.id + "/approve").expect(200);
        open(o, true).expect(200);
        return o;
    }

    Owner pending(Object... over) {
        UUID user = UUID.randomUUID();
        String token = TestAuth.token(user, UserType.RESTAURANT_STAFF);
        return new Owner(user, token, register(token, over).expect(201).json().path("id").asString());
    }

    Api.Response open(Owner o, boolean open) {
        return api.as(o.token).put("/api/v1/restaurant/open", body("isOpen", open));
    }

    String category(Owner o, String name) {
        return api.as(o.token).post(MENU + "/categories", body("name", name)).expect(201).json().path("id").asString();
    }

    Api.Response item(Owner o, String categoryId, Object... over) {
        Map<String, Object> m = body(
                "categoryId", categoryId, "name", "Chicken Dum Biryani", "price", "249.5", "foodType", "NON_VEG");
        m.putAll(body(over));
        return api.as(o.token).post(MENU + "/items", m);
    }

    static List<String> names(JsonNode list) {
        return StreamSupport.stream(list.spliterator(), false)
                .map(n -> n.path("name").asString())
                .toList();
    }
}
