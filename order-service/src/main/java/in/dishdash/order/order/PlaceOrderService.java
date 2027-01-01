package in.dishdash.order.order;

import static in.dishdash.common.audit.AuditEntry.fields;

import in.dishdash.common.clients.IdentityClient;
import in.dishdash.common.crypto.Hashes;
import in.dishdash.common.error.AppException;
import in.dishdash.common.time.Times;
import in.dishdash.common.web.DbErrors;
import in.dishdash.order.order.Order.PaymentMethod;
import in.dishdash.order.order.OrderDtos.Address;
import in.dishdash.order.order.OrderDtos.CartLine;
import in.dishdash.order.order.OrderDtos.OrderDetails;
import in.dishdash.order.order.OrderDtos.PlaceOrder;
import in.dishdash.order.pricing.PricingService;
import in.dishdash.order.pricing.PricingService.RestaurantQuote;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Places an order (cash on delivery, or online and awaiting payment). Safe to retry: the same Idempotency-Key with the same
 * request returns the order that was already created; the same key with a DIFFERENT request is refused.
 *
 * <p>The other services are asked before the database transaction starts, so a slow one never holds a connection.
 */
@Service
public class PlaceOrderService {
    private final OrderRepository orders;
    private final OrderTransitions transitions;
    private final PricingService pricing;
    private final IdentityClient identity;
    private final TransactionTemplate tx;
    private final JsonMapper json;
    private final Clock clock;
    private final boolean cashEnabled;

    PlaceOrderService(
            OrderRepository orders,
            OrderTransitions transitions,
            PricingService pricing,
            IdentityClient identity,
            TransactionTemplate tx,
            JsonMapper json,
            Clock clock,
            @Value("${dishdash.orders.cash-on-delivery-enabled}") boolean cashEnabled) {
        this.orders = orders;
        this.transitions = transitions;
        this.pricing = pricing;
        this.identity = identity;
        this.tx = tx;
        this.json = json;
        this.clock = clock;
        this.cashEnabled = cashEnabled;
    }

    public record Placed(OrderDetails order, boolean created) {}

    /** {@code dto} with the phone number already normalised. */
    public Placed place(UUID customerId, String key, PlaceOrder dto) {
        String hash = Hashes.sha256Hex(json.writeValueAsString(dto));
        Optional<OrderDetails> replay = replay(customerId, key, hash);
        if (replay.isPresent()) return new Placed(replay.get(), false);

        if (dto.paymentMethod() == PaymentMethod.COD && !cashEnabled)
            throw AppException.badRequest(
                    "CASH_ON_DELIVERY_UNAVAILABLE", "Cash on delivery is not available. Please pay online.");
        // Tokens outlive suspension by up to 15 minutes (D-16); ordering is a sensitive action, so check live.
        if (!identity.user(customerId).active())
            throw AppException.forbidden("ACCOUNT_SUSPENDED", "This account cannot place orders");

        Address to = dto.address();
        RestaurantQuote quote = pricing.quote(
                dto.restaurantId(),
                dto.lines().stream().map(CartLine::wanted).toList(),
                to.latitude(),
                to.longitude());
        if (dto.expectedTotal() != null && !dto.expectedTotal().equals(quote.total()))
            throw AppException.conflict(
                    "PRICE_CHANGED",
                    "Prices changed since you last looked. Please review the new total.",
                    fields("quote", quote));

        try {
            UUID id = tx.execute(s -> create(customerId, key, hash, dto, quote));
            return new Placed(details(id), true);
        } catch (DataIntegrityViolationException e) {
            // A parallel retry with the same key committed first: return its order instead of failing.
            if (DbErrors.isUniqueViolation(e)) {
                Optional<OrderDetails> winner = replay(customerId, key, hash);
                if (winner.isPresent()) return new Placed(winner.get(), false);
            }
            throw e;
        }
    }

    private UUID create(UUID customerId, String key, String hash, PlaceOrder dto, RestaurantQuote q) {
        boolean online = dto.paymentMethod() == PaymentMethod.ONLINE;
        Address to = dto.address();
        Order order = Order.builder()
                .customerId(customerId)
                .restaurantId(q.restaurant().id())
                .restaurantName(q.restaurant().name())
                .restaurantAddress(q.restaurant().address())
                .restaurantPhone(q.restaurant().phone())
                .restaurantLatitude(q.restaurant().latitude())
                .restaurantLongitude(q.restaurant().longitude())
                // Online orders wait for the gateway's verdict; the restaurant must never see an unpaid one.
                .status(online ? OrderStatus.PENDING_PAYMENT : OrderStatus.PLACED)
                .paymentMethod(dto.paymentMethod())
                .subtotal(new BigDecimal(q.subtotal()))
                .deliveryFee(new BigDecimal(q.deliveryFee()))
                .platformFee(new BigDecimal(q.platformFee()))
                .tax(new BigDecimal(q.tax()))
                .total(new BigDecimal(q.total()))
                .contactName(to.contactName())
                .contactPhone(to.contactPhone())
                .addressLine(to.addressLine())
                .landmark(to.landmark())
                .latitude(to.latitude())
                .longitude(to.longitude())
                .distanceKm(q.distanceKm())
                .note(dto.note())
                .createdAt(Times.now(clock))
                .items(new ArrayList<>(q.lines().stream()
                        .map(l -> new OrderItem(
                                l.itemId(),
                                l.name(),
                                l.variantName(),
                                l.foodType(),
                                l.quantity(),
                                new BigDecimal(l.unitPrice()),
                                l.addOns().stream()
                                        .map(a -> new OrderItem.AddOn(a.name(), a.price()))
                                        .toList(),
                                new BigDecimal(l.lineTotal())))
                        .toList()))
                .build();
        orders.saveAndFlush(order);
        transitions.remember(order.getId(), null, order.getStatus(), OrderActor.CUSTOMER, customerId, null);
        orders.saveIdempotent(customerId, key, hash, order.getId());
        if (!online) transitions.announcePlaced(order);
        return order.getId();
    }

    private Optional<OrderDetails> replay(UUID customerId, String key, String hash) {
        return orders.findIdempotent(customerId, key).map(stored -> {
            String[] hashAndOrder = stored.split(" ");
            if (!hashAndOrder[0].equals(hash))
                throw AppException.conflict(
                        "IDEMPOTENCY_KEY_REUSED", "This Idempotency-Key was already used for a different order");
            return details(UUID.fromString(hashAndOrder[1]));
        });
    }

    private OrderDetails details(UUID id) {
        return tx.execute(s -> OrderDetails.of(orders.findById(id).orElseThrow()));
    }
}
