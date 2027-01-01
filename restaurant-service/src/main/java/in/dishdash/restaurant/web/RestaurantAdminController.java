package in.dishdash.restaurant.web;

import in.dishdash.common.auth.AdminOnly;
import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.paging.Page;
import in.dishdash.common.web.QueryParams;
import in.dishdash.common.web.RequestContext;
import in.dishdash.restaurant.profile.RestaurantAdminService;
import in.dishdash.restaurant.profile.RestaurantDtos.AdminQuery;
import in.dishdash.restaurant.profile.RestaurantDtos.Reason;
import in.dishdash.restaurant.profile.RestaurantDtos.RestaurantView;
import in.dishdash.restaurant.profile.RestaurantStatus.Action;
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
@RequestMapping("/api/v1/admin/restaurants")
@RequiredArgsConstructor
public class RestaurantAdminController {
    private final RestaurantAdminService admin;

    @AdminOnly("restaurants.view")
    @GetMapping
    Page<RestaurantView> list(@QueryParams AdminQuery q) {
        return admin.list(q.status, q.q, q);
    }

    @AdminOnly("restaurants.view")
    @GetMapping("/{id}")
    RestaurantView get(@PathVariable UUID id) {
        return admin.get(id);
    }

    @AdminOnly("restaurants.verify")
    @PostMapping("/{id}/approve")
    RestaurantView approve(@PathVariable UUID id, AuthenticatedUser user, RequestContext ctx) {
        return admin.act(Action.APPROVE, id, user.id(), null, ctx);
    }

    @AdminOnly("restaurants.verify")
    @PostMapping("/{id}/reject")
    RestaurantView reject(
            @PathVariable UUID id, @Valid @RequestBody Reason dto, AuthenticatedUser user, RequestContext ctx) {
        return admin.act(Action.REJECT, id, user.id(), dto.reason(), ctx);
    }

    @AdminOnly("restaurants.suspend")
    @PostMapping("/{id}/suspend")
    RestaurantView suspend(
            @PathVariable UUID id, @Valid @RequestBody Reason dto, AuthenticatedUser user, RequestContext ctx) {
        return admin.act(Action.SUSPEND, id, user.id(), dto.reason(), ctx);
    }

    @AdminOnly("restaurants.suspend")
    @PostMapping("/{id}/reactivate")
    RestaurantView reactivate(@PathVariable UUID id, AuthenticatedUser user, RequestContext ctx) {
        return admin.act(Action.REACTIVATE, id, user.id(), null, ctx);
    }
}
