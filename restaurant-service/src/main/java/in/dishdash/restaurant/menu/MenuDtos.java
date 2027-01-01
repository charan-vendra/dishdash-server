package in.dishdash.restaurant.menu;

import in.dishdash.common.money.Money;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** What the menu endpoints accept and return. Prices are decimal strings ("249.50"), never floating point. */
public final class MenuDtos {
    private static final String PRICE = "^\\d{1,6}(\\.\\d{1,2})?$";

    private MenuDtos() {}

    /** Validation group: required when creating, optional when editing. */
    public interface Creating {}

    public record CreateCategory(@NotNull @Size(min = 1, max = 60) String name, @Min(0) @Max(1000) Integer sortOrder) {}

    public record UpdateCategory(
            @Size(min = 1, max = 60) String name, @Min(0) @Max(1000) Integer sortOrder, Boolean isActive) {}

    public record VariantInput(
            @NotNull @Size(min = 1, max = 40) String name, @NotNull @Pattern(regexp = PRICE) String price) {}

    public record AddOnInput(
            @NotNull @Size(min = 1, max = 40) String name,
            @NotNull @Pattern(regexp = PRICE) String price,
            Boolean isAvailable) {}

    /**
     * An absent field stays as it is; an explicit null clears the description or photo. When present, {@code variants} and
     * {@code addOns} REPLACE the whole set.
     */
    public static class ItemInput {
        @NotNull(groups = Creating.class)
        public UUID categoryId;

        @NotNull(groups = Creating.class)
        @Size(min = 1, max = 80)
        public String name;

        public Optional<@Size(max = 300) String> description;

        @NotNull(groups = Creating.class)
        @Pattern(regexp = PRICE)
        public String price;

        @NotNull(groups = Creating.class)
        public FoodType foodType;

        public Boolean isAvailable;

        /** Normally the url returned by POST /uploads/{id}/complete. */
        public Optional<
                        @Size(max = 500)
                        @Pattern(regexp = "^https?://[^\\s/]+(/\\S*)?$", message = "must be a URL address") String>
                imageUrl;

        @Min(0)
        @Max(1000)
        public Integer sortOrder;

        @Size(max = 10)
        public List<@NotNull @Valid VariantInput> variants;

        @Size(max = 20)
        public List<@NotNull @Valid AddOnInput> addOns;
    }

    public record SetAvailability(@NotNull Boolean isAvailable) {}

    public record Variant(UUID id, String name, String price) {}

    public record AddOn(UUID id, String name, String price, boolean isAvailable) {}

    public record Item(
            UUID id,
            UUID categoryId,
            String name,
            String description,
            String price,
            String currency,
            FoodType foodType,
            boolean isAvailable,
            String imageUrl,
            int sortOrder,
            List<Variant> variants,
            List<AddOn> addOns) {
        static Item of(MenuItem i) {
            return new Item(
                    i.getId(),
                    i.getCategoryId(),
                    i.getName(),
                    i.getDescription(),
                    Money.format(i.getPrice()),
                    i.getCurrency(),
                    i.getFoodType(),
                    i.isAvailable(),
                    i.getImageUrl(),
                    i.getSortOrder(),
                    i.getVariants().stream()
                            .map(v -> new Variant(v.getId(), v.getName(), Money.format(v.getPrice())))
                            .toList(),
                    i.getAddOns().stream()
                            .map(a -> new AddOn(a.getId(), a.getName(), Money.format(a.getPrice()), a.isAvailable()))
                            .toList());
        }
    }

    public record Category(UUID id, String name, int sortOrder, boolean isActive, List<Item> items) {
        static Category of(MenuCategory c) {
            return new Category(
                    c.getId(),
                    c.getName(),
                    c.getSortOrder(),
                    c.isActive(),
                    c.getItems().stream().map(Item::of).toList());
        }
    }

    public record Menu(List<Category> categories) {}
}
