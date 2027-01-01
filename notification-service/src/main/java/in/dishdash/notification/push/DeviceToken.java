package in.dishdash.notification.push;

import in.dishdash.common.jpa.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(schema = "push", name = "device_tokens")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DeviceToken extends BaseEntity {
    private UUID userId;
    private String appKind;
    private String token;
    private String platform;
    private String locale;
    private Instant createdAt;
    private Instant lastSeenAt;
    private Instant disabledAt;
}
