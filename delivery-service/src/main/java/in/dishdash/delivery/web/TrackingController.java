package in.dishdash.delivery.web;

import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.auth.UserTypes;
import in.dishdash.delivery.tracking.TrackingService;
import in.dishdash.delivery.tracking.TrackingService.Tracking;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** A customer follows the courier of their own order. */
@RestController
@UserTypes(UserType.CUSTOMER)
@RequiredArgsConstructor
public class TrackingController {
    private final TrackingService tracking;

    @GetMapping("/api/v1/tracking/orders/{orderId}")
    Tracking get(AuthenticatedUser user, @PathVariable UUID orderId) {
        return tracking.forCustomer(user.id(), orderId);
    }
}
