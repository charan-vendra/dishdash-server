package in.dishdash.notification;

import static in.dishdash.common.testing.Api.body;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import in.dishdash.common.auth.UserType;
import in.dishdash.common.clients.DeliveryClient;
import in.dishdash.common.clients.OrderClient;
import in.dishdash.common.clients.OrderView;
import in.dishdash.common.clients.RestaurantClient;
import in.dishdash.common.error.AppException;
import in.dishdash.common.events.Inbox;
import in.dishdash.common.testing.Api;
import in.dishdash.common.testing.Events;
import in.dishdash.common.testing.ServiceTest;
import in.dishdash.common.testing.TestAuth;
import in.dishdash.notification.message.EmailSender;
import in.dishdash.notification.message.SmsSender;
import in.dishdash.notification.push.PushSender;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@Import(TestAuth.class)
class NotificationIT extends ServiceTest {
    private record Sent(String app, PushSender.Push push) {}

    @MockitoBean
    PushSender sender;

    @MockitoBean
    SmsSender sms;

    @MockitoBean
    EmailSender email;

    @MockitoBean
    OrderClient orders;

    @MockitoBean
    RestaurantClient restaurants;

    @MockitoBean
    DeliveryClient delivery;

    @Autowired
    Inbox inbox;

    final List<Sent> sent = new ArrayList<>();
    final UUID customer = UUID.randomUUID();
    final UUID owner = UUID.randomUUID();
    final UUID courier = UUID.randomUUID();
    final UUID orderId = UUID.randomUUID();
    Events events;

    @BeforeEach
    void setUp() {
        events = new Events(inbox);
        when(sender.send(any(), any())).thenAnswer(i -> {
            List<PushSender.Push> batch = i.getArgument(1);
            batch.forEach(p -> sent.add(new Sent(i.getArgument(0), p)));
            return batch.stream().map(p -> new PushSender.Result(true, false, null)).toList();
        });
        UUID restaurantId = UUID.randomUUID();
        when(restaurants.byId(restaurantId)).thenReturn(new RestaurantClient.Ref(restaurantId, owner));
        when(orders.find(orderId))
                .thenReturn(Optional.of(new OrderView(
                        orderId, 1042, customer, restaurantId, "R", "A", "P", 16.5, 80.6, courier, "Suresh",
                        "ACCEPTED", null, "ONLINE", "80.00", "25.00", "110.00", "C", "P", "L", null, 16.5, 80.6, 2.1,
                        null, Instant.now(), List.of())));
    }

    static String tok(String s) {
        return "ExponentPushToken[" + s + "-aaaa]";
    }

    Api.Response register(UUID user, UserType type, String token, String locale) {
        return api.as(TestAuth.token(user, type))
                .post("/api/v1/devices", body("token", token, "platform", "android", "locale", locale));
    }

    List<String> titles(String token) {
        return sent.stream()
                .filter(s -> s.push.token().equals(token))
                .map(s -> s.push.title())
                .toList();
    }

    @Test
    void aPhoneBelongsToWhoeverRegisteredItLast() {
        UUID other = UUID.randomUUID();
        register(customer, UserType.CUSTOMER, tok("p"), "en").expect(204);
        register(customer, UserType.CUSTOMER, tok("p"), "en").expect(204);
        register(other, UserType.DELIVERY_PARTNER, tok("p"), "te").expect(204);
        assertThat(count("push.device_tokens")).isEqualTo(1);
        assertThat(db.sql("SELECT app_kind FROM push.device_tokens").query(String.class).single())
                .isEqualTo("delivery");

        String path = "/api/v1/devices/unregister";
        api.as(TestAuth.token(customer, UserType.CUSTOMER)).post(path, body("token", tok("p"))).expect(204);
        assertThat(count("push.device_tokens")).as("not theirs any more").isEqualTo(1);
        api.as(TestAuth.token(other, UserType.DELIVERY_PARTNER)).post(path, body("token", tok("p"))).expect(204);
        assertThat(count("push.device_tokens")).isZero();
    }

