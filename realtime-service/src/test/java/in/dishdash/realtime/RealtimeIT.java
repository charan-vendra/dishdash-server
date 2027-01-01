package in.dishdash.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.clients.DeliveryClient;
import in.dishdash.common.clients.OrderClient;
import in.dishdash.common.clients.OrderView;
import in.dishdash.common.clients.RestaurantClient;
import in.dishdash.common.error.AppException;
import in.dishdash.common.testing.Events;
import in.dishdash.common.testing.TestAuth;
import io.socket.client.Ack;
import io.socket.client.IO;
import io.socket.client.Socket;
import java.net.ServerSocket;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Real sockets, with the official Socket.IO client. Kafka is replaced by calling the listener. */
@SpringBootTest(
        properties = {
            "spring.cloud.config.enabled=false",
            "spring.cloud.bus.enabled=false",
            "spring.cloud.stream.function.autodetect=false",
            "spring.cloud.function.definition=",
            "eureka.client.enabled=false"
        })
@Import({TestAuth.class, RealtimeIT.OneOpenRoom.class})
class RealtimeIT {
    static final int PORT = freePort();
    static final UUID ALICE = UUID.randomUUID();

    final UUID owner = UUID.randomUUID(), courier = UUID.randomUUID(), nearby = UUID.randomUUID();
    final UUID restaurant = UUID.randomUUID(), orderId = UUID.randomUUID();
    final List<Socket> sockets = new ArrayList<>();

    @Autowired
    SocketServer server;

    @Autowired
    LiveUpdates live;

    @MockitoBean
    OrderClient orders;

    @MockitoBean
    RestaurantClient restaurants;

    @MockitoBean
    DeliveryClient delivery;

    @TestConfiguration
    static class OneOpenRoom {
        @Bean
        RoomAuthorizer orderRooms() {
            return new RoomAuthorizer() {
                @Override
                public String kind() {
                    return "order";
                }

                @Override
                public boolean canJoin(AuthenticatedUser user, String id) {
                    return id.equals("o-1") && user.id().equals(ALICE);
                }
            };
        }
    }

    @DynamicPropertySource
    static void port(DynamicPropertyRegistry r) {
        r.add("dishdash.realtime.socket-port", () -> PORT);
    }

