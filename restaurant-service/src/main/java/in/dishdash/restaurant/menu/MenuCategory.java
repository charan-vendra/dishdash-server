package in.dishdash.restaurant.menu;

import in.dishdash.common.jpa.BaseEntity;
import in.dishdash.common.time.Times;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.DynamicUpdate;

@Entity
@DynamicUpdate
@Table(schema = "catalog", name = "menu_categories")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MenuCategory extends BaseEntity {
    @Setter(AccessLevel.NONE)
    private UUID restaurantId;

    private String name;
    private int sortOrder;

    @Column(name = "is_active")
    private boolean active = true;

    @Setter(AccessLevel.NONE)
    private Instant createdAt = Times.now();

    /** For reading only: an item is moved by changing its own category id. */
    @Setter(AccessLevel.NONE)
    @OneToMany
    @JoinColumn(name = "category_id", insertable = false, updatable = false)
    @OrderBy("sortOrder, createdAt, id")
    private List<MenuItem> items = new ArrayList<>();

    public MenuCategory(UUID restaurantId, String name, int sortOrder) {
        this.restaurantId = restaurantId;
        this.name = name;
        this.sortOrder = sortOrder;
    }
}
