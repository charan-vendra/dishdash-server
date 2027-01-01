package in.dishdash.restaurant.web;

import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.auth.UserTypes;
import in.dishdash.common.web.RequestContext;
import in.dishdash.restaurant.profile.OpeningHours;
import in.dishdash.restaurant.profile.RestaurantDtos.Profile;
import in.dishdash.restaurant.profile.RestaurantDtos.Registering;
import in.dishdash.restaurant.profile.RestaurantDtos.RestaurantView;
import in.dishdash.restaurant.profile.RestaurantDtos.SetHours;
import in.dishdash.restaurant.profile.RestaurantDtos.SetOpen;
import in.dishdash.restaurant.profile.RestaurantService;
import jakarta.validation.Valid;
import jakarta.validation.groups.Default;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in owner's own restaurant. There is deliberately no id in these paths. */
@RestController
@UserTypes(UserType.RESTAURANT_STAFF)
@RequestMapping("/api/v1/restaurant")
@RequiredArgsConstructor
public class RestaurantOwnerController {
    private final RestaurantService restaurants;

    @PostMapping("/profile")
    @ResponseStatus(HttpStatus.CREATED)
    RestaurantView register(
            AuthenticatedUser user,
            @Validated({Default.class, Registering.class}) @RequestBody Profile dto,
            RequestContext ctx) {
        return restaurants.register(user.id(), dto, ctx);
    }

    @GetMapping("/profile")
    RestaurantView get(AuthenticatedUser user) {
        return restaurants.mine(user.id());
    }

    @PatchMapping("/profile")
    RestaurantView update(AuthenticatedUser user, @Valid @RequestBody Profile dto) {
        return restaurants.update(user.id(), dto);
    }

    @PostMapping("/profile/resubmit")
    RestaurantView resubmit(AuthenticatedUser user, RequestContext ctx) {
        return restaurants.resubmit(user.id(), ctx);
    }

    @PutMapping("/hours")
    RestaurantView setHours(AuthenticatedUser user, @Valid @RequestBody SetHours dto) {
        return restaurants.setHours(
                user.id(),
                dto.hours().stream()
                        .map(d -> new OpeningHours(d.dayOfWeek(), d.opensAt(), d.closesAt(), d.isClosed()))
                        .toList());
    }

    @PutMapping("/open")
    RestaurantView setOpen(AuthenticatedUser user, @Valid @RequestBody SetOpen dto) {
        return restaurants.setOpen(user.id(), dto.isOpen());
    }
}
