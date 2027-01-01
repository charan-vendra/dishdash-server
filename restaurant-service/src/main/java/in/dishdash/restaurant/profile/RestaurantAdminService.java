package in.dishdash.restaurant.profile;

import static in.dishdash.common.audit.AuditEntry.fields;

import in.dishdash.common.audit.Audit;
import in.dishdash.common.audit.AuditEntry;
import in.dishdash.common.error.AppException;
import in.dishdash.common.events.DomainEvent;
import in.dishdash.common.events.OutboxService;
import in.dishdash.common.events.Topics;
import in.dishdash.common.paging.Page;
import in.dishdash.common.paging.PageQuery;
import in.dishdash.common.time.Times;
import in.dishdash.common.web.RequestContext;
import in.dishdash.restaurant.profile.RestaurantDtos.RestaurantView;
import in.dishdash.restaurant.profile.RestaurantStatus.Action;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Back-office actions. The controller checks the permission; every change is audited. */
@Service
@RequiredArgsConstructor
public class RestaurantAdminService {
    private final RestaurantRepository restaurants;
    private final OutboxService outbox;
    private final Audit audit;
    private final Clock clock;

    @Transactional(readOnly = true)
    public Page<RestaurantView> list(RestaurantStatus status, String q, PageQuery page) {
        return Page.of(restaurants
                .findAll(
                        RestaurantRepository.matching(new RestaurantRepository.Filter(status, q, null, false)),
                        page.pageable(Sort.by(Sort.Direction.DESC, "createdAt")))
                .map(RestaurantView::of));
    }

    @Transactional(readOnly = true)
    public RestaurantView get(UUID id) {
        return RestaurantView.of(find(id));
    }

    /** The change, its audit entry and the event are committed together. */
    @Transactional
    public RestaurantView act(Action action, UUID id, UUID adminId, String reason, RequestContext ctx) {
        Restaurant r = find(id);
        RestaurantStatus from = r.getStatus();
        UUID owner = r.getOwnerUserId();
        RestaurantStatus to = from.after(action)
                .orElseThrow(() -> AppException.conflict(
                        "INVALID_STATE",
                        "Cannot %s a restaurant that is %s"
                                .formatted(action.name().toLowerCase(Locale.ROOT), from)));
        if (restaurants.changeStatus(id, from, to, reason, adminId, Times.now(clock)) == 0)
            throw AppException.conflict(
                    "INVALID_STATE", "The restaurant was changed by someone else, please reload");
        audit.record(AuditEntry.admin(adminId, "restaurant." + action.done, ctx)
                .target("restaurant", id)
                .before(fields("status", from))
                .after(fields("status", to, "reason", reason)));
        outbox.add(
                Topics.RESTAURANTS,
                new DomainEvent(
                        "restaurants.restaurant." + action.done,
                        "restaurant",
                        id.toString(),
                        fields("ownerUserId", owner, "reason", reason)));
        return RestaurantView.of(find(id));
    }

    private Restaurant find(UUID id) {
        return restaurants
                .findById(id)
                .orElseThrow(() -> AppException.notFound("RESTAURANT_NOT_FOUND", "Restaurant not found"));
    }
}
