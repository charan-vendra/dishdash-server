package in.dishdash.common.clients;

import in.dishdash.common.error.AppException;
import in.dishdash.common.paging.Page;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

/** What other services may do with orders. Every state change here is safe to repeat. */
@FeignClient(name = "order-service", contextId = "orders")
public interface OrderClient {
    enum Settlement {
        /** The order moved. */
        APPLIED,
        /** It already reflects this verdict (a repeated callback). */
        ALREADY,
        /** It no longer waits for payment, so a successful payment then needs a refund. */
        NOT_PAYABLE
    }

    record SettleRequest(boolean paid, String reason) {}

    record SettleResult(Settlement result) {}

    record Courier(UUID userId, String name, String phone, String vehicle) {}

    @GetMapping("/internal/orders/{id}")
    OrderView get(@PathVariable("id") UUID id);

    default Optional<OrderView> find(UUID id) {
        try {
            return Optional.of(get(id));
        } catch (AppException e) {
            if (e.status() == 404) return Optional.empty();
            throw e;
        }
    }

    // ── payments
    @PostMapping("/internal/orders/{id}/settle-payment")
    SettleResult settlePayment(@PathVariable("id") UUID id, @RequestBody SettleRequest body);

    @GetMapping("/internal/orders/stale-pending-payment")
    List<OrderView> stalePendingPayment(@RequestParam("before") Instant before, @RequestParam("limit") int limit);

    @PostMapping("/internal/orders/{id}/begin-refund")
    void beginRefund(@PathVariable("id") UUID id);

    @PostMapping("/internal/orders/{id}/finish-refund")
    void finishRefund(@PathVariable("id") UUID id);

    // ── delivery
    @GetMapping("/internal/orders/claimable")
    List<OrderView> claimable();

    @PostMapping("/internal/orders/{id}/claim")
    OrderView claim(@PathVariable("id") UUID id, @RequestBody Courier courier);

    @PostMapping("/internal/couriers/{courierId}/orders/{id}/release")
    void release(@PathVariable("courierId") UUID courierId, @PathVariable("id") UUID id);

    @GetMapping("/internal/couriers/{courierId}/orders")
    Page<OrderView> forCourier(
            @PathVariable("courierId") UUID courierId,
            @RequestParam("scope") String scope,
            @RequestParam("page") int page,
            @RequestParam("pageSize") int pageSize);

    @GetMapping("/internal/couriers/{courierId}/orders/{id}")
    OrderView getForCourier(@PathVariable("courierId") UUID courierId, @PathVariable("id") UUID id);

    @PostMapping("/internal/couriers/{courierId}/orders/{id}/pickup")
    OrderView pickUp(@PathVariable("courierId") UUID courierId, @PathVariable("id") UUID id);

    @PostMapping("/internal/couriers/{courierId}/orders/{id}/deliver")
    OrderView deliver(@PathVariable("courierId") UUID courierId, @PathVariable("id") UUID id);
}
