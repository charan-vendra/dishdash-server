package in.dishdash.delivery.partner;

import static in.dishdash.common.audit.AuditEntry.fields;

import in.dishdash.common.error.AppException;
import in.dishdash.common.events.DomainEvent;
import in.dishdash.common.events.OutboxService;
import in.dishdash.common.events.Topics;
import in.dishdash.common.money.Phones;
import in.dishdash.common.time.Times;
import in.dishdash.common.web.DbErrors;
import in.dishdash.delivery.partner.PartnerDtos.PartnerView;
import in.dishdash.delivery.partner.PartnerDtos.Profile;
import in.dishdash.delivery.partner.PartnerStatus.Action;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A delivery partner's own profile and availability. Always found by who is calling, never by an id. */
@Service
@Transactional
@RequiredArgsConstructor
public class PartnerService {
    private final PartnerRepository partners;
    private final OutboxService outbox;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PartnerView mine(UUID userId) {
        return PartnerView.of(find(userId));
    }

    public PartnerView register(UUID userId, Profile data) {
        Partner p = new Partner(userId);
        apply(p, data);
        try {
            return PartnerView.of(partners.saveAndFlush(p));
        } catch (DataIntegrityViolationException e) {
            if (DbErrors.isUniqueViolation(e))
                throw AppException.conflict(
                        "PARTNER_ALREADY_REGISTERED", "This account already has a delivery partner profile");
            throw e;
        }
    }

    /** Details can be corrected while pending or after a rejection; a live partner needs support to change them. */
    public PartnerView update(UUID userId, Profile data) {
        // The phone is checked before anything else, as on registration.
        String phone = phone(data);
        Partner p = find(userId);
        if (p.getStatus() == PartnerStatus.ACTIVE || p.getStatus() == PartnerStatus.SUSPENDED)
            throw AppException.conflict(
                    "INVALID_STATE", "Contact support to change the details of an approved profile");
        p.setVehicle(data.vehicleType(), data.vehicleNumber());
        p.setName(data.name().trim());
        p.setPhone(phone);
        return PartnerView.of(p);
    }

    /** After a rejection the partner fixes their details and asks for a new review. */
    public PartnerView resubmit(UUID userId) {
        Partner p = find(userId);
        PartnerStatus from = p.getStatus();
        UUID id = p.getId();
        PartnerStatus to = from.after(Action.RESUBMIT)
                .orElseThrow(() -> AppException.conflict(
                        "INVALID_STATE", "Cannot resubmit a profile that is " + from));
        if (partners.changeStatus(id, from, to, null, null, Times.now(clock)) == 0)
            throw AppException.conflict("INVALID_STATE", "Your profile was just changed, please reload");
        outbox.add(
                Topics.DELIVERY,
                new DomainEvent(
                        "delivery.partner.resubmitted", "delivery_partner", id.toString(), fields("userId", userId)));
        return mine(userId);
    }

    public PartnerView setOnline(UUID userId, boolean online, Double latitude, Double longitude) {
        if (find(userId).getStatus() != PartnerStatus.ACTIVE) throw notActive();
        boolean located = latitude != null && longitude != null;
        if (online && !located)
            throw AppException.badRequest("LOCATION_REQUIRED", "Turn on location to go online");
        if (partners.setOnline(userId, online) == 0) throw notActive();
        if (located) partners.setPosition(userId, latitude, longitude, Times.now(clock));
        return mine(userId);
    }

    /** Ignored unless the partner is approved. */
    public PartnerView reportPosition(UUID userId, double latitude, double longitude) {
        partners.setPosition(userId, latitude, longitude, Times.now(clock));
        return mine(userId);
    }

    /** The partner must be approved, online and have a recent position to see or take jobs. */
    @Transactional(readOnly = true)
    public Partner requireDispatchable(UUID userId) {
        Partner p = find(userId);
        if (p.getStatus() != PartnerStatus.ACTIVE) throw notActive();
        if (!p.isOnline()) throw AppException.conflict("PARTNER_OFFLINE", "Go online to see delivery jobs");
        if (!p.hasFreshPosition(clock.instant()))
            throw AppException.conflict(
                    "LOCATION_STALE", "Your location is out of date. Turn on location and try again");
        return p;
    }

    Partner find(UUID userId) {
        return partners
                .findByUserId(userId)
                .orElseThrow(() -> AppException.notFound(
                        "PARTNER_NOT_FOUND", "No delivery partner profile for this account"));
    }

    private static AppException notActive() {
        return AppException.conflict("PARTNER_NOT_ACTIVE", "Your profile has not been approved yet");
    }

    private static void apply(Partner p, Profile d) {
        p.setPhone(phone(d));
        p.setVehicle(d.vehicleType(), d.vehicleNumber());
        p.setName(d.name().trim());
    }

    private static String phone(Profile d) {
        return Phones.normalizeIndianMobile(d.phone())
                .orElseThrow(() -> AppException.badRequest(
                        "INVALID_PHONE", "Enter a valid 10-digit Indian mobile number"));
    }
}
