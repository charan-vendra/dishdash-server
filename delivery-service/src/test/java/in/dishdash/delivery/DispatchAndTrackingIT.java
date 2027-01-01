package in.dishdash.delivery;

import static in.dishdash.common.testing.Api.body;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import in.dishdash.common.auth.UserType;
import in.dishdash.common.clients.OrderClient.Courier;
import in.dishdash.common.clients.OrderView;
import in.dishdash.common.error.AppException;
import in.dishdash.common.paging.Page;
import in.dishdash.common.testing.TestAuth;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class DispatchAndTrackingIT extends DeliveryTest {
    static final String AVAILABLE = ME + "/jobs/available";
    final UUID customerId = UUID.randomUUID();

    @Test
    void offersNearbyJobsNearestFirstWithoutTheCustomersDetails() {
        Rider r = online(NEARBY_LAT);
        OrderView near = order(customerId, null, "ACCEPTED", RESTAURANT_LAT);
        OrderView nearer = order(customerId, null, "PREPARING", NEARBY_LAT);
        when(orders.claimable()).thenReturn(List.of(near, order(customerId, null, "ACCEPTED", FAR_LAT), nearer));
        JsonNode items = api.as(r.token()).get(AVAILABLE).expect(200).json().path("items");
        assertThat(items.size()).isEqualTo(2);
        assertThat(items.get(0).path("id").asString()).isEqualTo(nearer.id().toString());
        JsonNode job = items.get(1);
        assertThat(job.path("distanceToPickupKm").asDouble()).isEqualTo(1.5);
        assertThat(job.path("itemCount").asInt()).isEqualTo(3);
        assertThat(job.path("tripKm").asDouble()).isEqualTo(1.9);
        assertThat(job.toString()).doesNotContain("Sai Residency", "9848011111", "Ravi");
    }

    @Test
    void jobsNeedAnApprovedOnlinePartnerWithARecentPosition() {
        api.as(pending().token()).get(AVAILABLE).expect(409, "PARTNER_NOT_ACTIVE");
        Rider r = approved();
        api.as(r.token()).get(AVAILABLE).expect(409, "PARTNER_OFFLINE");
        goOnline(r, NEARBY_LAT).expect(200);
        clock.advance(Duration.ofMinutes(31));
        api.as(r.token()).get(AVAILABLE).expect(409, "LOCATION_STALE");
        api.as(r.token()).put(ME + "/location", body("latitude", NEARBY_LAT, "longitude", LNG)).expect(200);
        api.as(r.token()).get(AVAILABLE).expect(200);
        act(ops, r, "suspend", "reason", "Customer complaint").expect(200);
        assertThat(api.as(r.token()).get(ME + "/profile").json().path("isOnline").asBoolean(true)).isFalse();
        api.as(r.token()).post(ME + "/jobs/" + UUID.randomUUID() + "/claim").expect(409, "PARTNER_NOT_ACTIVE");
    }

    @Test
    void claimingRevealsTheDropDetails() {
        Rider r = online(NEARBY_LAT);
        OrderView o = order(customerId, r.userId(), "ACCEPTED", RESTAURANT_LAT);
        when(orders.claim(o.id(), new Courier(r.userId(), "Suresh", "+919848022338", "SCOOTER AP39AB1234")))
                .thenReturn(o);
        JsonNode job = api.as(r.token()).post(ME + "/jobs/" + o.id() + "/claim").expect(200).json();
        assertThat(job.path("customerName").asString()).isEqualTo("Ravi");
        assertThat(job.path("customerPhone").asString()).isEqualTo("+919848011111");
        assertThat(job.path("customerAddress").asString()).isEqualTo("Flat 4B, Sai Residency");
        assertThat(job.path("cashToCollect").asString()).isEqualTo("114.00");
        assertThat(job.path("items").get(1).toString())
                .isEqualTo("{\"name\":\"Biryani\",\"variantName\":\"Half\",\"quantity\":1}");
    }

    @Test
    void passesOnWhatOrderServiceDecides() {
        Rider r = online(NEARBY_LAT);
        UUID id = UUID.randomUUID();
        when(orders.claim(org.mockito.ArgumentMatchers.eq(id), org.mockito.ArgumentMatchers.any()))
                .thenThrow(AppException.conflict("JOB_ALREADY_TAKEN", "Another delivery partner took this order first"));
        when(orders.getForCourier(r.userId(), id))
                .thenThrow(AppException.notFound("ORDER_NOT_FOUND", "Order not found"));
        when(orders.forCourier(r.userId(), "history", 2, 5)).thenReturn(new Page<>(List.of(), 2, 5, 5));
        String job = ME + "/jobs/" + id;
        api.as(r.token()).post(job + "/claim").expect(409, "JOB_ALREADY_TAKEN");
        api.as(r.token()).get(job).expect(404, "ORDER_NOT_FOUND");
        api.as(r.token()).post(job + "/release").expect(204);
        verify(orders).release(r.userId(), id);
        assertThat(api.as(r.token()).get(ME + "/jobs?scope=history&page=2&pageSize=5").expect(200).json()
                        .path("total").asInt())
                .isEqualTo(5);
        api.as(r.token()).get(ME + "/jobs?scope=all").expect(400);
    }

    @Test
    void tellsOtherServicesWhoIsAvailable() {
        Rider near = online(NEARBY_LAT);
        Rider nearest = online(RESTAURANT_LAT);
        online(FAR_LAT);
        approved();
        String url = "/internal/partners/near?latitude=" + RESTAURANT_LAT + "&longitude=" + LNG;
        assertThat(api.internal().get(url).expect(200).json().toString())
                .isEqualTo("[\"" + nearest.userId() + "\",\"" + near.userId() + "\"]");
        assertThat(api.internal().get("/internal/partners/available-count").json().path("count").asInt()).isEqualTo(3);
        clock.advance(Duration.ofMinutes(11));
        assertThat(api.internal().get(url).json().size()).isZero();
    }

    private JsonNode track(OrderView o) {
        when(orders.find(o.id())).thenReturn(Optional.of(o));
        return api.as(TestAuth.token(customerId, UserType.CUSTOMER))
                .get("/api/v1/tracking/orders/" + o.id())
                .expect(200)
                .json();
    }

    @Test
    void theCustomerFollowsTheCourierUntilDelivery() {
        Rider r = online(16.520012345);
        assertThat(track(order(customerId, null, "ACCEPTED", RESTAURANT_LAT)).path("courier").isNull()).isTrue();
        OrderView o = order(customerId, r.userId(), "PICKED_UP", RESTAURANT_LAT);
        JsonNode c = track(o).path("courier");
        assertThat(c.path("latitude").asDouble()).isEqualTo(16.52001);
        assertThat(c.path("live").asBoolean()).isTrue();
        clock.advance(Duration.ofMinutes(3));
        assertThat(track(o).path("courier").path("live").asBoolean(true)).isFalse();
        JsonNode done = track(order(customerId, r.userId(), "DELIVERED", RESTAURANT_LAT));
        assertThat(done.path("status").asString()).isEqualTo("DELIVERED");
        assertThat(done.path("courier").isNull()).isTrue();
    }

    @Test
    void trackingIsPrivate() {
        Rider r = online(NEARBY_LAT);
        OrderView o = order(customerId, r.userId(), "PICKED_UP", RESTAURANT_LAT);
        track(o);
        String other = TestAuth.token(UUID.randomUUID(), UserType.CUSTOMER);
        String url = "/api/v1/tracking/orders/";
        api.as(other).get(url + o.id()).expect(404, "ORDER_NOT_FOUND");
        api.as(other).get(url + UUID.randomUUID()).expect(404, "ORDER_NOT_FOUND");
        api.as(r.token()).get(url + o.id()).expect(403);
        api.get(url + o.id()).expect(401);
    }
}
