package in.dishdash.restaurant.discovery;

import in.dishdash.common.error.AppException;
import in.dishdash.common.geo.Geo;
import in.dishdash.common.paging.Page;
import in.dishdash.restaurant.menu.MenuDtos.Category;
import in.dishdash.restaurant.menu.MenuService;
import in.dishdash.restaurant.profile.Restaurant;
import in.dishdash.restaurant.profile.RestaurantRepository;
import in.dishdash.restaurant.profile.RestaurantRepository.Filter;
import in.dishdash.restaurant.profile.RestaurantStatus;
import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What customers browse. Only approved restaurants exist here: a pending or suspended one is a plain 404. */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class DiscoveryService {
    /** Sorting by distance happens in memory, over at most this many matches. */
    private static final int MOST = 500;

    private final RestaurantRepository restaurants;
    private final MenuService menus;

    /** {@code distanceKm}: straight line from the customer, when the app said where that is. */
    public record RestaurantCard(
            UUID id,
            String name,
            List<String> cuisines,
            String area,
            String city,
            boolean isPureVeg,
            boolean isOpen,
            int prepTimeMinutes,
            Double distanceKm) {
        static RestaurantCard of(Restaurant r, Double lat, Double lng) {
            return new RestaurantCard(
                    r.getId(),
                    r.getName(),
                    r.getCuisines(),
                    r.getArea(),
                    r.getCity(),
                    r.isPureVeg(),
                    r.isOpen(),
                    r.getPrepTimeMinutes(),
                    lat == null || lng == null
                            ? null
                            : Geo.round1(Geo.haversineKm(lat, lng, r.getLatitude(), r.getLongitude())));
        }

        double distanceOrZero() {
            return distanceKm == null ? 0 : distanceKm;
        }
    }

    public record RestaurantDetail(
            UUID id,
            String name,
            List<String> cuisines,
            String area,
            String city,
            boolean isPureVeg,
            boolean isOpen,
            int prepTimeMinutes,
            Double distanceKm,
            String description,
            String addressLine,
            String landmark,
            String pincode,
            List<Category> menu) {}

    /** Open ones first, then the nearest, then by name. */
    public Page<RestaurantCard> list(DiscoveryQuery q) {
        Collator byName = Collator.getInstance(Locale.ENGLISH);
        List<RestaurantCard> cards = restaurants
                .findAll(
                        RestaurantRepository.matching(new Filter(
                                RestaurantStatus.ACTIVE, q.q, q.cuisine, Boolean.TRUE.equals(q.veg))),
                        PageRequest.of(0, MOST, Sort.by(Sort.Direction.DESC, "createdAt")))
                .stream()
                .map(r -> RestaurantCard.of(r, q.lat, q.lng))
                .sorted(Comparator.comparing(RestaurantCard::isOpen, Comparator.reverseOrder())
                        .thenComparingDouble(RestaurantCard::distanceOrZero)
                        .thenComparing(RestaurantCard::name, byName))
                .toList();
        List<RestaurantCard> page = cards.stream()
                .skip((long) (q.page - 1) * q.pageSize)
                .limit(q.pageSize)
                .toList();
        return new Page<>(page, q.page, q.pageSize, cards.size());
    }

    public RestaurantDetail detail(UUID id, Double lat, Double lng) {
        Restaurant r = active(id);
        RestaurantCard c = RestaurantCard.of(r, lat, lng);
        return new RestaurantDetail(
                c.id,
                c.name,
                c.cuisines,
                c.area,
                c.city,
                c.isPureVeg,
                c.isOpen,
                c.prepTimeMinutes,
                c.distanceKm,
                r.getDescription(),
                r.getAddressLine(),
                r.getLandmark(),
                r.getPincode(),
                menus.publicMenu(id));
    }

    public Restaurant active(UUID id) {
        return restaurants
                .findById(id)
                .filter(r -> r.getStatus() == RestaurantStatus.ACTIVE)
                .orElseThrow(() -> AppException.notFound("RESTAURANT_NOT_FOUND", "Restaurant not found"));
    }
}
