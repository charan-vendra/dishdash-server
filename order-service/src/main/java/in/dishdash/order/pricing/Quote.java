package in.dishdash.order.pricing;

import java.util.List;
import java.util.UUID;

/** What an order would cost right now. Amounts are two-decimal strings. */
public record Quote(
        List<Line> lines,
        String subtotal,
        String deliveryFee,
        String platformFee,
        String tax,
        String total,
        double distanceKm) {
    /** {@code unitPrice}: ONE unit including the chosen add-ons. */
    public record Line(
            UUID itemId,
            String name,
            String foodType,
            UUID variantId,
            String variantName,
            List<AddOn> addOns,
            int quantity,
            String unitPrice,
            String lineTotal) {}

    public record AddOn(UUID id, String name, String price) {}

    /** What the customer put in the cart: ids and quantities, never prices. */
    public record Wanted(UUID itemId, UUID variantId, List<UUID> addOnIds, int quantity) {}
}
