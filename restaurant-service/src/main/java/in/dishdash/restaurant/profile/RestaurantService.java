package in.dishdash.restaurant.profile;

import in.dishdash.common.clients.RestaurantClient.Ref;
import static in.dishdash.common.audit.AuditEntry.fields;

import in.dishdash.common.audit.Audit;
import in.dishdash.common.audit.AuditEntry;
import in.dishdash.common.error.AppException;
import in.dishdash.common.events.DomainEvent;
import in.dishdash.common.events.OutboxService;
import in.dishdash.common.events.Topics;
import in.dishdash.common.money.Phones;
import in.dishdash.common.web.DbErrors;
import in.dishdash.common.web.RequestContext;
import in.dishdash.restaurant.profile.RestaurantDtos.Profile;
import in.dishdash.restaurant.profile.RestaurantDtos.RestaurantView;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What restaurant owners can do with their own restaurant. It is always found by who is calling, never by an id. */
@Service
@Transactional
@RequiredArgsConstructor
public class RestaurantService {
    private final RestaurantRepository restaurants;
    private final OutboxService outbox;
    private final Audit audit;

    public RestaurantView register(UUID ownerUserId, Profile data, RequestContext ctx) {
        Restaurant r = new Restaurant(ownerUserId);
        apply(r, data);
        try {
            restaurants.saveAndFlush(r);
        } catch (DataIntegrityViolationException e) {
            if (DbErrors.isUniqueViolation(e))
                throw AppException.conflict(
                        "RESTAURANT_ALREADY_REGISTERED", "This account already has a restaurant");
            throw e;
        }
        announce("registered", r.getId(), fields(
                "ownerUserId", ownerUserId, "name", r.getName(), "city", r.getCity()));
        audit.record(AuditEntry.of("RESTAURANT_STAFF", ownerUserId, "restaurant.registered", ctx)
                .target("restaurant", r.getId()));
        return RestaurantView.of(r);
    }

    @Transactional(readOnly = true)
    public RestaurantView mine(UUID ownerUserId) {
        return RestaurantView.of(owned(ownerUserId));
    }

    public Ref ref(UUID id) {
        return restaurants
                .findById(id)
                .map(r -> new Ref(r.getId(), r.getOwnerUserId()))
                .orElseThrow(() -> AppException.notFound("RESTAURANT_NOT_FOUND", "Restaurant not found"));
    }

    public Ref ownedBy(UUID ownerUserId) {
        return restaurants
                .findIdByOwner(ownerUserId)
                .map(id -> new Ref(id, ownerUserId))
                .orElseThrow(() -> AppException.notFound(
                        "RESTAURANT_NOT_FOUND", "No restaurant is registered for this account"));
    }

    public RestaurantView update(UUID ownerUserId, Profile patch) {
        Restaurant r = editable(ownerUserId);
        apply(r, patch);
        return RestaurantView.of(r);
    }

    public RestaurantView setHours(UUID ownerUserId, List<OpeningHours> week) {
        List<String> problems = OpeningHours.problems(week);
        if (!problems.isEmpty())
            throw new AppException(400, "INVALID_HOURS", "Opening hours are not valid", problems);
        Restaurant r = editable(ownerUserId);
        r.getHours().clear();
        r.getHours().addAll(week.stream()
                .sorted(java.util.Comparator.comparing(OpeningHours::dayOfWeek))
                .toList());
        return RestaurantView.of(r);
    }

    /** REJECTED goes back to PENDING_VERIFICATION after the owner fixed the problems. */
    public RestaurantView resubmit(UUID ownerUserId, RequestContext ctx) {
        Restaurant r = owned(ownerUserId);
        RestaurantStatus from = r.getStatus();
        RestaurantStatus to = from.after(RestaurantStatus.Action.RESUBMIT)
                .orElseThrow(() -> AppException.conflict(
                        "INVALID_STATE", "Only a rejected application can be resubmitted"));
        if (restaurants.changeStatus(r.getId(), from, to, null, null, null) == 0)
            throw AppException.conflict("INVALID_STATE", "The application changed, please reload");
        announce("resubmitted", r.getId(), fields("ownerUserId", ownerUserId));
        audit.record(AuditEntry.of("RESTAURANT_STAFF", ownerUserId, "restaurant.resubmitted", ctx)
                .target("restaurant", r.getId())
                .before(fields("status", from))
                .after(fields("status", to)));
        return mine(ownerUserId);
    }

    /** Only an approved restaurant can take orders. */
    public RestaurantView setOpen(UUID ownerUserId, boolean open) {
        owned(ownerUserId);
        if (restaurants.setOpen(ownerUserId, open) == 0)
            throw AppException.conflict("RESTAURANT_NOT_ACTIVE", "Only an approved restaurant can be opened");
        return mine(ownerUserId);
    }

    private void announce(String what, UUID id, java.util.Map<String, Object> payload) {
        outbox.add(
                Topics.RESTAURANTS,
                new DomainEvent("restaurants.restaurant." + what, "restaurant", id.toString(), payload));
    }

    private Restaurant owned(UUID ownerUserId) {
        return restaurants
                .findByOwnerUserId(ownerUserId)
                .orElseThrow(() -> AppException.notFound(
                        "RESTAURANT_NOT_FOUND", "No restaurant is registered for this account"));
    }

    private Restaurant editable(UUID ownerUserId) {
        Restaurant r = owned(ownerUserId);
        if (r.getStatus() == RestaurantStatus.SUSPENDED)
            throw AppException.conflict("RESTAURANT_SUSPENDED", "A suspended restaurant cannot be edited");
        return r;
    }

    private static void apply(Restaurant r, Profile p) {
        if (p.phone != null)
            r.setPhone(Phones.normalizeIndianMobile(p.phone)
                    .orElseThrow(() -> AppException.badRequest(
                            "INVALID_PHONE", "Enter a valid 10-digit Indian mobile number")));
        if (p.name != null) r.setName(p.name);
        if (p.description != null) r.setDescription(p.description.orElse(null));
        if (p.email != null) r.setEmail(p.email.orElse(null));
        if (p.addressLine != null) r.setAddressLine(p.addressLine);
        if (p.landmark != null) r.setLandmark(p.landmark);
        if (p.area != null) r.setArea(p.area);
        if (p.city != null) r.setCity(p.city);
        if (p.pincode != null) r.setPincode(p.pincode);
        if (p.latitude != null) r.setLatitude(p.latitude);
        if (p.longitude != null) r.setLongitude(p.longitude);
        if (p.cuisines != null)
            r.setCuisines(p.cuisines.stream().map(Cuisine::getLabel).toList());
        if (p.isPureVeg != null) r.setPureVeg(p.isPureVeg);
        if (p.prepTimeMinutes != null) r.setPrepTimeMinutes(p.prepTimeMinutes);
    }
}
