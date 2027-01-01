package in.dishdash.restaurant.menu;

import in.dishdash.common.jpa.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A size ("Half", "Full") with its own absolute price. */
@Entity
@Table(schema = "catalog", name = "menu_item_variants")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class MenuVariant extends BaseEntity {
    private String name;
    private BigDecimal price;
    private int sortOrder;
}
