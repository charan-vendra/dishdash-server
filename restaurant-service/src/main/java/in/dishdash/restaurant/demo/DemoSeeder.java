package in.dishdash.restaurant.demo;

import in.dishdash.common.config.DishDashProperties;
import in.dishdash.common.demo.DemoOwners;
import in.dishdash.common.time.Times;
import in.dishdash.restaurant.menu.FoodType;
import in.dishdash.restaurant.menu.MenuCategory;
import in.dishdash.restaurant.menu.MenuCategoryRepository;
import in.dishdash.restaurant.menu.MenuItem;
import in.dishdash.restaurant.menu.MenuItemRepository;
import in.dishdash.restaurant.menu.MenuVariant;
import in.dishdash.restaurant.profile.OpeningHours;
import in.dishdash.restaurant.profile.Restaurant;
import in.dishdash.restaurant.profile.RestaurantRepository;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * LOCAL AND STAGING DEMO DATA (DEMO_SEED=true): four approved Andhra Pradesh restaurants with menus. The photos are random
 * placeholders from picsum.photos, not food: replace them with real photography. Repeating it changes nothing.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty("dishdash.demo-seed")
public class DemoSeeder implements ApplicationRunner {
    record Demo(
            String phone,
            String name,
            String area,
            String city,
            double latitude,
            double longitude,
            String landmark,
            String pincode,
            List<String> cuisines,
            boolean pureVeg,
            int prepTimeMinutes,
            boolean open,
            List<Section> menu) {}

    record Section(String name, List<Dish> items) {}

    record Dish(String name, String price, FoodType foodType, String description, List<Size> variants) {}

    record Size(String name, String price) {}

    private final RestaurantRepository restaurants;
    private final MenuCategoryRepository categories;
    private final MenuItemRepository items;
    private final DishDashProperties app;
    private final JsonMapper json;
    private final JdbcClient db;

    @Override
    @Transactional
    public void run(ApplicationArguments args) throws IOException {
        DemoOwners.refuseInProduction(app);
        db.sql("SELECT pg_advisory_xact_lock(hashtext('demo-seed'))").query().singleRow(); // replicas may start together
        List<Demo> all;
        try (var in = new ClassPathResource("demo-restaurants.json").getInputStream()) {
            all = json.readValue(in, new TypeReference<>() {});
        }
        for (Demo d : all) {
            UUID owner = DemoOwners.ALL.stream()
                    .filter(o -> o.phone().equals(d.phone))
                    .findFirst()
                    .orElseThrow()
                    .id();
            if (restaurants.findIdByOwner(owner).isEmpty()) create(owner, d);
        }
    }

    private void create(UUID owner, Demo d) {
        Restaurant r = new Restaurant(owner);
        r.setName(d.name);
        r.setPhone(d.phone);
        r.setAddressLine(d.landmark + ", " + d.area);
        r.setLandmark(d.landmark);
        r.setArea(d.area);
        r.setCity(d.city);
        r.setPincode(d.pincode);
        r.setLatitude(d.latitude);
        r.setLongitude(d.longitude);
        r.setCuisines(d.cuisines);
        r.setPureVeg(d.pureVeg);
        r.setPrepTimeMinutes(d.prepTimeMinutes);
        r.setHours(IntStream.range(0, 7)
                .mapToObj(day -> new OpeningHours(day, "10:00", "22:30", false))
                .toList());
        r.setReviewedAt(Times.now());
        r.approved(d.open);
        restaurants.save(r);
        for (int c = 0; c < d.menu.size(); c++) {
            Section s = d.menu.get(c);
            MenuCategory category = categories.save(new MenuCategory(r.getId(), s.name, c));
            for (int i = 0; i < s.items.size(); i++) items.save(item(category, s.items.get(i), i));
        }
        log.info("Created demo restaurant {} ({})", d.name, d.city);
    }

    private static MenuItem item(MenuCategory category, Dish dish, int order) {
        MenuItem m = new MenuItem(category.getRestaurantId());
        m.setCategoryId(category.getId());
        m.setName(dish.name);
        m.setDescription(dish.description);
        m.setPrice(new BigDecimal(dish.price));
        m.setFoodType(dish.foodType);
        m.setImageUrl("https://picsum.photos/seed/%s/400/300"
                .formatted(dish.name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-")));
        m.setSortOrder(order);
        for (int v = 0; v < dish.variants.size(); v++)
            m.getVariants()
                    .add(new MenuVariant(
                            dish.variants.get(v).name, new BigDecimal(dish.variants.get(v).price), v));
        return m;
    }
}
