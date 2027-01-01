package in.dishdash.restaurant;

import static in.dishdash.common.testing.Api.body;
import static org.assertj.core.api.Assertions.assertThat;

import in.dishdash.common.testing.Api;
import in.dishdash.common.testing.TestAuth;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class OnboardingIT extends RestaurantTest {
    final String verifier = TestAuth.admin("RESTAURANT_VERIFICATION_ADMIN");
    final String root = TestAuth.admin("SUPER_ADMIN");

    Api.Response act(String token, String id, String action, Object... body) {
        return api.as(token).post(ADMIN + "/" + id + "/" + action, body(body));
    }

    JsonNode profile(Owner o) {
        return api.as(o.token()).get(PROFILE).expect(200).json();
    }

    @Test
    void registersAPendingClosedRestaurant() {
        Owner o = pending();
        JsonNode r = profile(o);
        assertThat(r.path("status").asString()).isEqualTo("PENDING_VERIFICATION");
        assertThat(r.path("isOpen").asBoolean(true)).isFalse();
        assertThat(r.path("phone").asString()).isEqualTo("+919848022338");
        assertThat(r.path("ownerUserId").asString()).isEqualTo(o.userId().toString());
        assertThat(r.path("cuisines").toString()).isEqualTo("[\"Biryani\",\"Andhra Meals\"]");
        assertThat(r.path("latitude").asDouble()).isEqualTo(16.5062);
        assertThat(r.has("email")).isTrue();
        assertThat(r.path("reviewedAt").isNull()).isTrue();
        assertThat(audited("restaurant.registered")).singleElement()
                .satisfies(a -> assertThat(a.path("targetId").asString()).isEqualTo(o.id()));
        assertThat(published("restaurants.restaurant.registered")).hasSize(1);
    }

    @Test
    void oneRestaurantPerOwnerEvenWhenSubmittedTwiceAtOnce() {
        String t = staff();
        List<Api.Response> r = together(() -> register(t), () -> register(t));
        assertThat(r).extracting(Api.Response::status).containsExactlyInAnyOrder(201, 409);
        r.stream().filter(x -> x.status() == 409).forEach(x -> x.expect(409, "RESTAURANT_ALREADY_REGISTERED"));
        assertThat(count("restaurants.restaurants")).isEqualTo(1);
    }

    @Test
    void refusesBadInput() {
        String t = staff();
        register(t, "phone", "12345").expect(400, "INVALID_PHONE");
        register(t, "pincode", "5200").expect(400, "VALIDATION_ERROR");
        register(t, "cuisines", List.of("Martian")).expect(400, "VALIDATION_ERROR");
        register(t, "cuisines", List.of()).expect(400, "VALIDATION_ERROR");
        register(t, "latitude", 123).expect(400, "VALIDATION_ERROR");
        register(t, "prepTimeMinutes", 2).expect(400, "VALIDATION_ERROR");
        register(t, "landmark", "").expect(400, "VALIDATION_ERROR");
        register(t, "landmark", null).expect(400, "VALIDATION_ERROR");
        register(t, "email", "nope").expect(400, "VALIDATION_ERROR");
        register(t, "isActive", true).expect(400, "VALIDATION_ERROR");
        register(t, "status", "ACTIVE").expect(400, "VALIDATION_ERROR");
        assertThat(count("restaurants.restaurants")).isZero();
        register(customer()).expect(403);
        api.post(PROFILE, payload()).expect(401);
    }

    @Test
    void approvingRecordsWhoAndWhat() {
        Owner o = pending();
        UUID adminId = UUID.randomUUID();
        JsonNode r = act(TestAuth.admin(adminId, "RESTAURANT_VERIFICATION_ADMIN"), o.id(), "approve").expect(200).json();
        assertThat(r.path("status").asString()).isEqualTo("ACTIVE");
        assertThat(r.path("reviewedAt").asString()).endsWith("Z");
        JsonNode a = audited("restaurant.approved").getFirst();
        assertThat(a.path("actorId").asString()).isEqualTo(adminId.toString());
        assertThat(a.path("before").toString()).isEqualTo("{\"status\":\"PENDING_VERIFICATION\"}");
        assertThat(a.path("after").path("status").asString()).isEqualTo("ACTIVE");
        assertThat(published("restaurants.restaurant.approved").getFirst().path("ownerUserId").asString())
                .isEqualTo(o.userId().toString());
        assertThat(profile(o).path("status").asString()).isEqualTo("ACTIVE");
    }

    @Test
    void twoAdminsApprovingAtOnceMakeOneChange() {
        Owner o = pending();
        assertThat(together(() -> act(verifier, o.id(), "approve"), () -> act(root, o.id(), "approve")))
                .extracting(Api.Response::status)
                .containsExactlyInAnyOrder(200, 409);
        assertThat(audited("restaurant.approved")).hasSize(1);
        assertThat(published("restaurants.restaurant.approved")).hasSize(1);
        act(verifier, o.id(), "approve").expect(409, "INVALID_STATE");
    }

    @Test
    void aRejectedOwnerSeesWhyFixesItAndResubmits() {
        Owner o = pending();
        api.as(o.token()).post(PROFILE + "/resubmit").expect(409, "INVALID_STATE");
        act(verifier, o.id(), "reject", "reason", "no").expect(400);
        act(verifier, o.id(), "reject").expect(400);
        act(verifier, o.id(), "reject", "reason", "FSSAI licence number is not visible").expect(200);
        assertThat(profile(o).path("statusReason").asString()).isEqualTo("FSSAI licence number is not visible");
        act(verifier, o.id(), "approve").expect(409);

        JsonNode edited = api.as(o.token()).patch(PROFILE, body("description", null, "name", "New name")).expect(200).json();
        assertThat(edited.path("description").isNull()).isTrue();
        assertThat(edited.path("name").asString()).isEqualTo("New name");
        assertThat(edited.path("city").asString()).isEqualTo("Vijayawada");
        JsonNode again = api.as(o.token()).post(PROFILE + "/resubmit").expect(200).json();
        assertThat(again.path("status").asString()).isEqualTo("PENDING_VERIFICATION");
        assertThat(again.path("statusReason").isNull()).isTrue();
        act(verifier, o.id(), "approve").expect(200);
    }

    @Test
    void suspendingClosesAndLocksTheRestaurant() {
        Owner o = restaurant();
        act(root, o.id(), "suspend", "reason", "Hygiene complaint under review").expect(200);
        JsonNode r = profile(o);
        assertThat(r.path("status").asString()).isEqualTo("SUSPENDED");
        assertThat(r.path("isOpen").asBoolean(true)).isFalse();
        api.as(o.token()).patch(PROFILE, body("description", "x")).expect(409, "RESTAURANT_SUSPENDED");
        open(o, true).expect(409, "RESTAURANT_NOT_ACTIVE");
        JsonNode back = act(root, o.id(), "reactivate").expect(200).json();
        assertThat(back.path("status").asString()).isEqualTo("ACTIVE");
        assertThat(back.path("isOpen").asBoolean(true)).as("the owner reopens deliberately").isFalse();
        act(root, pending().id(), "suspend", "reason", "Because reasons").expect(409);
    }

    @Test
    void viewingIsNotVerifyingAndVerifyingIsNotFinance() {
        Owner o = pending();
        String finance = TestAuth.admin("FINANCE_ADMIN");
        api.as(finance).get(ADMIN).expect(200);
        act(finance, o.id(), "approve").expect(403, "MISSING_PERMISSION");
        api.as(TestAuth.admin("MARKETING_ADMIN")).get(ADMIN).expect(403);
        act(verifier, o.id(), "approve").expect(200);
        act(finance, o.id(), "suspend", "reason", "Not my job at all").expect(403);
        act(verifier, o.id(), "suspend", "reason", "Verified problem found").expect(200);
        for (String t : List.of(o.token(), customer())) {
            api.as(t).get(ADMIN).expect(403);
            act(t, o.id(), "approve").expect(403);
        }
        api.get(ADMIN).expect(401);
    }

    @Test
    void listsWithFilters() {
        Owner first = pending();
        pending("name", "Guntur Spice Hub", "city", "Guntur", "area", "Brodipet");
        act(verifier, first.id(), "approve").expect(200);
        JsonNode all = api.as(verifier).get(ADMIN + "?pageSize=1").expect(200).json();
        assertThat(all.path("total").asInt()).isEqualTo(2);
        assertThat(all.path("items").size()).isEqualTo(1);
        assertThat(names(api.as(verifier).get(ADMIN + "?status=PENDING_VERIFICATION").json().path("items")))
                .containsExactly("Guntur Spice Hub");
        assertThat(api.as(verifier).get(ADMIN + "?q=vijayawada").json().path("total").asInt()).isEqualTo(1);
        api.as(verifier).get(ADMIN + "?status=NOPE").expect(400, "VALIDATION_ERROR");
        api.as(verifier).get(ADMIN + "/" + UUID.randomUUID()).expect(404, "RESTAURANT_NOT_FOUND");
        api.as(verifier).get(ADMIN + "/not-a-uuid").expect(400);
    }

    @Test
    void openingNeedsApprovalAndHoursAreChecked() {
        Owner o = pending();
        open(o, true).expect(409, "RESTAURANT_NOT_ACTIVE");
        act(verifier, o.id(), "approve").expect(200);
        assertThat(open(o, true).expect(200).json().path("isOpen").asBoolean()).isTrue();
        assertThat(open(o, false).expect(200).json().path("isOpen").asBoolean()).isFalse();

        var week = IntStream.range(0, 7)
                .mapToObj(d -> body("dayOfWeek", 6 - d, "opensAt", "10:00", "closesAt", "22:30", "isClosed", d == 5))
                .toList();
        api.as(o.token()).put("/api/v1/restaurant/hours", body("hours", week)).expect(200);
        JsonNode hours = api.as(o.token())
                .put("/api/v1/restaurant/hours", body("hours", week))
                .expect(200)
                .json()
                .path("hours");
        assertThat(hours).isEqualTo(profile(o).path("hours"));
        assertThat(hours.size()).isEqualTo(7);
        assertThat(hours.get(1).path("isClosed").asBoolean()).isTrue();
        api.as(o.token())
                .put("/api/v1/restaurant/hours", body("hours", List.of(
                        body("dayOfWeek", 1, "opensAt", "25:00", "closesAt", "22:00", "isClosed", false))))
                .expect(400, "INVALID_HOURS");
        api.as(o.token())
                .put("/api/v1/restaurant/hours", body("hours", List.of(week.get(0), week.get(0))))
                .expect(400, "INVALID_HOURS");
        api.as(staff()).get(PROFILE).expect(404, "RESTAURANT_NOT_FOUND");
    }
}
