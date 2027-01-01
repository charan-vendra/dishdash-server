package in.dishdash.restaurant.web;

import in.dishdash.common.auth.UserType;
import in.dishdash.common.auth.UserTypes;
import in.dishdash.common.paging.Page;
import in.dishdash.common.web.QueryParams;
import in.dishdash.restaurant.discovery.DiscoveryQuery;
import in.dishdash.restaurant.discovery.DiscoveryService;
import in.dishdash.restaurant.discovery.DiscoveryService.RestaurantCard;
import in.dishdash.restaurant.discovery.DiscoveryService.RestaurantDetail;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@UserTypes(UserType.CUSTOMER)
@RequestMapping("/api/v1/discovery/restaurants")
@RequiredArgsConstructor
public class DiscoveryController {
    private final DiscoveryService discovery;

    @GetMapping
    Page<RestaurantCard> list(@QueryParams DiscoveryQuery q) {
        return discovery.list(q);
    }

    @GetMapping("/{id}")
    RestaurantDetail detail(@PathVariable UUID id, @QueryParams DiscoveryQuery.Location at) {
        return discovery.detail(id, at.lat, at.lng);
    }
}
