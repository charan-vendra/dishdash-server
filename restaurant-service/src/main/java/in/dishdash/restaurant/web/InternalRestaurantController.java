package in.dishdash.restaurant.web;

import in.dishdash.common.clients.RestaurantClient.AddOn;
import in.dishdash.common.clients.RestaurantClient.ForOrder;
import in.dishdash.common.clients.RestaurantClient.MenuItem;
import in.dishdash.common.clients.RestaurantClient.Ref;
import in.dishdash.common.clients.RestaurantClient.Variant;
import in.dishdash.restaurant.discovery.DiscoveryService;
import in.dishdash.restaurant.menu.MenuService;
import in.dishdash.restaurant.profile.Restaurant;
import in.dishdash.restaurant.profile.RestaurantService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** For the other services: see RestaurantClient. */
@RestController
@RequestMapping("/internal/restaurants")
@RequiredArgsConstructor
public class InternalRestaurantController {
    private final RestaurantService restaurants;
    private final DiscoveryService discovery;
    private final MenuService menus;

    @GetMapping("/{id}/for-order")
    ForOrder forOrder(@PathVariable UUID id) {
        Restaurant r = discovery.active(id);
        return new ForOrder(
                r.getId(),
                r.getName(),
                r.isOpen(),
                r.getPrepTimeMinutes(),
                r.getPhone(),
                r.fullAddress(),
                r.getLatitude(),
                r.getLongitude(),
                menus.publicMenu(id).stream()
                        .flatMap(c -> c.items().stream())
                        .map(i -> new MenuItem(
                                i.id(),
                                i.name(),
                                i.price(),
                                i.foodType().name(),
                                i.isAvailable(),
                                i.variants().stream()
                                        .map(v -> new Variant(v.id(), v.name(), v.price()))
                                        .toList(),
                                i.addOns().stream()
                                        .map(a -> new AddOn(a.id(), a.name(), a.price(), a.isAvailable()))
                                        .toList()))
                        .toList());
    }

    @GetMapping("/{id}/ref")
    Ref byId(@PathVariable UUID id) {
        return restaurants.ref(id);
    }

    @GetMapping("/owned-by/{ownerUserId}")
    Ref ownedBy(@PathVariable UUID ownerUserId) {
        return restaurants.ownedBy(ownerUserId);
    }
}
