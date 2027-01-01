package in.dishdash.restaurant;

import static in.dishdash.common.testing.Api.body;
import static org.assertj.core.api.Assertions.assertThat;

import in.dishdash.common.config.DishDashProperties;
import in.dishdash.common.demo.DemoOwners;
import in.dishdash.common.testing.TestAuth;
import in.dishdash.restaurant.demo.DemoSeeder;
import in.dishdash.restaurant.menu.MenuCategoryRepository;
import in.dishdash.restaurant.menu.MenuItemRepository;
import in.dishdash.restaurant.profile.RestaurantRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

class DiscoveryIT extends RestaurantTest {
    final String customer = customer();
    final String root = TestAuth.admin("SUPER_ADMIN");

    JsonNode find(String query) {
        return api.as(customer).get(DISCOVERY + "?" + query).expect(200).json();
    }

    @Test
    void showsOnlyApprovedRestaurants() {
        Owner active = restaurant("name", "Active Place");
        Owner pending = pending("name", "Pending Place");
        Owner rejected = pending("name", "Rejected Place");
        api.as(root).post(ADMIN + "/" + rejected.id() + "/reject", body("reason", "Documents unreadable")).expect(200);
        Owner suspended = restaurant("name", "Suspended Place");
        api.as(root).post(ADMIN + "/" + suspended.id() + "/suspend", body("reason", "Under investigation")).expect(200);

        JsonNode list = find("");
        assertThat(names(list.path("items"))).containsExactly("Active Place");
        assertThat(list.path("total").asInt()).isEqualTo(1);
        api.as(customer).get(DISCOVERY + "/" + active.id()).expect(200);
        for (String hidden : List.of(pending.id(), rejected.id(), suspended.id(), UUID.randomUUID().toString())) {
            api.as(customer).get(DISCOVERY + "/" + hidden).expect(404, "RESTAURANT_NOT_FOUND");
            api.internal().get("/internal/restaurants/" + hidden + "/for-order").expect(404, "RESTAURANT_NOT_FOUND");
        }
    }

    @Test
    void neverShowsPrivateFields() {
        Owner o = restaurant();
        for (JsonNode r : List.of(
                find("").path("items").get(0),
                api.as(customer).get(DISCOVERY + "/" + o.id()).expect(200).json()))
            for (String secret : List.of("ownerUserId", "phone", "email", "statusReason", "reviewedBy", "status"))
                assertThat(r.has(secret)).as(secret).isFalse();
    }

    @Test
    void theMenuHidesInactiveAndEmptyCategoriesAndFlagsSoldOut() {
        Owner o = restaurant();
        String mains = category(o, "Mains");
        String hidden = category(o, "Seasonal (off)");
        category(o, "Empty one");
        item(o, mains, "name", "Available dish", "price", "120").expect(201);
        item(o, mains, "name", "Sold out dish", "price", "99.9", "isAvailable", false).expect(201);
        item(o, hidden, "name", "Inside hidden category").expect(201);
        api.as(o.token()).patch(MENU + "/categories/" + hidden, body("isActive", false)).expect(204);

        JsonNode d = api.as(customer).get(DISCOVERY + "/" + o.id() + "?lat=16.5062&lng=80.648").expect(200).json();
        assertThat(d.path("landmark").asString()).isEqualTo("Opp. Benz Circle flyover");
        assertThat(d.path("isOpen").asBoolean()).isTrue();
        assertThat(d.path("distanceKm").asDouble(-1)).isZero();
        assertThat(names(d.path("menu"))).containsExactly("Mains");
        JsonNode items = d.path("menu").get(0).path("items");
        assertThat(names(items)).containsExactly("Available dish", "Sold out dish");
        assertThat(items.get(1).path("price").asString()).isEqualTo("99.90");
        assertThat(items.get(1).path("isAvailable").asBoolean(true)).isFalse();

        JsonNode order = api.internal().get("/internal/restaurants/" + o.id() + "/for-order").expect(200).json();
        assertThat(names(order.path("items"))).containsExactly("Available dish", "Sold out dish");
        assertThat(order.path("address").asString())
                .isEqualTo("12-4-5, Eluru Road, Opp. Benz Circle flyover, Benz Circle, Vijayawada 520010");
    }

