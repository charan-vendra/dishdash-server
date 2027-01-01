package in.dishdash.order.order;

import in.dishdash.common.jpa.BaseEntity;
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
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Generated;

/**
 * Written once, when placed. Afterwards status and courier change only through the conditional updates of
 * {@link OrderRepository}, which is why there are no setters. (The entity is called FoodOrder because ORDER is a JPQL word.)
 */
@Entity(name = "FoodOrder")
@Table(schema = "orders", name = "orders")
@Getter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order extends BaseEntity {
    public enum PaymentMethod {
        COD,
        ONLINE
    }

    /** Short number shown to people; the database counts. */
    @Generated
    @Column(insertable = false, updatable = false)
    private Integer number;

    private UUID customerId;
    private UUID restaurantId;
    private String restaurantName;
    private String restaurantAddress;
    private String restaurantPhone;
    private double restaurantLatitude;
    private double restaurantLongitude;
    private UUID courierUserId;
    private String courierName;
    private String courierPhone;
    private String courierVehicle;
    private Instant courierAssignedAt;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    private String statusReason;

    @Enumerated(EnumType.STRING)
    private PaymentMethod paymentMethod;

    private BigDecimal subtotal;
    private BigDecimal deliveryFee;
    private BigDecimal platformFee;
    private BigDecimal tax;
    private BigDecimal total;
    private String contactName;
    private String contactPhone;
    private String addressLine;
    private String landmark;

    @Column(name = "address_latitude")
    private double latitude;

    @Column(name = "address_longitude")
    private double longitude;

    private double distanceKm;
    private String note;

    /** Counts the changes. */
    @Builder.Default
    private int version = 1;

    private Instant createdAt;

    /** When the order last changed. The database keeps it. */
    @Column(insertable = false, updatable = false)
    private Instant updatedAt;

    @Builder.Default
    @OneToMany(cascade = CascadeType.PERSIST)
    @JoinColumn(name = "order_id", nullable = false, updatable = false)
    @OrderBy("id")
    private List<OrderItem> items = new ArrayList<>();

    @Builder.Default
    @OneToMany
    @JoinColumn(name = "order_id", insertable = false, updatable = false)
    @OrderBy("at, id")
    private List<OrderHistory> history = new ArrayList<>();
}
