package in.dishdash.common.clients;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** An order as other services see it. Amounts are two-decimal strings. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderView(
        UUID id,
        int number,
        UUID customerId,
        UUID restaurantId,
        String restaurantName,
        String restaurantAddress,
        String restaurantPhone,
        double restaurantLatitude,
        double restaurantLongitude,
        UUID courierUserId,
        String courierName,
        String status,
        String statusReason,
        String paymentMethod,
        String subtotal,
        String deliveryFee,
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
        List<Item> items) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Item(String name, String variantName, int quantity) {}
}
