package in.dishdash.payment.web;

import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.auth.UserTypes;
import in.dishdash.common.web.RequestContext;
import in.dishdash.payment.payment.PaymentDtos.PaymentView;
import in.dishdash.payment.payment.PaymentService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A customer paying for their own online order. */
@RestController
@UserTypes(UserType.CUSTOMER)
@RequestMapping("/api/v1/payments/orders/{orderId}")
@RequiredArgsConstructor
public class PaymentController {
    private final PaymentService payments;

    @PostMapping("/start")
    PaymentView start(AuthenticatedUser user, @PathVariable UUID orderId, RequestContext ctx) {
        return payments.start(user.id(), orderId, ctx);
    }

    @GetMapping
    PaymentView get(AuthenticatedUser user, @PathVariable UUID orderId) {
        return payments.forOrder(user.id(), orderId);
    }

    /** DEVELOPMENT ONLY: plays the gateway. 404 when a real gateway is configured. */
    @PostMapping("/simulate/success")
    PaymentView simulateSuccess(AuthenticatedUser user, @PathVariable UUID orderId) {
        return payments.simulate(user.id(), orderId, true);
    }

    /** DEVELOPMENT ONLY. */
    @PostMapping("/simulate/failure")
    PaymentView simulateFailure(AuthenticatedUser user, @PathVariable UUID orderId) {
        return payments.simulate(user.id(), orderId, false);
    }
}
