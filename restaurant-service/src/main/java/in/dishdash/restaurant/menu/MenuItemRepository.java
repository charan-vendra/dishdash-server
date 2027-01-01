package in.dishdash.restaurant.menu;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Scoped by restaurant like {@link MenuCategoryRepository}. */
public interface MenuItemRepository extends JpaRepository<MenuItem, UUID> {
    Optional<MenuItem> findByIdAndRestaurantId(UUID id, UUID restaurantId);

    long countByRestaurantId(UUID restaurantId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update MenuItem i set i.available = :available where i.id = :id and i.restaurantId = :restaurantId")
    int setAvailable(UUID id, UUID restaurantId, boolean available);

    /** The database removes its variants and add-ons with it. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from MenuItem i where i.id = :id and i.restaurantId = :restaurantId")
    int delete(UUID id, UUID restaurantId);
}
