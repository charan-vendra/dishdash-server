package in.dishdash.audit;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import in.dishdash.common.jpa.BaseEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One line of the audit trail. Rows can only be added; the database itself refuses to change or delete one. */
@Entity
@Immutable
@Table(schema = "audit", name = "audit_logs")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class AuditLog extends BaseEntity {
    private UUID actorId;
    private String actorType;
    private String action;
    private String targetType;
    private String targetId;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> before;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> after;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> metadata;

    private String ip;
    private String userAgent;
    private String requestId;
    private Instant createdAt;
    private UUID sourceEventId;

    /** What the API shows. */
    public record View(
            UUID id,
            UUID actorId,
            String actorType,
            String action,
            @JsonInclude(Include.NON_NULL) String targetType,
            @JsonInclude(Include.NON_NULL) String targetId,
            @JsonInclude(Include.NON_NULL) Map<String, Object> before,
            @JsonInclude(Include.NON_NULL) Map<String, Object> after,
            @JsonInclude(Include.NON_NULL) Map<String, Object> metadata,
            @JsonInclude(Include.NON_NULL) String ip,
            @JsonInclude(Include.NON_NULL) String userAgent,
            @JsonInclude(Include.NON_NULL) String requestId,
            Instant createdAt) {}

    View view() {
        return new View(
                getId(),
                actorId,
                actorType,
                action,
                targetType,
                targetId,
                before,
                after,
                metadata,
                ip,
                userAgent,
                requestId,
                createdAt);
    }
}
