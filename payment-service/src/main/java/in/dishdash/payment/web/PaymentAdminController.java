package in.dishdash.payment.web;

import in.dishdash.common.auth.AdminOnly;
import in.dishdash.common.paging.Page;
import in.dishdash.common.web.QueryParams;
import in.dishdash.payment.payment.PaymentAdminService;
import in.dishdash.payment.payment.PaymentDtos.AdminPayment;
import in.dishdash.payment.payment.PaymentDtos.AdminQuery;
import in.dishdash.payment.payment.PaymentDtos.Total;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Read-only. Refunds are automatic; there is no manual refund or reconcile action. */
@RestController
@AdminOnly("payments.view")
@RequestMapping("/api/v1/admin/payments")
@RequiredArgsConstructor
public class PaymentAdminController {
    private final PaymentAdminService payments;

    @GetMapping
    Page<AdminPayment> list(@QueryParams AdminQuery q) {
        return payments.list(q);
    }

    @GetMapping("/summary")
    List<Total> summary() {
        return payments.summary();
    }

    @GetMapping("/{id}")
    AdminPayment get(@PathVariable UUID id) {
        return payments.get(id);
    }
}
