package in.dishdash.restaurant.profile;

import in.dishdash.common.jpa.BaseEntity;
import in.dishdash.common.time.Times;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Only changed columns are written, so an owner editing the profile cannot undo what an admin does at that moment. */
@Entity
@DynamicUpdate
@Table(schema = "restaurants", name = "restaurants")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Restaurant extends BaseEntity {
    @Setter(AccessLevel.NONE)
    private UUID ownerUserId;

    private String name;
    private String description;
    private String phone;
    private String email;
    private String addressLine;
    private String landmark;
    private String area;
    private String city;
    private String pincode;
    private BigDecimal latitude;
    private BigDecimal longitude;

    @JdbcTypeCode(SqlTypes.ARRAY)
    private List<String> cuisines = new ArrayList<>();

    @Column(name = "is_pure_veg")
    private boolean pureVeg;

    private int prepTimeMinutes;

    /** Changed only through {@link RestaurantRepository#changeStatus}. */
    @Setter(AccessLevel.NONE)
    @Enumerated(EnumType.STRING)
    private RestaurantStatus status = RestaurantStatus.PENDING_VERIFICATION;

    private String statusReason;

    /** The owner's open/closed switch. */
    @Setter(AccessLevel.NONE)
    @Column(name = "is_open")
    private boolean open;

    private Instant reviewedAt;
    private UUID reviewedBy;

    @Setter(AccessLevel.NONE)
    private Instant createdAt = Times.now();

    @ElementCollection
    @CollectionTable(schema = "restaurants", name = "restaurant_hours", joinColumns = @JoinColumn(name = "restaurant_id"))
    @OrderBy("dayOfWeek")
    private List<OpeningHours> hours = new ArrayList<>();

    public Restaurant(UUID ownerUserId) {
        this.ownerUserId = ownerUserId;
    }

    /** For demo data, which skips the review. */
    public void approved(boolean open) {
        this.status = RestaurantStatus.ACTIVE;
        this.open = open;
    }

    /** Six decimals is about ten centimetres. */
    public void setLatitude(double v) {
        latitude = BigDecimal.valueOf(v).setScale(6, RoundingMode.HALF_UP);
    }

    public void setLongitude(double v) {
        longitude = BigDecimal.valueOf(v).setScale(6, RoundingMode.HALF_UP);
    }

    public double getLatitude() {
        return latitude.doubleValue();
    }

    public double getLongitude() {
        return longitude.doubleValue();
    }

    public String fullAddress() {
        return "%s, %s, %s, %s %s".formatted(addressLine, landmark, area, city, pincode);
    }
}
