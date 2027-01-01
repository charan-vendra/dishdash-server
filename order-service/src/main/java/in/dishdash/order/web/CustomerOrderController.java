package in.dishdash.order.web;

import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.auth.UserTypes;
import in.dishdash.common.error.AppException;
import in.dishdash.common.money.Phones;
import in.dishdash.common.paging.Page;
import in.dishdash.common.paging.PageQuery;
import in.dishdash.common.web.QueryParams;
import in.dishdash.order.order.OrderDtos.Address;
import in.dishdash.order.order.OrderDtos.OrderDetails;
import in.dishdash.order.order.OrderDtos.PlaceOrder;
import in.dishdash.order.order.OrderDtos.QuoteRequest;
import in.dishdash.order.order.OrderDtos.QuoteView;
import in.dishdash.order.order.OrderService;
import in.dishdash.order.order.PlaceOrderService;
import in.dishdash.order.order.PlaceOrderService.Placed;
import in.dishdash.order.pricing.PricingService;
import in.dishdash.order.pricing.Quote.Wanted;
import jakarta.validation.Valid;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A customer's own orders. */
@RestController
@UserTypes(UserType.CUSTOMER)
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class CustomerOrderController {
    private static final Pattern KEY = Pattern.compile("^[A-Za-z0-9_-]{16,80}$");

    private final OrderService orders;
    private final PlaceOrderService placing;
    private final PricingService pricing;

    /** Prices computed from the current menu. Nothing is saved. */
    @PostMapping("/quote")
    QuoteView quote(@Valid @RequestBody QuoteRequest dto) {
        return QuoteView.of(pricing.quote(
                dto.restaurantId(),
                dto.lines().stream()
                        .map(l -> new Wanted(l.itemId(), l.variantId(), l.addOnIds(), l.quantity()))
                        .toList(),
                dto.latitude(),
                dto.longitude()));
    }

    /** 201 when created; a retry with the same key answers 200 with the same order. */
    @PostMapping
    ResponseEntity<OrderDetails> place(
            AuthenticatedUser user,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody PlaceOrder dto) {
        if (key == null || !KEY.matcher(key).matches())
            throw AppException.badRequest(
                    "IDEMPOTENCY_KEY_REQUIRED",
                    "Send an Idempotency-Key header of 16 to 80 letters, digits, - or _");
        Address a = dto.address();
        String phone = Phones.normalizeIndianMobile(a.contactPhone())
                .orElseThrow(() ->
                        AppException.badRequest("INVALID_PHONE", "Enter a valid 10-digit Indian mobile number"));
        Address to = new Address(
                a.contactName(), phone, a.addressLine(), a.landmark(), a.latitude(), a.longitude());
        Placed p = placing.place(
                user.id(),
                key,
                new PlaceOrder(
                        dto.restaurantId(), dto.lines(), to, dto.paymentMethod(), dto.note(), dto.expectedTotal()));
        return ResponseEntity.status(p.created() ? 201 : 200).body(p.order());
    }

    @GetMapping
    Page<OrderDetails> list(AuthenticatedUser user, @QueryParams PageQuery page) {
        return orders.ofCustomer(user.id(), page);
    }

    @GetMapping("/{id}")
    OrderDetails get(AuthenticatedUser user, @PathVariable UUID id) {
        return orders.ofCustomer(user.id(), id);
    }
}
