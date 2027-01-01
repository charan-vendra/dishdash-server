package in.dishdash.order.pricing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import in.dishdash.common.clients.RestaurantClient.AddOn;
import in.dishdash.common.clients.RestaurantClient.MenuItem;
import in.dishdash.common.clients.RestaurantClient.Variant;
import in.dishdash.common.error.AppException;
import in.dishdash.order.pricing.Quote.Wanted;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PriceCalculatorTest {
    static final UUID BIRYANI = UUID.randomUUID(), HALF = UUID.randomUUID(), FULL = UUID.randomUUID();
    static final UUID RAITA = UUID.randomUUID(), EGG = UUID.randomUUID();
    static final UUID IDLI = UUID.randomUUID(), SOLD = UUID.randomUUID();

    static final List<MenuItem> MENU = List.of(
            new MenuItem(BIRYANI, "Biryani", "199.00", "NON_VEG", true,
                    List.of(new Variant(HALF, "Half", "120.00"), new Variant(FULL, "Full", "199.00")),
                    List.of(new AddOn(RAITA, "Raita", "20.00", true), new AddOn(EGG, "Egg", "15.00", false))),
            new MenuItem(IDLI, "Idli", "40.00", "VEG", true, List.of(), List.of()),
            new MenuItem(SOLD, "Vada", "30.00", "VEG", false, List.of(), List.of()));

    private static Wanted one(UUID item) {
        return new Wanted(item, null, null, 1);
    }

    private static void refused(String code, double km, Wanted... wanted) {
        AppException e = catchThrowableOfType(
                AppException.class, () -> PriceCalculator.quote(MENU, List.of(wanted), km));
        assertThat(e.code()).isEqualTo(code);
    }

    @Test
    void variantPlusAddOnsTimesQuantityWithFeesAndTax() {
        Quote q = PriceCalculator.quote(MENU, List.of(new Wanted(BIRYANI, HALF, List.of(RAITA), 2), one(IDLI)), 2);
        assertThat(q.lines().getFirst().unitPrice()).isEqualTo("140.00");
        assertThat(q.lines().getFirst().lineTotal()).isEqualTo("280.00");
        assertThat(List.of(q.subtotal(), q.deliveryFee(), q.platformFee(), q.tax(), q.total()))
                .containsExactly("320.00", "25.00", "5.00", "16.00", "366.00");
    }

    @Test
    void partOfAnExtraKilometreCountsAsAWholeOne() {
        assertThat(PriceCalculator.deliveryFee(3)).hasToString("25.00");
        assertThat(PriceCalculator.deliveryFee(3.1)).hasToString("33.00");
        assertThat(PriceCalculator.deliveryFee(6)).hasToString("49.00");
    }

    @Test
    void taxIsRoundedHalfUp() {
        MenuItem i = new MenuItem(IDLI, "Idli", "33.30", "VEG", true, List.of(), List.of());
        assertThat(PriceCalculator.quote(List.of(i), List.of(one(IDLI)), 1).tax()).isEqualTo("1.67"); // 1.665
    }

    @Test
    void theSameAddOnTwiceIsChargedOnce() {
        Quote.Line l = PriceCalculator.quote(MENU, List.of(new Wanted(BIRYANI, FULL, List.of(RAITA, RAITA), 1)), 1)
                .lines()
                .getFirst();
        assertThat(l.addOns()).hasSize(1);
        assertThat(l.unitPrice()).isEqualTo("219.00");
    }

    @Test
    void refusesWhatCannotBeOrdered() {
        refused("EMPTY_CART", 1);
        refused("ITEM_UNAVAILABLE", 1, one(UUID.randomUUID()));
        refused("ITEM_UNAVAILABLE", 1, one(SOLD));
        refused("INVALID_SELECTION", 1, one(BIRYANI));
        refused("INVALID_SELECTION", 1, new Wanted(IDLI, HALF, null, 1));
        refused("ITEM_UNAVAILABLE", 1, new Wanted(BIRYANI, HALF, List.of(EGG), 1));
        refused("INVALID_SELECTION", 1, new Wanted(BIRYANI, HALF, List.of(UUID.randomUUID()), 1));
        refused("INVALID_SELECTION", 1, new Wanted(IDLI, null, null, 0));
        refused("INVALID_SELECTION", 1, new Wanted(IDLI, null, null, 21));
        refused("INVALID_SELECTION", 1, Collections.nCopies(31, one(IDLI)).toArray(Wanted[]::new));
        refused("OUT_OF_SERVICE_AREA", 12.1, one(IDLI));
        assertThat(PriceCalculator.quote(MENU, List.of(one(IDLI)), 12)).isNotNull();
    }
}
