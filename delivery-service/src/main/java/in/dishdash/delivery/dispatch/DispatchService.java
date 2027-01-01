package in.dishdash.delivery.dispatch;

import in.dishdash.common.clients.OrderClient;
import in.dishdash.common.clients.OrderClient.Courier;
import in.dishdash.common.geo.Geo;
import in.dishdash.common.paging.Page;
import in.dishdash.delivery.dispatch.DispatchDtos.AvailableJob;
import in.dishdash.delivery.dispatch.DispatchDtos.Job;
import in.dishdash.delivery.dispatch.DispatchDtos.JobsQuery;
import in.dishdash.delivery.partner.Partner;
import in.dishdash.delivery.partner.PartnerRepository;
import in.dishdash.delivery.partner.PartnerService;
import java.time.Clock;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

/**
 * Pull-based dispatch: an approved, online partner sees nearby accepted orders and claims one. Who gets an order, and that a
 * partner has one job at a time, is decided inside order-service in a single transaction, so two partners can never both get
 * the same order. (Offers with timeouts, ranking and bundling come later.)
 */
@Service
@RequiredArgsConstructor
public class DispatchService {
    /** Jobs farther than this from the partner's last position are not shown. */
    static final double MAX_PICKUP_KM = 8;
    /** "Available right now" needs a position this recent. */
    static final Duration AVAILABLE_WITHIN = Duration.ofMinutes(10);

    private static final Limit MOST_PARTNERS = Limit.of(500);
    private static final int MOST_NEARBY = 50;

    private final PartnerService partners;
    private final PartnerRepository repository;
    private final OrderClient orders;
    private final Clock clock;

    public List<AvailableJob> available(UUID userId) {
        Partner me = partners.requireDispatchable(userId);
        return orders.claimable().stream()
                .map(o -> AvailableJob.of(
                        o,
                        Geo.round1(Geo.haversineKm(
                                me.getLastLatitude(),
                                me.getLastLongitude(),
                                o.restaurantLatitude(),
                                o.restaurantLongitude()))))
                .filter(j -> j.distanceToPickupKm() <= MAX_PICKUP_KM)
                .sorted(Comparator.comparingDouble(AvailableJob::distanceToPickupKm))
                .toList();
    }

    public Job claim(UUID userId, UUID orderId) {
        Partner me = partners.requireDispatchable(userId);
        return Job.of(orders.claim(orderId, new Courier(userId, me.getName(), me.getPhone(), me.vehicle())));
    }

    public void release(UUID userId, UUID orderId) {
        partners.mine(userId);
        orders.release(userId, orderId);
    }

    public Page<Job> mine(UUID userId, JobsQuery q) {
        return orders.forCourier(userId, q.scope.name(), q.page, q.pageSize).map(Job::of);
    }

    public Job get(UUID userId, UUID orderId) {
        return Job.of(orders.getForCourier(userId, orderId));
    }

    public Job pickUp(UUID userId, UUID orderId) {
        return Job.of(orders.pickUp(userId, orderId));
    }

    public Job deliver(UUID userId, UUID orderId) {
        return Job.of(orders.deliver(userId, orderId));
    }

    // ── for the other services

    /** The partners who could actually take an order from this point, nearest first. */
    public List<UUID> near(double latitude, double longitude) {
        record Near(UUID userId, double km) {}
        return availablePartners().stream()
                .map(p -> new Near(
                        p.getUserId(),
                        Geo.haversineKm(latitude, longitude, p.getLastLatitude(), p.getLastLongitude())))
                .filter(n -> n.km() <= MAX_PICKUP_KM)
                .sorted(Comparator.comparingDouble(Near::km))
                .limit(MOST_NEARBY)
                .map(Near::userId)
                .toList();
    }

    public int countAvailable() {
        return availablePartners().size();
    }

    private List<Partner> availablePartners() {
        return repository.findAvailable(clock.instant().minus(AVAILABLE_WITHIN), MOST_PARTNERS);
    }
}
