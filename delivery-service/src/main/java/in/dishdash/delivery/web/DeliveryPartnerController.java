package in.dishdash.delivery.web;

import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.auth.UserTypes;
import in.dishdash.common.clients.MediaClient.ViewUrl;
import in.dishdash.common.paging.Page;
import in.dishdash.common.web.QueryParams;
import in.dishdash.delivery.dispatch.DispatchDtos.AvailableJob;
import in.dishdash.delivery.dispatch.DispatchDtos.Job;
import in.dishdash.delivery.dispatch.DispatchDtos.JobsQuery;
import in.dishdash.delivery.dispatch.DispatchService;
import in.dishdash.delivery.document.DocumentKind;
import in.dishdash.delivery.document.DocumentService;
import in.dishdash.delivery.document.DocumentService.DocumentView;
import in.dishdash.delivery.partner.PartnerDtos.PartnerView;
import in.dishdash.delivery.partner.PartnerDtos.Position;
import in.dishdash.delivery.partner.PartnerDtos.Profile;
import in.dishdash.delivery.partner.PartnerDtos.SetOnline;
import in.dishdash.delivery.partner.PartnerService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** The signed-in delivery partner. There is no partner id in these paths: you can only act as yourself. */
@RestController
@UserTypes(UserType.DELIVERY_PARTNER)
@RequestMapping("/api/v1/delivery")
@RequiredArgsConstructor
public class DeliveryPartnerController {
    record Items<T>(List<T> items) {}

    record Attach(@NotNull UUID uploadId) {}

    private final PartnerService partners;
    private final DispatchService dispatch;
    private final DocumentService documents;

    /** The address the client used to reach us, so development file addresses work from an emulator. */
    static String baseUrl() {
        return ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString();
    }

    @GetMapping("/profile")
    PartnerView profile(AuthenticatedUser user) {
        return partners.mine(user.id());
    }

    @PostMapping("/profile")
    @ResponseStatus(HttpStatus.CREATED)
    PartnerView register(AuthenticatedUser user, @Valid @RequestBody Profile dto) {
        return partners.register(user.id(), dto);
    }

    @PatchMapping("/profile")
    PartnerView update(AuthenticatedUser user, @Valid @RequestBody Profile dto) {
        return partners.update(user.id(), dto);
    }

    @PostMapping("/profile/resubmit")
    PartnerView resubmit(AuthenticatedUser user) {
        return partners.resubmit(user.id());
    }

    @PutMapping("/online")
    PartnerView online(AuthenticatedUser user, @Valid @RequestBody SetOnline dto) {
        return partners.setOnline(user.id(), dto.isOnline(), dto.latitude(), dto.longitude());
    }

    @PutMapping("/location")
    PartnerView location(AuthenticatedUser user, @Valid @RequestBody Position dto) {
        return partners.reportPosition(user.id(), dto.latitude(), dto.longitude());
    }

    // ── jobs
    @GetMapping("/jobs/available")
    Items<AvailableJob> available(AuthenticatedUser user) {
        return new Items<>(dispatch.available(user.id()));
    }

    @GetMapping("/jobs")
    Page<Job> jobs(AuthenticatedUser user, @QueryParams JobsQuery q) {
        return dispatch.mine(user.id(), q);
    }

    @GetMapping("/jobs/{id}")
    Job job(AuthenticatedUser user, @PathVariable UUID id) {
        return dispatch.get(user.id(), id);
    }

    @PostMapping("/jobs/{id}/claim")
    Job claim(AuthenticatedUser user, @PathVariable UUID id) {
        return dispatch.claim(user.id(), id);
    }

    @PostMapping("/jobs/{id}/release")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void release(AuthenticatedUser user, @PathVariable UUID id) {
        dispatch.release(user.id(), id);
    }

    @PostMapping("/jobs/{id}/pickup")
    Job pickUp(AuthenticatedUser user, @PathVariable UUID id) {
        return dispatch.pickUp(user.id(), id);
    }

    @PostMapping("/jobs/{id}/deliver")
    Job deliver(AuthenticatedUser user, @PathVariable UUID id) {
        return dispatch.deliver(user.id(), id);
    }

    // ── documents
    @GetMapping("/documents")
    Items<DocumentView> documents(AuthenticatedUser user) {
        return new Items<>(documents.mine(user.id()));
    }

    /** Uses a finished upload (purpose "partner-document"). Replaces the previous one of this kind. */
    @PutMapping("/documents/{kind}")
    DocumentView attach(AuthenticatedUser user, @PathVariable DocumentKind kind, @Valid @RequestBody Attach dto) {
        return documents.attach(user.id(), kind, dto.uploadId());
    }

    @GetMapping("/documents/{kind}/view")
    ViewUrl view(AuthenticatedUser user, @PathVariable DocumentKind kind) {
        return documents.viewMine(user.id(), kind, baseUrl());
    }
}
