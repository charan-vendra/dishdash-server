package in.dishdash.order.order;

import static in.dishdash.common.audit.AuditEntry.fields;

import in.dishdash.common.clients.OrderClient.Courier;
import in.dishdash.common.clients.OrderView;
import in.dishdash.common.error.AppException;
import in.dishdash.common.paging.Page;
import in.dishdash.common.paging.PageQuery;
import in.dishdash.common.time.Times;
import in.dishdash.order.order.OrderDtos.Scope;
import in.dishdash.order.order.OrderRepository.Filter;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What delivery-service does with orders: delivery partners claim them, pick them up and deliver them. */
@Service
@Transactional
@RequiredArgsConstructor
public class OrderDispatch {
    static final int MAX_ACTIVE_JOBS = 1;

    private final OrderRepository orders;
    private final OrderTransitions transitions;
    private final Clock clock;

    /** Accepted by the restaurant, not yet claimed, not yet picked up. */
    @Transactional(readOnly = true)
    public List<OrderView> claimable() {
        return orders
                .findByCourierUserIdIsNullAndStatusInOrderByCreatedAtDesc(OrderStatus.DISPATCHABLE, Limit.of(100))
                .stream()
                .map(OrderDtos::forServices)
                .toList();
    }

    /** One winner per order, and one job at a time per partner, also when they tap twice. */
    public OrderView claim(UUID id, Courier courier) {
        orders.lockClaims(courier.userId().toString());
        if (orders.countByCourierUserIdAndStatusIn(courier.userId(), OrderStatus.COURIER_ACTIVE) >= MAX_ACTIVE_JOBS)
            throw AppException.conflict(
                    "ACTIVE_JOB_EXISTS", "Finish your current delivery before taking another");
        Order o = orders.findById(id)
                .filter(x -> OrderStatus.DISPATCHABLE.contains(x.getStatus()))
                .orElseThrow(() -> AppException.conflict("JOB_NOT_AVAILABLE", "This order is no longer available"));
        if (orders.assignCourier(
                        id,
                        courier.userId(),
                        courier.name(),
                        courier.phone(),
                        courier.vehicle(),
                        Times.now(clock),
                        OrderStatus.DISPATCHABLE)
                == 0)
            throw AppException.conflict("JOB_ALREADY_TAKEN", "Another delivery partner took this order first");
        transitions.announce(o, "courier_assigned", fields(
                "number", o.getNumber(),
                "customerId", o.getCustomerId(),
                "restaurantId", o.getRestaurantId(),
                "courierUserId", courier.userId()));
        return get(courier.userId(), id);
    }

    public void release(UUID courierId, UUID id) {
        if (orders.releaseCourier(id, courierId, OrderStatus.DISPATCHABLE) == 0)
            throw AppException.conflict("INVALID_STATE", "This job can no longer be given up");
    }

    @Transactional(readOnly = true)
    public Page<OrderView> list(UUID courierId, Scope scope, int page, int pageSize) {
        List<OrderStatus> statuses =
                scope == Scope.active ? OrderStatus.COURIER_ACTIVE : List.of(OrderStatus.DELIVERED);
        return Page.of(orders.findAll(
                        OrderRepository.matching(new Filter(null, null, courierId, statuses)),
                        PageQuery.of(page, pageSize).pageable(OrderService.NEWEST_FIRST))
                .map(OrderDtos::forServices));
    }

    @Transactional(readOnly = true)
    public OrderView get(UUID courierId, UUID id) {
        return orders.findById(id)
                .filter(o -> courierId.equals(o.getCourierUserId()))
                .map(OrderDtos::forServices)
                .orElseThrow(OrderTransitions::notFound);
    }

    /** PICKED_UP or DELIVERED. */
    public OrderView move(UUID courierId, UUID id, OrderStatus to) {
        return OrderDtos.forServices(transitions.move(
                id, o -> courierId.equals(o.getCourierUserId()), to, OrderActor.DELIVERY, courierId, null));
    }

    @Transactional(readOnly = true)
    public OrderView any(UUID id) {
        return orders.findById(id).map(OrderDtos::forServices).orElseThrow(OrderTransitions::notFound);
    }
}
