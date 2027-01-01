package in.dishdash.order.pricing;

import in.dishdash.common.clients.RestaurantClient;
import in.dishdash.common.clients.RestaurantClient.ForOrder;
import in.dishdash.common.error.AppException;
import in.dishdash.common.geo.Geo;
import in.dishdash.order.pricing.Quote.Line;
import in.dishdash.order.pricing.Quote.Wanted;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Prices a cart with the restaurant's menu of this moment. */
@Service
@RequiredArgsConstructor
public class PricingService {
    private final RestaurantClient restaurants;

    public record Restaurant(
            UUID id,
            String name,
            int prepTimeMinutes,
            String phone,
            String address,
            double latitude,
            double longitude) {}

    /** A {@link Quote} and the restaurant it is for. */
    public record RestaurantQuote(
            List<Line> lines,
            String subtotal,
            String deliveryFee,
            String platformFee,
            String tax,
            String total,
            double distanceKm,
            Restaurant restaurant) {}

    public RestaurantQuote quote(UUID restaurantId, List<Wanted> lines, double latitude, double longitude) {
        // 404 for anything that is not an approved restaurant: pending and suspended ones are not revealed.
        ForOrder r = restaurants.forOrder(restaurantId);
        if (!r.isOpen())
            throw AppException.conflict("RESTAURANT_CLOSED", r.name() + " is not taking orders right now");
        Quote q = PriceCalculator.quote(
                r.items(), lines, Geo.haversineKm(latitude, longitude, r.latitude(), r.longitude()));
        return new RestaurantQuote(
                q.lines(),
                q.subtotal(),
                q.deliveryFee(),
                q.platformFee(),
                q.tax(),
                q.total(),
                q.distanceKm(),
                new Restaurant(
                        r.id(), r.name(), r.prepTimeMinutes(), r.phone(), r.address(), r.latitude(), r.longitude()));
    }
}
