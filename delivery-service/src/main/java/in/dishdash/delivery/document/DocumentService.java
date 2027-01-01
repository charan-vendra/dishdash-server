package in.dishdash.delivery.document;

import static in.dishdash.common.audit.AuditEntry.fields;

import in.dishdash.common.audit.Audit;
import in.dishdash.common.audit.AuditEntry;
import in.dishdash.common.clients.MediaClient;
import in.dishdash.common.clients.MediaClient.ReadyUpload;
import in.dishdash.common.clients.MediaClient.ViewUrl;
import in.dishdash.common.error.AppException;
import in.dishdash.common.time.Times;
import in.dishdash.common.web.RequestContext;
import in.dishdash.delivery.partner.PartnerAdminService;
import in.dishdash.delivery.partner.PartnerRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A delivery partner's identity and vehicle papers. The files are private: nobody gets a permanent address. The partner can
 * view their own; an admin who can verify partners can view them too, and every such view is audited.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentService {
    static final String PURPOSE = "partner-document";
    /** An address to view a document stops working after this long. */
    static final int VIEW_SECONDS = 120;

    public record DocumentView(DocumentKind kind, String contentType, Instant uploadedAt) {
        static DocumentView of(PartnerDocument d) {
            return new DocumentView(d.getKind(), d.getContentType(), d.getUpdatedAt());
        }
    }

    private final DocumentRepository documents;
    private final PartnerRepository partners;
    private final PartnerAdminService admin;
    private final MediaClient media;
    private final Audit audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    /** media-service is asked before and after the transaction, never while one is open. */
    public DocumentView attach(UUID userId, DocumentKind kind, UUID uploadId) {
        if (partners.findByUserId(userId).isEmpty())
            throw AppException.notFound("PARTNER_NOT_FOUND", "Register your delivery profile first");
        ReadyUpload up = media.assertReady(uploadId, userId, PURPOSE);
        UUID[] replaced = new UUID[1];
        DocumentView saved = tx.execute(s -> {
            Instant now = Times.now(clock);
            PartnerDocument d = documents.lock(userId, kind).orElse(null);
            if (d == null) {
                d = new PartnerDocument(userId, kind, up.id(), up.contentType(), now);
            } else {
                if (!d.getUploadId().equals(up.id())) replaced[0] = d.getUploadId();
                d.use(up.id(), up.contentType(), now);
            }
            return DocumentView.of(documents.save(d));
        });
        if (replaced[0] != null) discard(replaced[0]);
        return saved;
    }

    public List<DocumentView> mine(UUID userId) {
        return documents.findByPartnerUserIdOrderByKind(userId).stream()
                .map(DocumentView::of)
                .toList();
    }

    public ViewUrl viewMine(UUID userId, DocumentKind kind, String baseUrl) {
        return media.viewUrl(find(userId, kind).getUploadId(), baseUrl, VIEW_SECONDS);
    }

    public List<DocumentView> forAdmin(UUID partnerId) {
        return mine(admin.find(partnerId).getUserId());
    }

    public ViewUrl viewForAdmin(
            UUID partnerId, DocumentKind kind, UUID adminId, RequestContext ctx, String baseUrl) {
        PartnerDocument d = find(admin.find(partnerId).getUserId(), kind);
        // Looking at someone's ID is a sensitive act: it is recorded before the address is handed out.
        tx.executeWithoutResult(
                s -> audit.record(AuditEntry.admin(adminId, "delivery_partner.document_viewed", ctx)
                        .target("delivery_partner", partnerId)
                        .metadata(fields("kind", kind))));
        return media.viewUrl(d.getUploadId(), baseUrl, VIEW_SECONDS);
    }

    /** The new document is already saved, so a failure here must not look like a failed upload. */
    private void discard(UUID uploadId) {
        try {
            media.remove(uploadId);
        } catch (AppException e) {
            log.warn("Replaced document {} could not be deleted from storage: {}", uploadId, e.getMessage());
        }
    }

    private PartnerDocument find(UUID userId, DocumentKind kind) {
        return documents
                .findByPartnerUserIdAndKind(userId, kind)
                .orElseThrow(() -> AppException.notFound(
                        "DOCUMENT_NOT_FOUND", "That document has not been uploaded"));
    }
}
