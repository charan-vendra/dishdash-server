package in.dishdash.order.order;

import in.dishdash.common.clients.OrderView;
import in.dishdash.common.money.Money;
import in.dishdash.common.paging.PageQuery;
import in.dishdash.order.order.Order.PaymentMethod;
import in.dishdash.order.pricing.PricingService.RestaurantQuote;
import in.dishdash.order.pricing.Quote.Wanted;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the order endpoints accept and return. */
public final class OrderDtos {
    private OrderDtos() {}

    public record CartLine(
            @NotNull UUID itemId,
            UUID variantId,
            @Size(max = 20) List<@NotNull UUID> addOnIds,
            @NotNull @Min(1) @Max(20) Integer quantity) {
        Wanted wanted() {
            return new Wanted(itemId, variantId, addOnIds, quantity);
        }
    }

    public record QuoteRequest(
            @NotNull UUID restaurantId,
            @NotNull @Size(min = 1, max = 30) List<@NotNull @Valid CartLine> lines,
            @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude) {}

    public record Address(
            @Size(min = 1, max = 80) String contactName,
            @NotNull String contactPhone,
            @NotNull @Size(min = 5, max = 200) String addressLine,
            @Size(max = 120) String landmark,
            @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude) {}

    /** {@code expectedTotal}: what the customer was shown. If prices moved since, the order is refused. */
    public record PlaceOrder(
            @NotNull UUID restaurantId,
            @NotNull @Size(min = 1, max = 30) List<@NotNull @Valid CartLine> lines,
            @NotNull @Valid Address address,
            @NotNull PaymentMethod paymentMethod,
            @Size(max = 300) String note,
            @Pattern(regexp = "^\\d{1,8}(\\.\\d{1,2})?$") String expectedTotal) {}

    public record Reason(@NotNull @Size(min = 3, max = 200) String reason) {}

    /** Lower case because that is how they are written in the URL. */
    public enum Scope {
        active,
        history
    }

    public static class RestaurantOrdersQuery extends PageQuery {
        public Scope scope = Scope.active;
    }

    public static class AdminOrdersQuery extends PageQuery {
        public OrderStatus status;
        public UUID restaurantId;
        public UUID customerId;
    }

    public record AddOnLine(String name, String price) {}

    public record QuoteLine(
            UUID itemId,
            String name,
            String foodType,
            UUID variantId,
            String variantName,
            List<AddOnLine> addOns,
            int quantity,
            String unitPrice,
            String lineTotal) {}

    public record QuoteRestaurant(UUID id, String name, int prepTimeMinutes) {}

    public record QuoteView(
            QuoteRestaurant restaurant,
            List<QuoteLine> lines,
            String subtotal,
            String deliveryFee,
            String platformFee,
            String tax,
            String total,
            double distanceKm) {
        public static QuoteView of(RestaurantQuote q) {
            return new QuoteView(
                    new QuoteRestaurant(
                            q.restaurant().id(),
                            q.restaurant().name(),
                            q.restaurant().prepTimeMinutes()),
                    q.lines().stream()
                            .map(l -> new QuoteLine(
                                    l.itemId(),
                                    l.name(),
                                    l.foodType(),
                                    l.variantId(),
                                    l.variantName(),
                                    l.addOns().stream()
                                            .map(a -> new AddOnLine(a.name(), a.price()))
                                            .toList(),
                                    l.quantity(),
                                    l.unitPrice(),
                                    l.lineTotal()))
                            .toList(),
                    q.subtotal(),
                    q.deliveryFee(),
                    q.platformFee(),
                    q.tax(),
                    q.total(),
                    q.distanceKm());
        }
    }

    public record ItemView(
            String name,
            String variantName,
            String foodType,
            int quantity,
            String unitPrice,
            List<OrderItem.AddOn> addOns,
            String lineTotal) {}

    public record HistoryView(OrderStatus status, OrderActor actor, String reason, Instant at) {}

    public record OrderDetails(
            UUID id,
            int number,
            UUID restaurantId,
            String restaurantName,
            String restaurantAddress,
            String restaurantPhone,
            double restaurantLatitude,
            double restaurantLongitude,
            String courierName,
            String courierPhone,
            String courierVehicle,
            OrderStatus status,
            String statusReason,
            PaymentMethod paymentMethod,
            List<ItemView> items,
            String subtotal,
            String deliveryFee,
            String platformFee,
            String tax,
            String total,
            String contactName,
            String contactPhone,
            String addressLine,
            String landmark,
            double latitude,
            double longitude,
            double distanceKm,
            String note,
            Instant createdAt,
            List<HistoryView> history,
            List<OrderStatus> nextStatuses) {
        static OrderDetails of(Order o) {
            return new OrderDetails(
                    o.getId(),
                    o.getNumber(),
                    o.getRestaurantId(),
                    o.getRestaurantName(),
                    o.getRestaurantAddress(),
                    o.getRestaurantPhone(),
                    o.getRestaurantLatitude(),
                    o.getRestaurantLongitude(),
                    o.getCourierName(),
                    o.getCourierPhone(),
                    o.getCourierVehicle(),
                    o.getStatus(),
                    o.getStatusReason(),
                    o.getPaymentMethod(),
                    o.getItems().stream()
                            .map(i -> new ItemView(
                                    i.getName(),
                                    i.getVariantName(),
                                    i.getFoodType(),
                                    i.getQuantity(),
                                    Money.format(i.getUnitPrice()),
                                    i.getAddOns(),
                                    Money.format(i.getLineTotal())))
                            .toList(),
                    Money.format(o.getSubtotal()),
                    Money.format(o.getDeliveryFee()),
                    Money.format(o.getPlatformFee()),
                    Money.format(o.getTax()),
                    Money.format(o.getTotal()),
                    o.getContactName(),
                    o.getContactPhone(),
                    o.getAddressLine(),
                    o.getLandmark(),
                    o.getLatitude(),
                    o.getLongitude(),
                    o.getDistanceKm(),
                    o.getNote(),
                    o.getCreatedAt(),
                    o.getHistory().stream()
                            .map(h -> new HistoryView(h.getToStatus(), h.getActorType(), h.getReason(), h.getAt()))
                            .toList(),
                    o.getStatus().next());
        }
    }

    /** For the other services. */
    static OrderView forServices(Order o) {
        return new OrderView(
                o.getId(),
                o.getNumber(),
                o.getCustomerId(),
                o.getRestaurantId(),
                o.getRestaurantName(),
                o.getRestaurantAddress(),
                o.getRestaurantPhone(),
                o.getRestaurantLatitude(),
                o.getRestaurantLongitude(),
                o.getCourierUserId(),
                o.getCourierName(),
                o.getStatus().name(),
                o.getStatusReason(),
                o.getPaymentMethod().name(),
                Money.format(o.getSubtotal()),
                Money.format(o.getDeliveryFee()),
                Money.format(o.getTotal()),
                o.getContactName(),
                o.getContactPhone(),
                o.getAddressLine(),
                o.getLandmark(),
                o.getLatitude(),
                o.getLongitude(),
                o.getDistanceKm(),
                o.getNote(),
                o.getCreatedAt(),
                o.getItems().stream()
                        .map(i -> new OrderView.Item(i.getName(), i.getVariantName(), i.getQuantity()))
                        .toList());
    }
}