    static int freePort() {
        try (ServerSocket s = new ServerSocket(0)) {
            return s.getLocalPort();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @AfterEach
    void closeAll() {
        sockets.forEach(Socket::close);
    }

    record Heard(String event, String json) {}

    /** A phone, and everything it hears. */
    class Phone {
        final BlockingQueue<Heard> heard = new LinkedBlockingQueue<>();
        final CompletableFuture<String> connected = new CompletableFuture<>();
        final CompletableFuture<Void> dropped = new CompletableFuture<>();
        final Socket socket;

        Phone(Map<String, String> auth) {
            IO.Options o = new IO.Options();
            o.transports = new String[] {"websocket"};
            o.forceNew = true;
            o.reconnection = false;
            o.auth = auth;
            socket = IO.socket(java.net.URI.create("http://127.0.0.1:" + PORT + "/realtime"), o);
            sockets.add(socket);
            socket.on(Socket.EVENT_CONNECT, a -> connected.complete("connected"));
            // The JavaScript client turns this object into an Error with the same message.
            socket.on(Socket.EVENT_CONNECT_ERROR, a -> connected.complete(
                    a[0] instanceof JSONObject e ? e.optString("message") : String.valueOf(a[0])));
            socket.on(Socket.EVENT_DISCONNECT, a -> dropped.complete(null));
            for (String event : List.of("order.updated", "jobs.changed", "order.status", "ops.alert"))
                socket.on(event, a -> heard.add(new Heard(event, a[0].toString())));
            socket.connect();
        }

        String outcome() {
            return connected.orTimeout(5, TimeUnit.SECONDS).join();
        }

        Heard next() throws InterruptedException {
            return heard.poll(3, TimeUnit.SECONDS);
        }

        String ask(String event, Object room) throws Exception {
            CompletableFuture<String> answer = new CompletableFuture<>();
            socket.emit(event, new Object[] {new JSONObject(Map.of("room", room))}, (Ack) a ->
                    answer.complete(a[0].toString()));
            return answer.get(3, TimeUnit.SECONDS);
        }
    }

    Phone phone(String token) {
        Phone p = new Phone(Map.of("token", token));
        assertThat(p.outcome()).isEqualTo("connected");
        return p;
    }

    Phone phone(UUID id, UserType type) {
        return phone(TestAuth.token(id, type));
    }

    static void quiet(Phone... phones) throws InterruptedException {
        Thread.sleep(300);
        for (Phone p : phones) assertThat(p.heard).isEmpty();
    }

    // ── connecting

    @Test
    void refusesAConnectionWithoutAValidToken() {
        assertThat(new Phone(Map.of("token", "garbage")).outcome()).isEqualTo("UNAUTHORIZED");
        assertThat(new Phone(Map.of()).outcome()).isEqualTo("UNAUTHORIZED");
    }

    @Test
    void aClientThatOffersNoTokenAtAllIsHungUpOn() {
        Phone p = new Phone(null);
        p.outcome();
        p.dropped.orTimeout(5, TimeUnit.SECONDS).join();
        assertThat(p.socket.connected()).isFalse();
    }

    @Test
    void privateEventsReachOnlyTheirUser() throws Exception {
        Phone alice = phone(ALICE, UserType.CUSTOMER);
        Phone bob = phone(UUID.randomUUID(), UserType.CUSTOMER);
        server.emit(Rooms.user(ALICE), "order.updated", Map.of("status", "ACCEPTED"));
        assertThat(alice.next()).isEqualTo(new Heard("order.updated", "{\"status\":\"ACCEPTED\"}"));
        quiet(bob);
    }

    // ── rooms

    @Test
    void nobodyPicksTheirOwnRooms() throws Exception {
        Phone p = phone(ALICE, UserType.CUSTOMER);
        for (String room : List.of(
                "order:abc", "restaurant:1", "admin:ops", "user:someone-else", "nonsense", "order:../x", ":x"))
            assertThat(new JSONObject(p.ask("subscribe", room)).getString("error")).as(room).isEqualTo("FORBIDDEN");
        assertThat(new JSONObject(p.ask("subscribe", 42)).getString("error")).isEqualTo("INVALID_REQUEST");
        assertThat(new JSONObject(p.ask("unsubscribe", 42)).getBoolean("ok")).isFalse();
    }

    @Test
    void anAuthorizedRoomCanBeJoinedAndLeft() throws Exception {
        Phone alice = phone(ALICE, UserType.CUSTOMER);
        Phone bob = phone(UUID.randomUUID(), UserType.CUSTOMER);
        JSONObject ok = new JSONObject(alice.ask("subscribe", "order:o-1"));
        assertThat(ok.getBoolean("ok")).isTrue();
        assertThat(ok.getString("room")).isEqualTo("order:o-1");
        assertThat(new JSONObject(bob.ask("subscribe", "order:o-1")).getString("error")).isEqualTo("FORBIDDEN");
        server.emit("order:o-1", "order.status", Map.of("status", "PICKED_UP"));
        assertThat(alice.next().event()).isEqualTo("order.status");

        alice.ask("unsubscribe", "order:o-1");
        alice.ask("unsubscribe", Rooms.user(ALICE)); // refused quietly
        server.emit("order:o-1", "order.status", Map.of("status", "DELIVERED"));
        server.emit(Rooms.user(ALICE), "order.updated", Map.of());
        assertThat(alice.next().event()).isEqualTo("order.updated");
        quiet(bob);
    }

    @Test
    void onlyAdminsWithThePermissionSeeLiveOperations() throws Exception {
        Phone ops = phone(TestAuth.admin("OPERATIONS_ADMIN"));
        Phone marketing = phone(TestAuth.admin("MARKETING_ADMIN"));
        Phone customer = phone(ALICE, UserType.CUSTOMER);
        Thread.sleep(300); // the permission is looked up after connecting
        server.emit(Rooms.ADMIN_OPS, "ops.alert", Map.of("kind", "UNASSIGNED_ORDER"));
        assertThat(ops.next()).isEqualTo(new Heard("ops.alert", "{\"kind\":\"UNASSIGNED_ORDER\"}"));
        quiet(marketing, customer);
    }

    // ── order events

    void order(String status, UUID courierId) {
        when(orders.find(orderId))
                .thenReturn(Optional.of(new OrderView(
                        orderId, 1042, ALICE, restaurant, "Kalyani", "x", "x", 16.5, 80.6, courierId, null, status, null,
                        "ONLINE", "80.00", "25.00", "114.00", "Alice", "+919848011111", "Flat 4B", null, 16.5, 80.6, 2,
                        null, Instant.now(), List.of())));
        when(restaurants.byId(restaurant)).thenReturn(new RestaurantClient.Ref(restaurant, owner));
        when(delivery.near(anyDouble(), anyDouble())).thenReturn(List.of(nearby));
    }

    Heard hint(String status, String event) {
        return new Heard(
                "order.updated",
                "{\"orderId\":\"%s\",\"status\":\"%s\",\"event\":\"%s\"}".formatted(orderId, status, event));
    }

    static tools.jackson.databind.JsonNode fields(Heard h) {
        return new tools.jackson.databind.json.JsonMapper().readTree(h.json());
    }

    void happens(String type) {
        boolean payment = type.startsWith("payments.");
        live.on(Events.event(
                type,
                payment ? UUID.randomUUID() : orderId,
                payment ? Map.of("orderId", orderId.toString()) : Map.of()));
    }

    @Test
    void tellsEveryoneInvolvedAndNobodyElse() throws Exception {
        Phone customer = phone(ALICE, UserType.CUSTOMER);
        Phone kitchen = phone(owner, UserType.RESTAURANT_STAFF);
        Phone rider = phone(courier, UserType.DELIVERY_PARTNER);
        Phone near = phone(nearby, UserType.DELIVERY_PARTNER);
        Phone other = phone(UUID.randomUUID(), UserType.CUSTOMER);

        order("ACCEPTED", null);
        happens("orders.order.accepted");
        Heard accepted = hint("ACCEPTED", "orders.order.accepted");
        // Only an id and a status: no name, phone or address.
        assertThat(fields(customer.next())).isEqualTo(fields(accepted));
        assertThat(kitchen.next().event()).isEqualTo("order.updated");
        assertThat(near.next()).isEqualTo(new Heard("jobs.changed", "{\"orderId\":\"" + orderId + "\"}"));
        quiet(rider, other);

        order("READY_FOR_PICKUP", courier);
        happens("orders.order.ready");
        for (Phone p : List.of(customer, kitchen, rider))
            assertThat(new JSONObject(p.next().json()).getString("status")).isEqualTo("READY_FOR_PICKUP");
        quiet(near, other);

        order("PLACED", null);
        happens("payments.payment.succeeded");
        assertThat(new JSONObject(customer.next().json()).getString("event")).isEqualTo("payments.payment.succeeded");
        quiet(kitchen, rider, near, other);
    }

    @Test
    void neverFailsBecauseSomethingElseDoes() throws Exception {
        Phone customer = phone(ALICE, UserType.CUSTOMER);
        order("ACCEPTED", null);
        when(restaurants.byId(any())).thenThrow(AppException.unavailable());
        happens("orders.order.placed");
        assertThat(customer.next()).as("told before the failure").isNotNull();
        doThrow(AppException.unavailable()).when(orders).find(any());
        happens("orders.order.placed");
        happens("something.unknown.happened");
        quiet(customer);
    }
}
