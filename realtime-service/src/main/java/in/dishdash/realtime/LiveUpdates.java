package in.dishdash.realtime;

import static in.dishdash.realtime.LiveUpdates.Audience.COURIER;
import static in.dishdash.realtime.LiveUpdates.Audience.CUSTOMER;
import static in.dishdash.realtime.LiveUpdates.Audience.NEARBY_COURIERS;
import static in.dishdash.realtime.LiveUpdates.Audience.RESTAURANT;

import in.dishdash.common.clients.DeliveryClient;
import in.dishdash.common.clients.OrderClient;
import in.dishdash.common.clients.OrderView;
import in.dishdash.common.clients.RestaurantClient;
import in.dishdash.common.events.StoredEvent;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tells the phones involved in an order that something changed, the moment it happens (the apps still poll as a fallback).
 * The message is only a hint: an order id and its status. Apps refetch the order over the normal API, so nothing private
 * travels over the socket and a forged or stale hint can do no harm.
 *
 * <p>Best effort by design: whatever goes wrong here is logged and forgotten.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LiveUpdates {
    enum Audience {
        CUSTOMER,
        RESTAURANT,
        /** The partner who holds the order. */
        COURIER,
        /** Partners who could take it: the list of available jobs changed. */
        NEARBY_COURIERS
    }

    private static final Map<String, Set<Audience>> WHO = Map.of(
            "orders.order.placed", Set.of(CUSTOMER, RESTAURANT),
            "orders.order.accepted", Set.of(CUSTOMER, RESTAURANT, NEARBY_COURIERS),
            "orders.order.rejected", Set.of(CUSTOMER, RESTAURANT),
            "orders.order.preparing", Set.of(CUSTOMER, RESTAURANT, COURIER),
            "orders.order.courier_assigned", Set.of(CUSTOMER, RESTAURANT, COURIER, NEARBY_COURIERS),
            "orders.order.ready", Set.of(CUSTOMER, RESTAURANT, COURIER),
            "orders.order.picked_up", Set.of(CUSTOMER, RESTAURANT, COURIER),
            "orders.order.delivered", Set.of(CUSTOMER, RESTAURANT, COURIER),
            // The pay screen is waiting for exactly these.
            "payments.payment.succeeded", Set.of(CUSTOMER),
            "payments.payment.failed", Set.of(CUSTOMER));

    private final SocketServer sockets;
    private final OrderClient orders;
    private final RestaurantClient restaurants;
    private final DeliveryClient delivery;

    public void on(StoredEvent e) {
        Set<Audience> who = WHO.get(e.type());
        if (who == null) return;
        try {
            String orderId = e.type().startsWith("payments.") ? e.text("orderId") : e.aggregateId();
            if (orderId != null) orders.find(UUID.fromString(orderId)).ifPresent(o -> tell(o, who, e.type()));
        } catch (RuntimeException x) {
            log.warn("Could not publish a live update for {}: {}", e.type(), x.getMessage());
        }
    }

    private void tell(OrderView o, Set<Audience> who, String type) {
        Map<String, Object> hint = new LinkedHashMap<>();
        hint.put("orderId", o.id().toString());
        hint.put("status", o.status());
        hint.put("event", type);
        Set<UUID> users = new LinkedHashSet<>();
        if (who.contains(CUSTOMER)) users.add(o.customerId());
        if (who.contains(COURIER) && o.courierUserId() != null) users.add(o.courierUserId());
        users.forEach(id -> sockets.emit(Rooms.user(id), "order.updated", hint));
        if (who.contains(RESTAURANT)) {
            UUID owner = restaurants.byId(o.restaurantId()).ownerUserId();
            if (!users.contains(owner)) sockets.emit(Rooms.user(owner), "order.updated", hint);
        }
        if (who.contains(NEARBY_COURIERS))
            delivery.near(o.restaurantLatitude(), o.restaurantLongitude())
                    .forEach(id -> sockets.emit(
                            Rooms.user(id), "jobs.changed", Map.of("orderId", o.id().toString())));
    }

    @Configuration(proxyBeanMethods = false)
    static class Listening {
        /** The Kafka consumer (bound in dishdash-common.yml and application.yml). */
        @Bean
        Consumer<Message<byte[]>> domainEvents(LiveUpdates live, JsonMapper json) {
            return m -> live.on(json.readValue(m.getPayload(), StoredEvent.class));
        }
    }
}
