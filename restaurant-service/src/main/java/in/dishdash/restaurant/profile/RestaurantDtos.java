package in.dishdash.restaurant.profile;

import in.dishdash.common.paging.PageQuery;
import in.dishdash.common.web.EmailAddress;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** What the restaurant endpoints accept and return. */
public final class RestaurantDtos {
    private RestaurantDtos() {}

    /** Validation group: these are required when registering and optional when editing. */
    public interface Registering {}

    /** An absent field stays as it is; an explicit null clears the description or email. */
    public static class Profile {
        @NotNull(groups = Registering.class)
        @Size(min = 2, max = 80)
        public String name;

        public Optional<@Size(max = 500) String> description;

        @NotNull(groups = Registering.class)
        @Size(max = 20)
        public String phone;

        public Optional<@EmailAddress String> email;

        @NotNull(groups = Registering.class)
        @Size(min = 5, max = 200)
        public String addressLine;

        /** Required: riders look for the landmark first. */
        @NotNull(groups = Registering.class)
        @Size(min = 2, max = 100)
        public String landmark;

        @NotNull(groups = Registering.class)
        @Size(min = 2, max = 80)
        public String area;

        @NotNull(groups = Registering.class)
        @Size(min = 2, max = 80)
        public String city;

        @NotNull(groups = Registering.class)
        @Pattern(regexp = "^\\d{6}$")
        public String pincode;

        @NotNull(groups = Registering.class)
        @DecimalMin("-90")
        @DecimalMax("90")
        public Double latitude;

        @NotNull(groups = Registering.class)
        @DecimalMin("-180")
        @DecimalMax("180")
        public Double longitude;

        @NotNull(groups = Registering.class)
        @Size(min = 1, max = 6)
        public List<@NotNull Cuisine> cuisines;

        @NotNull(groups = Registering.class)
        public Boolean isPureVeg;

        @NotNull(groups = Registering.class)
        @Min(5)
        @Max(240)
        public Integer prepTimeMinutes;
    }

    public record Day(
            @NotNull @Min(0) @Max(6) Integer dayOfWeek,
            @NotNull @Pattern(regexp = "^\\d{2}:\\d{2}$") String opensAt,
            @NotNull @Pattern(regexp = "^\\d{2}:\\d{2}$") String closesAt,
            @NotNull Boolean isClosed) {}

    public record SetHours(@NotNull @Size(min = 1, max = 7) List<@NotNull @Valid Day> hours) {}

    public record SetOpen(@NotNull Boolean isOpen) {}

    public record Reason(@NotNull @Size(min = 5, max = 300) String reason) {}

    public static class AdminQuery extends PageQuery {
        public RestaurantStatus status;

        @Size(max = 80)
        public String q;
    }

    /** For the owner and for admins. Customers get a {@code RestaurantCard}. */
    public record RestaurantView(
            UUID id,
            UUID ownerUserId,
            String name,
            String description,
            String phone,
            String email,
            String addressLine,
            String landmark,
            String area,
            String city,
            String pincode,
            double latitude,
            double longitude,
            List<String> cuisines,
            boolean isPureVeg,
            int prepTimeMinutes,
            RestaurantStatus status,
            String statusReason,
            boolean isOpen,
            List<OpeningHours> hours,
            Instant reviewedAt,
            Instant createdAt) {
        static RestaurantView of(Restaurant r) {
            return new RestaurantView(
                    r.getId(),
                    r.getOwnerUserId(),
                    r.getName(),
                    r.getDescription(),
                    r.getPhone(),
                    r.getEmail(),
                    r.getAddressLine(),
                    r.getLandmark(),
                    r.getArea(),
                    r.getCity(),
                    r.getPincode(),
                    r.getLatitude(),
                    r.getLongitude(),
                    List.copyOf(r.getCuisines()),
                    r.isPureVeg(),
                    r.getPrepTimeMinutes(),
                    r.getStatus(),
                    r.getStatusReason(),
                    r.isOpen(),
                    List.copyOf(r.getHours()),
                    r.getReviewedAt(),
                    r.getCreatedAt());
        }
    }
}
