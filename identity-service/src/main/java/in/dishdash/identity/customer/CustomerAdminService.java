package in.dishdash.identity.customer;

import static in.dishdash.common.audit.AuditEntry.fields;

import in.dishdash.common.audit.Audit;
import in.dishdash.common.audit.AuditEntry;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.error.AppException;
import in.dishdash.common.jpa.Like;
import in.dishdash.common.paging.Page;
import in.dishdash.common.paging.PageQuery;
import in.dishdash.common.web.RequestContext;
import in.dishdash.identity.customer.CustomerDtos.Customer;
import in.dishdash.identity.session.SessionService;
import in.dishdash.identity.user.UserAccount;
import in.dishdash.identity.user.UserRepository;
import in.dishdash.identity.user.UserStatus;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Back-office view of customer accounts. A suspended customer cannot sign in or refresh, but keeps an already issued access
 * token for up to 15 minutes.
 */
@Service
@RequiredArgsConstructor
public class CustomerAdminService {
    private final UserRepository users;
    private final Audit audit;
    private final SessionService sessions;

    public Page<Customer> list(UserStatus status, String search, PageQuery page) {
        String text = search == null ? "" : search.trim();
        return Page.of(users.findAll(
                        (u, q, cb) -> {
                            List<Predicate> all = new ArrayList<>();
                            all.add(cb.equal(u.get("type"), UserType.CUSTOMER));
                            if (status != null) all.add(cb.equal(u.get("status"), status));
                            if (!text.isEmpty())
                                all.add(cb.or(
                                        Like.contains(cb, u.get("name"), text),
                                        Like.contains(cb, u.get("email"), text),
                                        Like.contains(cb, u.get("phone"), text.replaceAll("[\\s-]", ""))));
                            return cb.and(all.toArray(Predicate[]::new));
                        },
                        page.pageable(Sort.by("createdAt", "id").descending())))
                .map(Customer::of);
    }

    public Customer get(UUID id) {
        return Customer.of(require(id));
    }

    @Transactional
    public Customer suspend(UUID adminId, UUID id, String reason, RequestContext ctx) {
        change(adminId, id, UserStatus.ACTIVE, UserStatus.SUSPENDED, reason, ctx);
        // Ends the refresh sessions at once; an access token already issued lasts until it expires.
        sessions.logoutAll(id);
        return get(id);
    }

    @Transactional
    public Customer reactivate(UUID adminId, UUID id, RequestContext ctx) {
        change(adminId, id, UserStatus.SUSPENDED, UserStatus.ACTIVE, null, ctx);
        return get(id);
    }

    private void change(
            UUID adminId, UUID id, UserStatus from, UserStatus to, String reason, RequestContext ctx) {
        boolean suspending = to == UserStatus.SUSPENDED;
        UserStatus current = require(id).getStatus();
        if (current != from)
            throw AppException.conflict(
                    "INVALID_STATE",
                    "Cannot %s a customer who is %s".formatted(suspending ? "suspend" : "reactivate", current));
        if (users.changeStatus(id, UserType.CUSTOMER, from, to) != 1)
            throw AppException.conflict(
                    "INVALID_STATE", "The customer was changed by someone else, please reload");
        audit.record(AuditEntry.admin(adminId, suspending ? "customer.suspended" : "customer.reactivated", ctx)
                .target("customer", id)
                .before(fields("status", from))
                .after(fields("status", to, "reason", reason)));
    }

    private UserAccount require(UUID id) {
        return users.findByIdAndType(id, UserType.CUSTOMER)
                .orElseThrow(() -> AppException.notFound("CUSTOMER_NOT_FOUND", "Customer not found"));
    }
}
