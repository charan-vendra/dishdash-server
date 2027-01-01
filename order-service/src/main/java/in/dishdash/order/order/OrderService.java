package in.dishdash.order.order;

import in.dishdash.common.paging.Page;
import in.dishdash.common.paging.PageQuery;
import in.dishdash.order.order.OrderDtos.AdminOrdersQuery;
import in.dishdash.order.order.OrderDtos.OrderDetails;
import in.dishdash.order.order.OrderDtos.RestaurantOrdersQuery;
import in.dishdash.order.order.OrderDtos.Scope;
import in.dishdash.order.order.OrderRepository.Filter;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Orders as customers, restaurants and admins see and move them. */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class OrderService {
    static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt");

    private final OrderRepository orders;
    private final OrderTransitions transitions;

    public Page<OrderDetails> ofCustomer(UUID customerId, PageQuery page) {
        return list(new Filter(customerId, null, null, null), page);
    }

    /** The same 404 for "does not exist" and "not yours": ids must not reveal other customers' orders. */
    public OrderDetails ofCustomer(UUID customerId, UUID id) {
        return get(id, o -> o.getCustomerId().equals(customerId));
    }

    public Page<OrderDetails> ofRestaurant(UUID restaurantId, RestaurantOrdersQuery q) {
        return list(
                new Filter(
                        null,
                        restaurantId,
                        null,
                        q.scope == Scope.history
                                ? OrderStatus.HISTORY_FOR_RESTAURANT
                                : OrderStatus.ACTIVE_FOR_RESTAURANT),
                q);
    }

    public OrderDetails ofRestaurant(UUID restaurantId, UUID id) {
        return get(id, o -> o.getRestaurantId().equals(restaurantId));
    }

    @Transactional
    public OrderDetails moveByRestaurant(
            UUID restaurantId, UUID ownerUserId, UUID id, OrderStatus to, String reason) {
        return OrderDetails.of(transitions.move(
                id, o -> o.getRestaurantId().equals(restaurantId), to, OrderActor.RESTAURANT, ownerUserId, reason));
    }

    public Page<OrderDetails> all(AdminOrdersQuery q) {
        return list(new Filter(q.customerId, q.restaurantId, null, q.status == null ? null : List.of(q.status)), q);
    }

    public OrderDetails any(UUID id) {
        return get(id, o -> true);
    }

    private OrderDetails get(UUID id, Predicate<Order> visible) {
        return orders.findById(id).filter(visible).map(OrderDetails::of).orElseThrow(OrderTransitions::notFound);
    }

    private Page<OrderDetails> list(Filter filter, PageQuery page) {
        return Page.of(orders.findAll(OrderRepository.matching(filter), page.pageable(NEWEST_FIRST))
                .map(OrderDetails::of));
    }
}
