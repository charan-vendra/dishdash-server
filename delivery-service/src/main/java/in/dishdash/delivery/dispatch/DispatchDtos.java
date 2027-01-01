package in.dishdash.delivery.dispatch;

import in.dishdash.common.clients.OrderView;
import in.dishdash.common.paging.PageQuery;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class DispatchDtos {
    private DispatchDtos() {}

    /** {@code active} is the current delivery, {@code history} the delivered ones. */
    public enum Scope {
        active,
        history
    }

    public static class JobsQuery extends PageQuery {
        public Scope scope = Scope.active;
    }

    /** A job a partner can still claim. The customer's name, phone and exact address are NOT included yet. */
    public record AvailableJob(
            UUID id,
            int number,
            String status,
            String restaurantName,
            String restaurantAddress,
            double restaurantLatitude,
            double restaurantLongitude,
            double distanceToPickupKm,
            double tripKm,
            int itemCount,
            Instant createdAt) {
        static AvailableJob of(OrderView o, double distanceToPickupKm) {
            return new AvailableJob(
                    o.id(),
                    o.number(),
                    o.status(),
                    o.restaurantName(),
                    o.restaurantAddress(),
                    o.restaurantLatitude(),
                    o.restaurantLongitude(),
                    distanceToPickupKm,
                    o.distanceKm(),
                    o.items().stream().mapToInt(OrderView.Item::quantity).sum(),
                    o.createdAt());
        }
    }

    /** A job the partner has claimed: everything needed to pick up and deliver. */
    public record Job(
            UUID id,
            int number,
            String status,
            String restaurantName,
            String restaurantAddress,
            String restaurantPhone,
            double restaurantLatitude,
            double restaurantLongitude,
            String customerName,
            String customerPhone,
            String customerAddress,
            String customerLandmark,
            double customerLatitude,
            double customerLongitude,
            String note,
            List<OrderView.Item> items,
            String paymentMethod,
            String cashToCollect,
            double tripKm,
            Instant createdAt) {
        static Job of(OrderView o) {
            return new Job(
                    o.id(),
                    o.number(),
                    o.status(),
                    o.restaurantName(),
                    o.restaurantAddress(),
                    o.restaurantPhone(),
                    o.restaurantLatitude(),
                    o.restaurantLongitude(),
                    o.contactName(),
                    o.contactPhone(),
                    o.addressLine(),
                    o.landmark(),
                    o.latitude(),
                    o.longitude(),
                    o.note(),
                    o.items(),
                    o.paymentMethod(),
                    "COD".equals(o.paymentMethod()) ? o.total() : "0.00",
                    o.distanceKm(),
                    o.createdAt());
        }
    }
}
