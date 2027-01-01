package in.dishdash.delivery.web;

import in.dishdash.common.auth.AdminOnly;
import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.clients.MediaClient.ViewUrl;
import in.dishdash.common.paging.Page;
import in.dishdash.common.web.QueryParams;
import in.dishdash.common.web.RequestContext;
import in.dishdash.delivery.document.DocumentKind;
import in.dishdash.delivery.document.DocumentService;
import in.dishdash.delivery.document.DocumentService.DocumentView;
import in.dishdash.delivery.partner.PartnerAdminService;
import in.dishdash.delivery.partner.PartnerDtos.AdminQuery;
import in.dishdash.delivery.partner.PartnerDtos.PartnerView;
import in.dishdash.delivery.partner.PartnerDtos.Reason;
import in.dishdash.delivery.partner.PartnerStatus.Action;
import in.dishdash.delivery.web.DeliveryPartnerController.Items;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/delivery-partners")
@RequiredArgsConstructor
public class DeliveryAdminController {
    private final PartnerAdminService admin;
    private final DocumentService documents;

    @AdminOnly("delivery_partners.view")
    @GetMapping
    Page<PartnerView> list(@QueryParams AdminQuery q) {
        return admin.list(q);
    }

    @AdminOnly("delivery_partners.view")
    @GetMapping("/{id}")
    PartnerView get(@PathVariable UUID id) {
        return admin.get(id);
    }

    @AdminOnly("delivery_partners.view")
    @GetMapping("/{id}/documents")
    Items<DocumentView> documents(@PathVariable UUID id) {
        return new Items<>(documents.forAdmin(id));
    }

    /** Viewing a partner's ID needs the verify permission and is written to the audit log. */
    @AdminOnly("delivery_partners.verify")
    @GetMapping("/{id}/documents/{kind}/view")
    ViewUrl view(
            @PathVariable UUID id, @PathVariable DocumentKind kind, AuthenticatedUser user, RequestContext ctx) {
        return documents.viewForAdmin(id, kind, user.id(), ctx, DeliveryPartnerController.baseUrl());
    }

    @AdminOnly("delivery_partners.verify")
    @PostMapping("/{id}/approve")
    PartnerView approve(@PathVariable UUID id, AuthenticatedUser user, RequestContext ctx) {
        return admin.act(Action.APPROVE, id, user.id(), null, ctx);
    }

    @AdminOnly("delivery_partners.verify")
    @PostMapping("/{id}/reject")
    PartnerView reject(
            @PathVariable UUID id, @Valid @RequestBody Reason dto, AuthenticatedUser user, RequestContext ctx) {
        return admin.act(Action.REJECT, id, user.id(), dto.reason(), ctx);
    }

    @AdminOnly("delivery_partners.suspend")
    @PostMapping("/{id}/suspend")
    PartnerView suspend(
            @PathVariable UUID id, @Valid @RequestBody Reason dto, AuthenticatedUser user, RequestContext ctx) {
        return admin.act(Action.SUSPEND, id, user.id(), dto.reason(), ctx);
    }

    @AdminOnly("delivery_partners.suspend")
    @PostMapping("/{id}/reactivate")
    PartnerView reactivate(@PathVariable UUID id, AuthenticatedUser user, RequestContext ctx) {
        return admin.act(Action.REACTIVATE, id, user.id(), null, ctx);
    }
}
