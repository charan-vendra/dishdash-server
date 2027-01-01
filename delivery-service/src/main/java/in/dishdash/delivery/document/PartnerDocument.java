package in.dishdash.delivery.document;

import in.dishdash.common.jpa.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(schema = "delivery", name = "partner_documents")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class PartnerDocument extends BaseEntity {
    private UUID partnerUserId;

    @Enumerated(EnumType.STRING)
    private DocumentKind kind;

    private UUID uploadId;
    private String contentType;
    private Instant updatedAt;

    void use(UUID uploadId, String contentType, Instant now) {
        this.uploadId = uploadId;
        this.contentType = contentType;
        this.updatedAt = now;
    }
}
