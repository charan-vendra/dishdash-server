package in.dishdash.delivery;

import static in.dishdash.common.testing.Api.body;
import static org.mockito.Mockito.when;

import in.dishdash.common.auth.UserType;
import in.dishdash.common.clients.MediaClient;
import in.dishdash.common.clients.MediaClient.ReadyUpload;
import in.dishdash.common.clients.OrderClient;
import in.dishdash.common.clients.OrderView;
import in.dishdash.common.testing.Api;
import in.dishdash.common.testing.ServiceTest;
import in.dishdash.common.testing.TestAuth;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Orders and files live in other services, which are stand-ins here. */
@Import(TestAuth.class)
abstract class DeliveryTest extends ServiceTest {
    static final String ME = "/api/v1/delivery";
    static final String ADMIN = "/api/v1/admin/delivery-partners";
    static final double LNG = 80.648;
    static final double RESTAURANT_LAT = 16.5062; // Benz Circle, Vijayawada
    static final double NEARBY_LAT = 16.52; // ~1.5 km
    static final double FAR_LAT = 17.2; // ~77 km

    final String ops = TestAuth.admin("DELIVERY_OPERATIONS_ADMIN");

    @MockitoBean
    OrderClient orders;

    @MockitoBean
    MediaClient media;

    record Rider(UUID userId, String id, String token) {}

    static Map<String, Object> profile(Object... over) {
        Map<String, Object> m = body(
                "name", "Suresh", "phone", "98480 22338", "vehicleType", "SCOOTER", "vehicleNumber", "ap 39 ab 1234");
        m.putAll(body(over));
        return m;
    }

    static String rider(UUID id) {
        return TestAuth.token(id, UserType.DELIVERY_PARTNER);
    }

    Rider pending() {
        UUID id = UUID.randomUUID();
        String token = rider(id);
        String pid = api.as(token).post(ME + "/profile", profile()).expect(201).json().path("id").asString();
        return new Rider(id, pid, token);
    }

    Rider approved() {
        Rider r = pending();
        for (String kind : List.of("ID_PROOF", "DRIVING_LICENCE", "VEHICLE_RC")) attach(r, kind).expect(200);
        act(ops, r, "approve").expect(200);
        return r;
    }

    Rider online(double latitude) {
        Rider r = approved();
        goOnline(r, latitude).expect(200);
        return r;
    }

    Api.Response goOnline(Rider r, double latitude) {
        return api.as(r.token).put(ME + "/online", body("isOnline", true, "latitude", latitude, "longitude", LNG));
    }

    Api.Response act(String admin, Rider r, String action, Object... body) {
        return api.as(admin).post(ADMIN + "/" + r.id + "/" + action, body(body));
    }

    UUID upload(Rider r, String contentType) {
        UUID id = UUID.randomUUID();
        when(media.assertReady(id, r.userId, "partner-document")).thenReturn(new ReadyUpload(id, contentType, 100));
        return id;
    }

    Api.Response attach(Rider r, String kind) {
        return attach(r, kind, upload(r, "image/png"));
    }

    Api.Response attach(Rider r, String kind, UUID uploadId) {
        return api.as(r.token).put(ME + "/documents/" + kind, body("uploadId", uploadId));
    }

    static OrderView order(UUID customerId, UUID courierId, String status, double restaurantLatitude) {
        return new OrderView(
                UUID.randomUUID(), 1042, customerId, UUID.randomUUID(),
                "Kalyani Biryani House", "12-4-5, Eluru Road", "+919848022338", restaurantLatitude, LNG,
                courierId, courierId == null ? null : "Suresh", status, null, "COD",
                "80.00", "25.00", "114.00",
                "Ravi", "+919848011111", "Flat 4B, Sai Residency", null, 16.5232, LNG, 1.9, null,
                Instant.parse("2026-11-09T12:00:00Z"),
                List.of(new OrderView.Item("Idli", null, 2), new OrderView.Item("Biryani", "Half", 1)));
    }
}
