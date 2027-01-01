package in.dishdash.restaurant.menu;

import in.dishdash.common.jpa.BaseEntity;
import in.dishdash.common.time.Times;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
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
@Table(schema = "catalog", name = "menu_items")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MenuItem extends BaseEntity {
    @Setter(AccessLevel.NONE)
    private UUID restaurantId;

    @Column(name = "category_id")
    private UUID categoryId;
    private String name;
    private String description;
    private BigDecimal price;

    @Setter(AccessLevel.NONE)
    private String currency = "INR";

    @Enumerated(EnumType.STRING)
    private FoodType foodType;

    @Column(name = "is_available")
    private boolean available = true;

    private String imageUrl;
    private int sortOrder;

    @Setter(AccessLevel.NONE)
    private Instant createdAt = Times.now();

    @Setter(AccessLevel.NONE)
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "item_id", nullable = false, updatable = false)
    @OrderBy("sortOrder")
    private List<MenuVariant> variants = new ArrayList<>();

    @Setter(AccessLevel.NONE)
    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "item_id", nullable = false, updatable = false)
    @OrderBy("sortOrder")
    private List<MenuAddOn> addOns = new ArrayList<>();

    public MenuItem(UUID restaurantId) {
        this.restaurantId = restaurantId;
    }
}
