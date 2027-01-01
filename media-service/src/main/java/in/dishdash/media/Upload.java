package in.dishdash.media;

import in.dishdash.common.jpa.BaseEntity;
import in.dishdash.common.time.Times;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(schema = "uploads", name = "uploads")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Upload extends BaseEntity {
    public enum Status {
        PENDING,
        READY
    }

    private UUID ownerUserId;
    private String purpose;
    private String objectKey;
    private String contentType;
    private int sizeBytes;

    @Enumerated(EnumType.STRING)
    private Status status = Status.PENDING;

    private Instant createdAt = Times.now();
    private Instant completedAt;

    public Upload(UUID ownerUserId, Purpose purpose, String contentType, int sizeBytes) {
        this.ownerUserId = ownerUserId;
        this.purpose = purpose.getKey();
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.objectKey =
                "%s/%s/%s.%s".formatted(purpose.getKey(), ownerUserId, getId(), Purpose.EXTENSION.get(contentType));
    }

    public boolean isReady() {
        return status == Status.READY;
    }
}