    @Test
    void refusesBadRegistrations() {
        register(customer, UserType.CUSTOMER, "not-a-token", "en").expect(400, "INVALID_PUSH_TOKEN");
        register(customer, UserType.CUSTOMER, tok("x"), "fr").expect(400, "VALIDATION_ERROR");
        api.as(TestAuth.admin("SUPER_ADMIN"))
                .post("/api/v1/devices", body("token", tok("y"), "platform", "ios", "locale", "en"))
                .expect(403);
        api.post("/api/v1/devices", body("token", tok("z"), "platform", "ios", "locale", "en")).expect(401);
    }

    @Test
    void everyStepReachesTheRightPeople() {
        UUID near = UUID.randomUUID();
        when(delivery.near(anyDouble(), anyDouble())).thenReturn(List.of(near));
        register(customer, UserType.CUSTOMER, tok("cust"), "en");
        register(owner, UserType.RESTAURANT_STAFF, tok("rest"), "te");
        register(courier, UserType.DELIVERY_PARTNER, tok("cour"), "en");
        register(near, UserType.DELIVERY_PARTNER, tok("near"), "en");
        for (String step :
                List.of("placed", "accepted", "courier_assigned", "ready", "picked_up", "delivered", "rejected"))
            events.deliver("orders.order." + step, orderId, Map.of());
        events.deliver("payments.payment.failed", UUID.randomUUID(), Map.of("orderId", orderId.toString()));

        assertThat(titles(tok("cust")))
                .containsExactly(
                        "Order accepted",
                        "Delivery partner assigned",
                        "Order is ready",
                        "On the way",
                        "Delivered",
                        "Order could not be accepted",
                        "Payment failed");
        assertThat(titles(tok("rest"))).hasSize(2).first().isEqualTo("కొత్త ఆర్డర్ #1042");
        assertThat(titles(tok("cour"))).containsExactly("Order is ready for pickup");
        assertThat(titles(tok("near"))).containsExactly("New order near you");
        Sent job = sent.stream().filter(s -> s.push.token().equals(tok("cour"))).findFirst().orElseThrow();
        assertThat(job.app).isEqualTo("delivery");
        assertThat(job.push.data()).containsEntry("type", "job").containsEntry("orderId", orderId.toString());
    }

    @Test
    void switchesOffDeadTokensAndSurvivesABrokenPushService() {
        register(owner, UserType.RESTAURANT_STAFF, tok("dead"), "en");
        // doThrow, because when(...) would call the answer that setUp installed.
        org.mockito.Mockito.doThrow(new IllegalStateException("boom")).when(sender).send(any(), any());
        events.deliver("orders.order.placed", orderId, Map.of());
        assertThat(db.sql("SELECT count(*) FROM shared.inbox_events WHERE processed_at IS NULL")
                        .query(Long.class)
                        .single())
                .isZero();
        org.mockito.Mockito.doReturn(List.of(new PushSender.Result(false, true, "DeviceNotRegistered")))
                .when(sender)
                .send(any(), any());
        events.deliver("orders.order.placed", orderId, Map.of());
        events.deliver("orders.order.placed", orderId, Map.of());
        verify(sender, org.mockito.Mockito.times(2)).send(any(), any());
    }

    @Test
    void retriesWhenAnotherServiceDoesNotAnswer() {
        register(customer, UserType.CUSTOMER, tok("cust"), "en");
        when(delivery.near(anyDouble(), anyDouble()))
                .thenThrow(AppException.unavailable())
                .thenReturn(List.of());
        events.deliver("orders.order.accepted", orderId, Map.of());
        assertThat(titles(tok("cust"))).isEmpty();
        clock.advance(java.time.Duration.ofSeconds(11));
        events.tick();
        assertThat(titles(tok("cust"))).containsExactly("Order accepted");
    }

    @Test
    void sendsCodesAndEmailForOtherServicesOnly() {
        var otp = body("phone", "+919848022338", "code", "123456", "ttlMinutes", 5);
        api.post("/internal/sms/otp", otp).expect(401);
        api.internal().post("/internal/sms/otp", otp).expect(204);
        verify(sms).sendOtp("+919848022338", "123456", 5);
        api.internal().post("/internal/email", body("to", "a@b.co", "subject", "S", "text", "T")).expect(204);
        verify(email).send("a@b.co", "S", "T");
    }
}
