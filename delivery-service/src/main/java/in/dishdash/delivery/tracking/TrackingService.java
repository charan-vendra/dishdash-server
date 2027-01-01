package in.dishdash.delivery.tracking;

import in.dishdash.common.clients.OrderClient;
import in.dishdash.common.clients.OrderView;
import in.dishdash.common.error.AppException;
import in.dishdash.delivery.partner.Partner;
import in.dishdash.delivery.partner.PartnerRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Lets a customer see where the courier of THEIR order is. Nobody else's, and never after delivery. */
@Service
@RequiredArgsConstructor
public class TrackingService {
    /** The courier is only shown between being assigned and the order finishing. */
    private static final Set<String> TRACKABLE = Set.of("ACCEPTED", "PREPARING", "READY_FOR_PICKUP", "PICKED_UP");
    /** A position older than this is shown as "last seen", not as live. */
    private static final Duration LIVE = Duration.ofSeconds(120);

    /** {@code courier} is null until one is assigned, and again once the order is delivered or ended. */
    public record Tracking(UUID orderId, String status, CourierPosition courier) {}

    public record CourierPosition(double latitude, double longitude, Instant updatedAt, boolean live) {
        static CourierPosition of(Partner p, Instant now) {
            return new CourierPosition(
                    metre(p.getLastLatitude()),
                    metre(p.getLastLongitude()),
                    p.getLastSeenAt(),
                    !p.getLastSeenAt().isBefore(now.minus(LIVE)));
        }

        /** Five decimals, about one metre: plenty for a map, no need for more. */
        private static double metre(double degrees) {
            return Math.round(degrees * 1e5) / 1e5;
        }
    }

    private final OrderClient orders;
    private final PartnerRepository partners;
    private final Clock clock;

    public Tracking forCustomer(UUID customerId, UUID orderId) {
        // The same 404 for "not yours" and "does not exist".
        OrderView o = orders.find(orderId)
                .filter(x -> x.customerId().equals(customerId))
                .orElseThrow(() -> AppException.notFound("ORDER_NOT_FOUND", "Order not found"));
        CourierPosition courier = o.courierUserId() == null || !TRACKABLE.contains(o.status())
                ? null
                : partners.findByUserId(o.courierUserId())
                        .filter(Partner::hasPosition)
                        .map(p -> CourierPosition.of(p, clock.instant()))
                        .orElse(null);
        return new Tracking(o.id(), o.status(), courier);
    }
}
