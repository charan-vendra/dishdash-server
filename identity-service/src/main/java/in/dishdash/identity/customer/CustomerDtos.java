package in.dishdash.identity.customer;

import in.dishdash.identity.user.UserAccount;
import in.dishdash.identity.user.UserStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class CustomerDtos {
    private CustomerDtos() {}

    public record Customer(
            UUID id,
            String name,
            String phone,
            String email,
            UserStatus status,
            Instant lastLoginAt,
            Instant createdAt) {
        static Customer of(UserAccount u) {
            return new Customer(
                    u.getId(),
                    u.getName(),
                    u.getPhone(),
                    u.getEmail(),
                    u.getStatus(),
                    u.getLastLoginAt(),
                    u.getCreatedAt());
        }
    }

    public record Suspend(@NotNull @Size(min = 5, max = 300) String reason) {}
}
