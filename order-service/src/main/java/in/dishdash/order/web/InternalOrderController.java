package in.dishdash.order.web;

import in.dishdash.common.clients.OrderClient.Courier;
import in.dishdash.common.clients.OrderClient.SettleRequest;
import in.dishdash.common.clients.OrderClient.SettleResult;
import in.dishdash.common.clients.OrderView;
import in.dishdash.common.paging.Page;
import in.dishdash.order.order.OrderDispatch;
import in.dishdash.order.order.OrderDtos.Scope;
import in.dishdash.order.order.OrderPayments;
import in.dishdash.order.order.OrderStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** For the other services: see OrderClient. */
@RestController
@RequestMapping("/internal")
@RequiredArgsConstructor
public class InternalOrderController {
    private final OrderPayments payments;
    private final OrderDispatch dispatch;

    @GetMapping("/orders/{id}")
    OrderView get(@PathVariable UUID id) {
        return dispatch.any(id);
    }

    @PostMapping("/orders/{id}/settle-payment")
    SettleResult settle(@PathVariable UUID id, @RequestBody SettleRequest body) {
        return new SettleResult(payments.settle(id, body.paid(), body.reason()));
    }

    @GetMapping("/orders/stale-pending-payment")
    List<OrderView> stale(@RequestParam Instant before, @RequestParam int limit) {
        return payments.stalePendingPayment(before, limit);
    }

    @PostMapping("/orders/{id}/begin-refund")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void beginRefund(@PathVariable UUID id) {
        payments.beginRefund(id);
    }

    @PostMapping("/orders/{id}/finish-refund")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void finishRefund(@PathVariable UUID id) {
        payments.finishRefund(id);
    }

    @GetMapping("/orders/claimable")
    List<OrderView> claimable() {
        return dispatch.claimable();
    }

    @PostMapping("/orders/{id}/claim")
    OrderView claim(@PathVariable UUID id, @RequestBody Courier courier) {
        return dispatch.claim(id, courier);
    }

    @GetMapping("/couriers/{courierId}/orders")
    Page<OrderView> forCourier(
            @PathVariable UUID courierId,
            @RequestParam Scope scope,
            @RequestParam int page,
            @RequestParam int pageSize) {
        return dispatch.list(courierId, scope, page, pageSize);
    }

    @GetMapping("/couriers/{courierId}/orders/{id}")
    OrderView getForCourier(@PathVariable UUID courierId, @PathVariable UUID id) {
        return dispatch.get(courierId, id);
    }

    @PostMapping("/couriers/{courierId}/orders/{id}/release")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void release(@PathVariable UUID courierId, @PathVariable UUID id) {
        dispatch.release(courierId, id);
    }

    @PostMapping("/couriers/{courierId}/orders/{id}/pickup")
    OrderView pickUp(@PathVariable UUID courierId, @PathVariable UUID id) {
        return dispatch.move(courierId, id, OrderStatus.PICKED_UP);
    }

    @PostMapping("/couriers/{courierId}/orders/{id}/deliver")
    OrderView deliver(@PathVariable UUID courierId, @PathVariable UUID id) {
        return dispatch.move(courierId, id, OrderStatus.DELIVERED);
    }
}
