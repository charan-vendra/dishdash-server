package in.dishdash.order.web;

import in.dishdash.common.auth.AdminOnly;
import in.dishdash.common.paging.Page;
import in.dishdash.common.web.QueryParams;
import in.dishdash.order.ops.LiveOpsService;
import in.dishdash.order.ops.LiveOpsService.LiveOps;
import in.dishdash.order.order.OrderDtos.AdminOrdersQuery;
import in.dishdash.order.order.OrderDtos.OrderDetails;
import in.dishdash.order.order.OrderService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Read-only: admins watch orders, they do not move them. */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminOrderController {
    private final OrderService orders;
    private final LiveOpsService ops;

    @AdminOnly("orders.view")
    @GetMapping("/orders")
    Page<OrderDetails> list(@QueryParams AdminOrdersQuery q) {
        return orders.all(q);
    }

    @AdminOnly("orders.view")
    @GetMapping("/orders/{id}")
    OrderDetails get(@PathVariable UUID id) {
        return orders.any(id);
    }

    @AdminOnly("ops.live.view")
    @GetMapping("/ops/live")
    LiveOps live() {
        return ops.live();
    }
}
