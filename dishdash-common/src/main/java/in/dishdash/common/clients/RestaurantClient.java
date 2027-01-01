package in.dishdash.common.clients;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.UUID;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "restaurant-service", contextId = "restaurants")
public interface RestaurantClient {
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Ref(UUID restaurantId, UUID ownerUserId) {}

    /** An approved restaurant with its whole current menu: everything needed to price an order. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ForOrder(
            UUID id,
            String name,
            boolean isOpen,
            int prepTimeMinutes,
            String phone,
            String address,
            double latitude,
            double longitude,
            List<MenuItem> items) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record MenuItem(
            UUID id,
            String name,
            String price,
            String foodType,
            boolean isAvailable,
            List<Variant> variants,
            List<AddOn> addOns) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Variant(UUID id, String name, String price) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record AddOn(UUID id, String name, String price, boolean isAvailable) {}

    /** 404 for anything that is not an approved restaurant. */
    @GetMapping("/internal/restaurants/{id}/for-order")
    ForOrder forOrder(@PathVariable("id") UUID id);

    @GetMapping("/internal/restaurants/{id}/ref")
    Ref byId(@PathVariable("id") UUID id);

    /** 404 RESTAURANT_NOT_FOUND when this account owns none. */
    @GetMapping("/internal/restaurants/owned-by/{ownerUserId}")
    Ref ownedBy(@PathVariable("ownerUserId") UUID ownerUserId);
}
