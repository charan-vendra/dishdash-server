package in.dishdash.restaurant.profile;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** A closed list keeps the filters clean. The label is what is stored and sent. */
@RequiredArgsConstructor
public enum Cuisine {
    BIRYANI("Biryani"),
    ANDHRA_MEALS("Andhra Meals"),
    TIFFINS("Tiffins"),
    PULIHORA_AND_RICE("Pulihora & Rice"),
    SEAFOOD("Seafood"),
    ULAVACHARU("Ulavacharu"),
    MANDI("Mandi"),
    INDO_CHINESE("Indo-Chinese"),
    BAKERY_AND_SWEETS("Bakery & Sweets"),
    CHAAT("Chaat"),
    CAFES("Cafés"),
    NORTH_INDIAN("North Indian"),
    SOUTH_INDIAN("South Indian"),
    FAST_FOOD("Fast Food"),
    DESSERTS("Desserts"),
    BEVERAGES("Beverages");

    @Getter
    @JsonValue
    private final String label;
}
