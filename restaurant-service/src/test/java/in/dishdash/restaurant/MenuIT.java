package in.dishdash.restaurant;

import static in.dishdash.common.testing.Api.body;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class MenuIT extends RestaurantTest {
    JsonNode menu(Owner o) {
        return api.as(o.token()).get(MENU).expect(200).json().path("categories");
    }

    @Test
    void pricesAreExactDecimalStrings() {
        Owner o = pending(); // the menu can be prepared before approval
        JsonNode i = item(
                        o,
                        category(o, " Biryanis "),
                        "variants", List.of(body("name", "Half", "price", "149"), body("name", "Full", "price", "249.5")),
                        "addOns", List.of(
                                body("name", "Extra raita", "price", "0"),
                                body("name", "Boiled egg", "price", "15.00", "isAvailable", false)))
                .expect(201)
                .json();
        assertThat(i.path("price").asString()).isEqualTo("249.50");
        assertThat(i.path("currency").asString()).isEqualTo("INR");
        assertThat(i.path("isAvailable").asBoolean()).isTrue();
        assertThat(names(i.path("variants"))).containsExactly("Half", "Full");
        assertThat(i.path("variants").get(0).path("price").asString()).isEqualTo("149.00");
        assertThat(i.path("addOns").get(0).path("price").asString()).isEqualTo("0.00");
        assertThat(i.path("addOns").get(1).path("isAvailable").asBoolean(true)).isFalse();
        JsonNode c = menu(o).get(0);
        assertThat(c.path("name").asString()).isEqualTo("Biryanis");
        assertThat(c.path("items").get(0)).isEqualTo(i);
    }

    @Test
    void refusesBadItems() {
        Owner o = pending();
        String c = category(o, "Mains");
        for (String price : List.of("0", "-5", "1.999", "abc", "1e3", "100000.01", "9999999"))
            item(o, c, "price", price).expect(400);
        item(o, c, "price", "0").expect(400, "INVALID_PRICE");
        item(o, c, "price", 249).expect(400, "VALIDATION_ERROR");
        item(o, c, "foodType", "VEGAN").expect(400, "VALIDATION_ERROR");
        item(o, c, "imageUrl", "javascript:alert(1)").expect(400);
        item(o, c, "imageUrl", "data:image/png;base64,AAAA").expect(400);
        item(o, c, "restaurantId", UUID.randomUUID()).expect(400, "VALIDATION_ERROR");
        item(o, c, "variants", List.of(body("name", "Half"))).expect(400, "VALIDATION_ERROR");
        assertThat(count("catalog.menu_items")).isZero();
        item(o, c, "imageUrl", "https://picsum.photos/seed/biryani/400/300").expect(201);
    }

    @Test
    void editingReplacesVariantsOnlyWhenTheyAreSent() {
        Owner o = pending();
        String id = item(o, category(o, "Mains"), "description", "Tasty", "variants", List.of(body("name", "Half", "price", "149")))
                .expect(201)
                .json()
                .path("id")
                .asString();
        String url = MENU + "/items/" + id;
        JsonNode u = api.as(o.token())
                .patch(url, body("price", "259", "variants", List.of(
                        body("name", "Single", "price", "199"), body("name", "Family", "price", "599"))))
                .expect(200)
                .json();
        assertThat(u.path("price").asString()).isEqualTo("259.00");
        assertThat(u.path("description").asString()).isEqualTo("Tasty");
        assertThat(names(u.path("variants"))).containsExactly("Single", "Family");
        assertThat(count("catalog.menu_item_variants")).isEqualTo(2);

        JsonNode renamed = api.as(o.token()).patch(url, body("name", "Renamed", "description", null)).expect(200).json();
        assertThat(renamed.path("variants")).isEqualTo(u.path("variants"));
        assertThat(renamed.path("description").isNull()).isTrue();

        api.as(o.token()).put(url + "/availability", body("isAvailable", false)).expect(204);
        JsonNode now = menu(o).get(0).path("items").get(0);
        assertThat(now.path("name").asString()).isEqualTo("Renamed");
        assertThat(now.path("isAvailable").asBoolean(true)).isFalse();
        api.as(o.token()).delete(url).expect(204);
        api.as(o.token()).delete(url).expect(404, "ITEM_NOT_FOUND");
    }

    @Test
    void deletingACategoryDeletesItsItems() {
        Owner o = pending();
        String c = category(o, "Mains");
        item(o, c).expect(201);
        api.as(o.token()).delete(MENU + "/categories/" + c).expect(204);
        assertThat(count("catalog.menu_items")).isZero();
        api.as(o.token()).delete(MENU + "/categories/" + c).expect(404, "CATEGORY_NOT_FOUND");
    }

    @Test
    void aMenuHasLimits() {
        Owner o = pending();
        for (int i = 0; i < 30; i++) category(o, "C" + i);
        api.as(o.token()).post(MENU + "/categories", body("name", "One more")).expect(409, "LIMIT_REACHED");
        assertThat(names(menu(o))).startsWith("C0", "C1", "C2").hasSize(30);
    }

    @Test
    void needsARestaurantAndTheRightAccount() {
        api.as(staff()).get(MENU).expect(404, "RESTAURANT_NOT_FOUND");
        api.as(customer()).get(MENU).expect(403);
        api.get(MENU).expect(401);
    }

    @Test
    void nobodyCanTouchAnothersMenu() {
        Owner a = pending();
        Owner b = pending();
        String catA = category(a, "A starters");
        String itemA = item(a, catA, "name", "A dish").expect(201).json().path("id").asString();
        JsonNode before = menu(a);
        var asB = api.as(b.token());
        asB.patch(MENU + "/items/" + itemA, body("name", "Hacked", "price", "1")).expect(404);
        asB.put(MENU + "/items/" + itemA + "/availability", body("isAvailable", false)).expect(404);
        asB.delete(MENU + "/items/" + itemA).expect(404);
        asB.patch(MENU + "/categories/" + catA, body("name", "Hacked")).expect(404);
        asB.delete(MENU + "/categories/" + catA).expect(404);
        item(b, catA, "name", "Injected").expect(404, "CATEGORY_NOT_FOUND");
        String own = item(b, category(b, "B mains"), "name", "B dish").expect(201).json().path("id").asString();
        asB.patch(MENU + "/items/" + own, body("categoryId", catA)).expect(404);
        assertThat(menu(a)).isEqualTo(before);
        assertThat(names(menu(b).get(0).path("items"))).containsExactly("B dish");
    }
}
