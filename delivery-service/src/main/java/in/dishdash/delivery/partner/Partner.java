package in.dishdash.delivery.partner;

import in.dishdash.common.jpa.BaseEntity;
import in.dishdash.common.time.Times;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.DynamicUpdate;

/** Only changed columns are written, so a location report cannot undo what an admin does at that moment. */
@Entity
@DynamicUpdate
@Table(schema = "delivery", name = "delivery_partners")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Partner extends BaseEntity {
    /** A reported position older than this no longer counts as "nearby". */
    static final Duration POSITION_MAX_AGE = Duration.ofMinutes(30);

    private UUID userId;

    @Setter
    private String name;

    @Setter
    private String phone;

    @Enumerated(EnumType.STRING)
    private VehicleType vehicleType;

    private String vehicleNumber;

    /** Changed only through {@link PartnerRepository#changeStatus}. */
    @Enumerated(EnumType.STRING)
    private PartnerStatus status = PartnerStatus.PENDING_VERIFICATION;

    private String statusReason;
    private UUID reviewedBy;
    private Instant reviewedAt;

    /** Changed only through {@link PartnerRepository}, like the position. */
    @Column(name = "is_online")
    private boolean online;

    private Double lastLatitude;
    private Double lastLongitude;
    private Instant lastSeenAt;
    private Instant createdAt = Times.now();

    public Partner(UUID userId) {
        this.userId = userId;
    }

    public void setVehicle(VehicleType type, String number) {
        vehicleNumber = type.checkPlate(number);
        vehicleType = type;
    }

    public boolean hasPosition() {
        return lastLatitude != null && lastLongitude != null && lastSeenAt != null;
    }

    public boolean hasFreshPosition(Instant now) {
        return hasPosition() && !lastSeenAt.isBefore(now.minus(POSITION_MAX_AGE));
    }

    /** What the customer looks for at the door. */
    public String vehicle() {
        return vehicleNumber == null ? vehicleType.name() : vehicleType + " " + vehicleNumber;
    }
}
