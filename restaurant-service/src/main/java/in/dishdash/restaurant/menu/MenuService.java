package in.dishdash.restaurant.menu;

import in.dishdash.common.error.AppException;
import in.dishdash.common.money.Money;
import in.dishdash.restaurant.menu.MenuDtos.Category;
import in.dishdash.restaurant.menu.MenuDtos.CreateCategory;
import in.dishdash.restaurant.menu.MenuDtos.Item;
import in.dishdash.restaurant.menu.MenuDtos.ItemInput;
import in.dishdash.restaurant.menu.MenuDtos.Menu;
import in.dishdash.restaurant.menu.MenuDtos.UpdateCategory;
import in.dishdash.restaurant.profile.RestaurantRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Owners manage their own menu. The restaurant is derived from who is calling, never from input. */
@Service
@Transactional
public class MenuService {
    private final MenuCategoryRepository categories;
    private final MenuItemRepository items;
    private final RestaurantRepository restaurants;
    private final boolean allowHttpImages;

    public MenuService(
            MenuCategoryRepository categories,
            MenuItemRepository items,
            RestaurantRepository restaurants,
            @Value("${dishdash.menu.storage-provider}") String storageProvider) {
        this.categories = categories;
        this.items = items;
        this.restaurants = restaurants;
        this.allowHttpImages = "dev".equals(storageProvider);
    }

    @Transactional(readOnly = true)
    public Menu mine(UUID ownerUserId) {
        return new Menu(menuOf(restaurantOf(ownerUserId)));
    }

    /**
     * What customers see: active categories that have something in them. Unavailable items stay in the list (flagged), so
     * the app can say "currently unavailable" rather than silently hiding a dish.
     */
    @Transactional(readOnly = true)
    public List<Category> publicMenu(UUID restaurantId) {
        return menuOf(restaurantId).stream()
                .filter(c -> c.isActive() && !c.items().isEmpty())
                .toList();
    }

    private List<Category> menuOf(UUID restaurantId) {
        return categories.findByRestaurantIdOrderBySortOrderAscCreatedAtAscIdAsc(restaurantId).stream()
                .map(Category::of)
                .toList();
    }

    public Category createCategory(UUID ownerUserId, CreateCategory dto) {
        UUID rid = restaurantOf(ownerUserId);
        if (categories.countByRestaurantId(rid) >= MenuRules.CATEGORIES)
            throw AppException.conflict(
                    "LIMIT_REACHED", "A menu can have at most %d categories".formatted(MenuRules.CATEGORIES));
        return Category.of(categories.save(
                new MenuCategory(rid, dto.name().trim(), dto.sortOrder() == null ? 0 : dto.sortOrder())));
    }

    public void updateCategory(UUID ownerUserId, UUID id, UpdateCategory patch) {
        MenuCategory c = categories
                .findByIdAndRestaurantId(id, restaurantOf(ownerUserId))
                .orElseThrow(MenuService::noCategory);
        if (patch.name() != null) c.setName(patch.name().trim());
        if (patch.sortOrder() != null) c.setSortOrder(patch.sortOrder());
        if (patch.isActive() != null) c.setActive(patch.isActive());
    }

    public void deleteCategory(UUID ownerUserId, UUID id) {
        if (categories.delete(id, restaurantOf(ownerUserId)) == 0) throw noCategory();
    }

    public Item createItem(UUID ownerUserId, ItemInput dto) {
        MenuItem item = new MenuItem(restaurantOf(ownerUserId));
        apply(item, dto);
        if (items.countByRestaurantId(item.getRestaurantId()) >= MenuRules.ITEMS)
            throw AppException.conflict(
                    "LIMIT_REACHED", "A menu can have at most %d items".formatted(MenuRules.ITEMS));
        if (!categories.existsByIdAndRestaurantId(dto.categoryId, item.getRestaurantId())) throw noCategory();
        return Item.of(items.save(item));
    }

    public Item updateItem(UUID ownerUserId, UUID id, ItemInput patch) {
        UUID rid = restaurantOf(ownerUserId);
        MenuItem item = items.findByIdAndRestaurantId(id, rid).orElseThrow(MenuService::noItem);
        if (patch.categoryId != null && !categories.existsByIdAndRestaurantId(patch.categoryId, rid)) throw noItem();
        apply(item, patch);
        return Item.of(item);
    }

    public void setAvailability(UUID ownerUserId, UUID id, boolean available) {
        if (items.setAvailable(id, restaurantOf(ownerUserId), available) == 0) throw noItem();
    }

    public void deleteItem(UUID ownerUserId, UUID id) {
        if (items.delete(id, restaurantOf(ownerUserId)) == 0) throw noItem();
    }

    private void apply(MenuItem item, ItemInput in) {
        if (in.imageUrl != null) {
            in.imageUrl.flatMap(url -> MenuRules.imageProblem(url, allowHttpImages)).ifPresent(problem -> {
                throw AppException.badRequest("INVALID_IMAGE_URL", problem);
            });
            item.setImageUrl(in.imageUrl.orElse(null));
        }
        if (in.categoryId != null) item.setCategoryId(in.categoryId);
        if (in.name != null) item.setName(in.name.trim());
        if (in.description != null) item.setDescription(in.description.orElse(null));
        if (in.price != null) item.setPrice(price(in.price, "price", false));
        if (in.foodType != null) item.setFoodType(in.foodType);
        if (in.isAvailable != null) item.setAvailable(in.isAvailable);
        if (in.sortOrder != null) item.setSortOrder(in.sortOrder);
        if (in.variants != null) {
            item.getVariants().clear();
            IntStream.range(0, in.variants.size()).forEach(i -> {
                var v = in.variants.get(i);
                item.getVariants()
                        .add(new MenuVariant(
                                v.name().trim(),
                                price(v.price(), "variant \"" + v.name() + "\" price", false),
                                i));
            });
        }
        if (in.addOns != null) {
            item.getAddOns().clear();
            IntStream.range(0, in.addOns.size()).forEach(i -> {
                var a = in.addOns.get(i);
                item.getAddOns()
                        .add(new MenuAddOn(
                                a.name().trim(),
                                price(a.price(), "add-on \"" + a.name() + "\" price", true),
                                !Boolean.FALSE.equals(a.isAvailable()),
                                i));
            });
        }
    }

    private static BigDecimal price(String input, String field, boolean allowZero) {
        MenuRules.priceProblem(input, allowZero).ifPresent(problem -> {
            throw AppException.badRequest("INVALID_PRICE", field + " " + problem);
        });
        return Money.parse(input).orElseThrow();
    }

    private UUID restaurantOf(UUID ownerUserId) {
        return restaurants
                .findIdByOwner(ownerUserId)
                .orElseThrow(() -> AppException.notFound(
                        "RESTAURANT_NOT_FOUND", "No restaurant is registered for this account"));
    }

    private static AppException noCategory() {
        return AppException.notFound("CATEGORY_NOT_FOUND", "Category not found");
    }

    private static AppException noItem() {
        return AppException.notFound("ITEM_NOT_FOUND", "Item not found");
    }
}
