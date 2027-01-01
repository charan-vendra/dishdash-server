package in.dishdash.restaurant.menu;

import in.dishdash.common.jpa.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(schema = "catalog", name = "menu_add_ons")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class MenuAddOn extends BaseEntity {
    private String name;
    private BigDecimal price;

    @Column(name = "is_available")
    private boolean available;

    private int sortOrder;
}
