package in.dishdash.order.pricing;

import static in.dishdash.common.audit.AuditEntry.fields;

import in.dishdash.common.clients.RestaurantClient.AddOn;
import in.dishdash.common.clients.RestaurantClient.MenuItem;
import in.dishdash.common.clients.RestaurantClient.Variant;
import in.dishdash.common.error.AppException;
import in.dishdash.common.geo.Geo;
import in.dishdash.common.money.Money;
import in.dishdash.order.pricing.Quote.Line;
import in.dishdash.order.pricing.Quote.Wanted;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The ONE place order money is computed. Prices always come from the current menu, never from the client.
 *
 * <p>The commercial numbers are placeholders (decision D-30), NOT business-approved: the owner should confirm the delivery
 * fee, platform fee and GST treatment before launch.
 */
public final class PriceCalculator {
    public static final BigDecimal BASE_DELIVERY_FEE = new BigDecimal("25.00");
    public static final int INCLUDED_KM = 3;
    public static final BigDecimal PER_EXTRA_KM = new BigDecimal("8.00");
    public static final BigDecimal PLATFORM_FEE = new BigDecimal("5.00");
    /** GST on food, applied to the item subtotal. */
    public static final String TAX_RATE = "0.05";
    public static final int MAX_DELIVERY_KM = 12;
    public static final int MAX_QUANTITY = 20;
    public static final int MAX_LINES = 30;

    private PriceCalculator() {}

    public static BigDecimal deliveryFee(double distanceKm) {
        int extraKm = (int) Math.max(0, Math.ceil(distanceKm - INCLUDED_KM));
        return BASE_DELIVERY_FEE.add(Money.times(PER_EXTRA_KM, extraKm));
    }

    /** Refuses anything the customer must fix or cannot order, with a stable code the app can translate. */
    public static Quote quote(List<MenuItem> menu, List<Wanted> wanted, double distanceKm) {
        if (wanted.isEmpty()) throw AppException.badRequest("EMPTY_CART", "Add at least one item");
        if (wanted.size() > MAX_LINES) throw invalid("Too many different items", null);
        if (distanceKm > MAX_DELIVERY_KM)
            throw AppException.badRequest(
                    "OUT_OF_SERVICE_AREA",
                    "We deliver up to %d km from this restaurant".formatted(MAX_DELIVERY_KM),
                    fields("maxKm", MAX_DELIVERY_KM, "distanceKm", distanceKm));

        Map<UUID, MenuItem> byId = menu.stream().collect(Collectors.toMap(MenuItem::id, Function.identity()));
        BigDecimal subtotal = Money.ZERO;
        List<Line> lines = new ArrayList<>();
        for (Wanted w : wanted) {
            Line line = line(byId.get(w.itemId()), w);
            lines.add(line);
            subtotal = subtotal.add(new BigDecimal(line.lineTotal()));
        }
        BigDecimal delivery = deliveryFee(distanceKm);
        BigDecimal tax = Money.times(subtotal, TAX_RATE);
        return new Quote(
                List.copyOf(lines),
                Money.format(subtotal),
                Money.format(delivery),
                Money.format(PLATFORM_FEE),
                Money.format(tax),
                Money.format(subtotal.add(delivery).add(PLATFORM_FEE).add(tax)),
                Geo.round1(distanceKm));
    }

    private static Line line(MenuItem item, Wanted w) {
        if (item == null) throw unavailable("An item is no longer on the menu", fields("itemId", w.itemId()));
        Map<String, Object> about = fields("itemId", item.id());
        if (!item.isAvailable()) throw unavailable(item.name() + " is currently unavailable", about);
        if (w.quantity() < 1 || w.quantity() > MAX_QUANTITY)
            throw invalid("Quantity must be 1 to " + MAX_QUANTITY, about);

        Variant variant = null;
        if (!item.variants().isEmpty())
            variant = item.variants().stream()
                    .filter(v -> v.id().equals(w.variantId()))
                    .findFirst()
                    .orElseThrow(() -> invalid("Choose a size for " + item.name(), about));
        else if (w.variantId() != null) throw invalid(item.name() + " has no sizes", about);

        BigDecimal unit = new BigDecimal(variant == null ? item.price() : variant.price());
        List<Quote.AddOn> addOns = new ArrayList<>();
        // The same add-on twice is charged once.
        for (UUID id : new LinkedHashSet<>(w.addOnIds() == null ? List.of() : w.addOnIds())) {
            Map<String, Object> which = fields("itemId", item.id(), "addOnId", id);
            AddOn a = item.addOns().stream()
                    .filter(x -> x.id().equals(id))
                    .findFirst()
                    .orElseThrow(() -> invalid("Unknown add-on for " + item.name(), which));
            if (!a.isAvailable()) throw unavailable(a.name() + " is currently unavailable", which);
            unit = unit.add(new BigDecimal(a.price()));
            addOns.add(new Quote.AddOn(a.id(), a.name(), a.price()));
        }
        return new Line(
                item.id(),
                item.name(),
                item.foodType(),
                variant == null ? null : variant.id(),
                variant == null ? null : variant.name(),
                List.copyOf(addOns),
                w.quantity(),
                Money.format(unit),
                Money.format(Money.times(unit, w.quantity())));
    }

    private static AppException invalid(String message, Object details) {
        return AppException.badRequest("INVALID_SELECTION", message, details);
    }

    private static AppException unavailable(String message, Object details) {
        return AppException.conflict("ITEM_UNAVAILABLE", message, details);
    }
}
