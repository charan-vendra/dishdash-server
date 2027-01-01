package in.dishdash.order.web;

import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.auth.UserTypes;
import in.dishdash.common.clients.RestaurantClient;
import in.dishdash.common.paging.Page;
import in.dishdash.common.web.QueryParams;
import in.dishdash.order.order.OrderDtos.OrderDetails;
import in.dishdash.order.order.OrderDtos.Reason;
import in.dishdash.order.order.OrderDtos.RestaurantOrdersQuery;
import in.dishdash.order.order.OrderService;
import in.dishdash.order.order.OrderStatus;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in owner's incoming orders. Orders of other restaurants answer 404. */
@RestController
@UserTypes(UserType.RESTAURANT_STAFF)
@RequestMapping("/api/v1/restaurant/orders")
@RequiredArgsConstructor
public class RestaurantOrderController {
    private final OrderService orders;
    private final RestaurantClient restaurants;

    @GetMapping
    Page<OrderDetails> list(AuthenticatedUser user, @QueryParams RestaurantOrdersQuery q) {
        return orders.ofRestaurant(restaurantOf(user), q);
    }

    @GetMapping("/{id}")
    OrderDetails get(AuthenticatedUser user, @PathVariable UUID id) {
        return orders.ofRestaurant(restaurantOf(user), id);
    }

    @PostMapping("/{id}/accept")
    OrderDetails accept(AuthenticatedUser user, @PathVariable UUID id) {
        return move(user, id, OrderStatus.ACCEPTED, null);
    }

    @PostMapping("/{id}/reject")
    OrderDetails reject(AuthenticatedUser user, @PathVariable UUID id, @Valid @RequestBody Reason dto) {
        return move(user, id, OrderStatus.REJECTED, dto.reason());
    }

    @PostMapping("/{id}/preparing")
    OrderDetails preparing(AuthenticatedUser user, @PathVariable UUID id) {
        return move(user, id, OrderStatus.PREPARING, null);
    }

    @PostMapping("/{id}/ready")
    OrderDetails ready(AuthenticatedUser user, @PathVariable UUID id) {
        return move(user, id, OrderStatus.READY_FOR_PICKUP, null);
    }

    private OrderDetails move(AuthenticatedUser user, UUID id, OrderStatus to, String reason) {
        return orders.moveByRestaurant(restaurantOf(user), user.id(), id, to, reason);
    }

    private UUID restaurantOf(AuthenticatedUser user) {
        return restaurants.ownedBy(user.id()).restaurantId();
    }
}
