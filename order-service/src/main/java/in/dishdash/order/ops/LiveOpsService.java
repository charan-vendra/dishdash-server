package in.dishdash.order.ops;

import in.dishdash.common.clients.DeliveryClient;
import in.dishdash.common.time.Times;
import in.dishdash.order.order.OrderRepository;
import in.dishdash.order.order.OrderRepository.LiveOrder;
import in.dishdash.order.order.OrderRepository.StatusCount;
import in.dishdash.order.order.OrderStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

/** The operations screen: what is running now, and what is stuck. */
@Service
@RequiredArgsConstructor
public class LiveOpsService {
    private static final int SCAN = 1000;
    private static final int SHOWN = 50;

    private final OrderRepository orders;
    private final DeliveryClient delivery;
    private final Clock clock;

    public record Count(OrderStatus status, long count) {}

    public record Stuck(
            UUID id, int number, String restaurantName, OrderStatus status, Attention reason, Instant since) {}

    /**
     * {@code attention} is the 50 longest-waiting; {@code attentionTotal} counts all flagged. The scan is capped, and {@code
     * truncated} says so instead of silently under-reporting.
     */
    public record LiveOps(
            Instant generatedAt,
            int availablePartners,
            List<Count> counts,
            List<Stuck> attention,
            int attentionTotal,
            int scanned,
            boolean truncated) {}

    public LiveOps live() {
        Instant now = Times.now(clock);
        Map<OrderStatus, Long> counted = orders.countByStatus(OrderStatus.LIVE).stream()
                .collect(Collectors.toMap(StatusCount::status, StatusCount::count));
        List<LiveOrder> running = orders.live(OrderStatus.LIVE, Limit.of(SCAN));
        List<Stuck> stuck = running.stream()
                .flatMap(o -> Attention.of(o.status(), o.courierUserId(), o.since(), now).stream()
                        .map(why -> new Stuck(
                                o.id(), o.number(), o.restaurantName(), o.status(), why, o.since())))
                .toList();
        return new LiveOps(
                now,
                delivery.available().count(),
                OrderStatus.LIVE.stream()
                        .map(s -> new Count(s, counted.getOrDefault(s, 0L)))
                        .toList(),
                stuck.stream().limit(SHOWN).toList(),
                stuck.size(),
                running.size(),
                running.size() >= SCAN);
    }
}
