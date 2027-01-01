package in.dishdash.order.order;

import in.dishdash.common.jpa.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** What was ordered, at the price it had then. */
@Entity
@Table(schema = "orders", name = "order_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class OrderItem extends BaseEntity {
    public record AddOn(String name, String price) {}

    private UUID menuItemId;
    private String name;
    private String variantName;
    private String foodType;
    private int quantity;
    private BigDecimal unitPrice;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<AddOn> addOns;

    private BigDecimal lineTotal;
}
