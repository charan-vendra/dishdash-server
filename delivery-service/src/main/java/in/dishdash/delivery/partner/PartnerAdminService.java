package in.dishdash.delivery.partner;

import static in.dishdash.common.audit.AuditEntry.fields;

import in.dishdash.common.audit.Audit;
import in.dishdash.common.audit.AuditEntry;
import in.dishdash.common.error.AppException;
import in.dishdash.common.events.DomainEvent;
import in.dishdash.common.events.OutboxService;
import in.dishdash.common.events.Topics;
import in.dishdash.common.paging.Page;
import in.dishdash.common.time.Times;
import in.dishdash.common.web.RequestContext;
import in.dishdash.delivery.document.DocumentKind;
import in.dishdash.delivery.document.DocumentRepository;
import in.dishdash.delivery.document.PartnerDocument;
import in.dishdash.delivery.partner.PartnerDtos.AdminQuery;
import in.dishdash.delivery.partner.PartnerDtos.PartnerView;
import in.dishdash.delivery.partner.PartnerStatus.Action;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Back-office review. Every change is audited and announced in the same transaction. */
@Service
@Transactional
@RequiredArgsConstructor
public class PartnerAdminService {
    private final PartnerRepository partners;
    private final DocumentRepository documents;
    private final OutboxService outbox;
    private final Audit audit;
    private final Clock clock;

    @Transactional(readOnly = true)
    public Page<PartnerView> list(AdminQuery q) {
        return Page.of(partners.findAll(
                        PartnerRepository.matching(q.status, q.q),
                        q.pageable(Sort.by(Sort.Direction.DESC, "createdAt")))
                .map(PartnerView::of));
    }

    @Transactional(readOnly = true)
    public PartnerView get(UUID id) {
        return PartnerView.of(find(id));
    }

    /** A suspended partner goes offline at once; a delivery already in their hands can still be finished. */
    public PartnerView act(Action action, UUID id, UUID adminId, String reason, RequestContext ctx) {
        Partner p = find(id);
        PartnerStatus from = p.getStatus();
        UUID userId = p.getUserId();
        PartnerStatus to = from.after(action)
                .orElseThrow(() -> AppException.conflict(
                        "INVALID_STATE",
                        "Cannot %s a partner that is %s".formatted(action.name().toLowerCase(Locale.ROOT), from)));
        if (action == Action.APPROVE) requireDocuments(p);
        if (partners.changeStatus(id, from, to, reason, adminId, Times.now(clock)) == 0)
            throw AppException.conflict(
                    "INVALID_STATE", "The partner was changed by someone else, please reload");
        audit.record(AuditEntry.admin(adminId, "delivery_partner." + action.done, ctx)
                .target("delivery_partner", id)
                .before(fields("status", from))
                .after(fields("status", to, "reason", reason)));
        outbox.add(
                Topics.DELIVERY,
                new DomainEvent(
                        "delivery.partner." + action.done,
                        "delivery_partner",
                        id.toString(),
                        fields("userId", userId, "reason", reason)));
        return get(id);
    }

    public Partner find(UUID id) {
        return partners
                .findById(id)
                .orElseThrow(() -> AppException.notFound("PARTNER_NOT_FOUND", "Delivery partner not found"));
    }

    private void requireDocuments(Partner p) {
        List<DocumentKind> have = documents.findByPartnerUserIdOrderByKind(p.getUserId()).stream()
                .map(PartnerDocument::getKind)
                .toList();
        List<DocumentKind> missing = DocumentKind.requiredFor(p.getVehicleType()).stream()
                .filter(k -> !have.contains(k))
                .toList();
        if (!missing.isEmpty())
            throw AppException.conflict(
                    "DOCUMENTS_MISSING",
                    "The partner must upload all required documents before approval",
                    fields("missing", missing));
    }
}