    @Test
    void filtersAndPages() {
        restaurant("name", "Veg Delight", "isPureVeg", true, "cuisines", List.of("South Indian"), "area", "Governorpet");
        restaurant("name", "Seafood Shack", "cuisines", List.of("Seafood"), "city", "Visakhapatnam", "area", "Beach Road");
        restaurant("name", "Biryani Bhavan", "cuisines", List.of("Biryani"));
        assertThat(names(find("veg=true").path("items"))).containsExactly("Veg Delight");
        assertThat(find("veg=false").path("total").asInt()).isEqualTo(3);
        assertThat(names(find("cuisine=Seafood").path("items"))).containsExactly("Seafood Shack");
        assertThat(names(find("cuisine=South%20Indian").path("items"))).containsExactly("Veg Delight");
        assertThat(find("q=visakha").path("total").asInt()).isEqualTo(1);
        assertThat(find("q=beach").path("total").asInt()).isEqualTo(1);
        assertThat(find("q=%25").path("total").asInt()).as("typed literally").isZero();
        assertThat(names(find("pageSize=2&page=1").path("items"))).containsExactly("Biryani Bhavan", "Seafood Shack");
        assertThat(names(find("pageSize=2&page=2").path("items"))).containsExactly("Veg Delight");
        api.as(customer).get(DISCOVERY + "?cuisine=Martian").expect(400, "VALIDATION_ERROR");
        api.as(customer).get(DISCOVERY + "?lat=999").expect(400, "VALIDATION_ERROR");
    }

    @Test
    void openFirstThenNearest() {
        restaurant("name", "Far Open", "latitude", 16.3067, "longitude", 80.4365);
        restaurant("name", "Near Open", "latitude", 16.51, "longitude", 80.65);
        open(restaurant("name", "Near Closed", "latitude", 16.5065, "longitude", 80.6481), false).expect(200);
        JsonNode r = find("lat=16.5062&lng=80.648").path("items");
        assertThat(names(r)).containsExactly("Near Open", "Far Open", "Near Closed");
        assertThat(r.get(0).path("distanceKm").asDouble()).isLessThan(1);
        assertThat(r.get(1).path("distanceKm").asDouble()).isBetween(25.0, 35.0);
        assertThat(find("").path("items").get(0).path("distanceKm").isNull()).isTrue();
    }

    @Test
    void isForCustomersOnly() {
        api.as(staff()).get(DISCOVERY).expect(403);
        api.as(root).get(DISCOVERY).expect(403);
        api.get(DISCOVERY).expect(401);
    }

    @Test
    void otherServicesFindRestaurantsByOwner() {
        Owner o = pending();
        String owned = "/internal/restaurants/owned-by/";
        assertThat(api.internal().get(owned + o.userId()).expect(200).json().path("restaurantId").asString())
                .isEqualTo(o.id());
        assertThat(api.internal().get("/internal/restaurants/" + o.id() + "/ref").expect(200).json()
                        .path("ownerUserId").asString())
                .isEqualTo(o.userId().toString());
        api.internal().get(owned + UUID.randomUUID()).expect(404, "RESTAURANT_NOT_FOUND");
        api.as(o.token()).get(owned + o.userId()).expect(401);
    }

    @Autowired RestaurantRepository restaurants;
    @Autowired MenuCategoryRepository categories;
    @Autowired MenuItemRepository items;
    @Autowired DishDashProperties app;
    @Autowired TransactionTemplate tx;

    @Test
    void demoDataCanBeSeededTwice() {
        DemoSeeder seeder = new DemoSeeder(restaurants, categories, items, app, json, db);
        for (int i = 0; i < 2; i++)
            tx.executeWithoutResult(s -> {
                try {
                    seeder.run(null);
                } catch (java.io.IOException e) {
                    throw new AssertionError(e);
                }
            });
        assertThat(names(find("").path("items")))
                .containsExactlyInAnyOrderElementsOf(
                        DemoOwners.ALL.stream().map(DemoOwners.Owner::restaurant).toList());
        assertThat(count("catalog.menu_items")).isEqualTo(16);
    }
}
