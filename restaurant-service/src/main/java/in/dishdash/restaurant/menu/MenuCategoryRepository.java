package in.dishdash.restaurant.menu;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * Every query names the restaurant, so nobody can read or change another restaurant's menu by guessing an id: "not yours"
 * is simply "not found".
 */
public interface MenuCategoryRepository extends JpaRepository<MenuCategory, UUID> {
    List<MenuCategory> findByRestaurantIdOrderBySortOrderAscCreatedAtAscIdAsc(UUID restaurantId);

    Optional<MenuCategory> findByIdAndRestaurantId(UUID id, UUID restaurantId);

    boolean existsByIdAndRestaurantId(UUID id, UUID restaurantId);

    long countByRestaurantId(UUID restaurantId);

    /** The database removes the items with it. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from MenuCategory c where c.id = :id and c.restaurantId = :restaurantId")
    int delete(UUID id, UUID restaurantId);
}
