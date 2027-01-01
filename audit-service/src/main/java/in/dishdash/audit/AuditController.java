package in.dishdash.audit;

import in.dishdash.common.auth.AdminOnly;
import in.dishdash.common.paging.Page;
import in.dishdash.common.paging.PageQuery;
import in.dishdash.common.web.QueryParams;
import jakarta.persistence.criteria.Predicate;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/audit-logs")
@RequiredArgsConstructor
public class AuditController {
    public static class Query extends PageQuery {
        public UUID actorId;

        @Size(max = 100)
        public String action;

        @Size(max = 50)
        public String targetType;

        @Size(max = 64)
        public String targetId;

        public Instant from;
        public Instant to;

        Specification<AuditLog> filter() {
            return (a, q, cb) -> {
                List<Predicate> all = new ArrayList<>();
                if (actorId != null) all.add(cb.equal(a.get("actorId"), actorId));
                if (action != null) all.add(cb.equal(a.get("action"), action));
                if (targetType != null) all.add(cb.equal(a.get("targetType"), targetType));
                if (targetId != null) all.add(cb.equal(a.get("targetId"), targetId));
                if (from != null) all.add(cb.greaterThanOrEqualTo(a.get("createdAt"), from));
                if (to != null) all.add(cb.lessThanOrEqualTo(a.get("createdAt"), to));
                return cb.and(all.toArray(Predicate[]::new));
            };
        }
    }

    private final AuditLogRepository logs;

    @AdminOnly("audit.view")
    @GetMapping
    Page<AuditLog.View> list(@QueryParams Query q) {
        return Page.of(logs.findAll(
                        q.filter(), q.pageable(Sort.by("createdAt", "id").descending())))
                .map(AuditLog::view);
    }
}
