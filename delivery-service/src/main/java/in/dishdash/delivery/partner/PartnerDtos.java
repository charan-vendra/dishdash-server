package in.dishdash.delivery.partner;

import in.dishdash.common.paging.PageQuery;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class PartnerDtos {
    private PartnerDtos() {}

    /** Registering and correcting send the whole profile. A scooter or motorcycle needs its number; a bicycle has none. */
    public record Profile(
            @NotNull @Size(min = 2, max = 80) String name,
            @NotNull String phone,
            @NotNull VehicleType vehicleType,
            @Size(max = 20) String vehicleNumber) {}

    public record SetOnline(
            @NotNull Boolean isOnline,
            @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @DecimalMin("-180") @DecimalMax("180") Double longitude) {}

    public record Position(
            @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude) {}

    public record Reason(@NotNull @Size(min = 5, max = 300) String reason) {}

    public static class AdminQuery extends PageQuery {
        public PartnerStatus status;

        /** Matches name or phone. */
        @Size(max = 80)
        public String q;
    }

    public record PartnerView(
            UUID id,
            String name,
            String phone,
            VehicleType vehicleType,
            String vehicleNumber,
            PartnerStatus status,
            String statusReason,
            boolean isOnline,
            Instant createdAt) {
        static PartnerView of(Partner p) {
            return new PartnerView(
                    p.getId(),
                    p.getName(),
                    p.getPhone(),
                    p.getVehicleType(),
                    p.getVehicleNumber(),
                    p.getStatus(),
                    p.getStatusReason(),
                    p.isOnline(),
                    p.getCreatedAt());
        }
    }
}
