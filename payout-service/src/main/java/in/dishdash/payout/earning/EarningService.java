package in.dishdash.payout.earning;

import in.dishdash.common.clients.OrderClient;
import in.dishdash.common.clients.OrderView;
import in.dishdash.common.events.OnDomainEvent;
import in.dishdash.common.events.StoredEvent;
import in.dishdash.common.money.Money;
import in.dishdash.common.paging.Page;
import in.dishdash.common.paging.PageQuery;
import in.dishdash.payout.PayoutProperties;
import in.dishdash.payout.account.BeneficiaryType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The ledger: what each delivered order earns for the restaurant and for the delivery partner. */
@Service
@RequiredArgsConstructor
public class EarningService {
    /** {@code inPayout}: true once this earning is part of a payout. */
    public record EarningView(
            UUID id,
            UUID orderId,
            int orderNumber,
            String gross,
            String commissionPercent,
            String commission,
            String net,
            boolean inPayout,
            Instant createdAt) {
        static EarningView of(Earning e) {
            return new EarningView(
                    e.getId(),
                    e.getOrderId(),
                    e.getOrderNumber(),
                    Money.format(e.getGross()),
                    Money.format(e.getCommissionPercent()),
                    Money.format(e.getCommission()),
                    Money.format(e.getNet()),
                    e.getPayoutId() != null,
                    e.getCreatedAt());
        }
    }

    private final EarningRepository earnings;
    private final OrderClient orders;
    private final PayoutProperties settings;

    /**
     * The restaurant earns its food total and the delivery partner the delivery fee, each minus its commission. Delivered at
     * least once, so safe to repeat.
     */
    @OnDomainEvent("orders.order.delivered")
    public void onDelivered(StoredEvent e) {
        OrderView o = orders.find(e.aggregateUuid()).orElse(null);
        if (o == null || !"DELIVERED".equals(o.status())) return;
        add(o, BeneficiaryType.RESTAURANT, o.restaurantId(), o.subtotal(), settings.restaurantCommissionPercent());
        if (o.courierUserId() != null && new BigDecimal(o.deliveryFee()).signum() > 0)
            add(o, BeneficiaryType.COURIER, o.courierUserId(), o.deliveryFee(), settings.deliveryCommissionPercent());
    }

    private void add(OrderView o, BeneficiaryType type, UUID beneficiaryId, String gross, BigDecimal percent) {
        // The unique index is the real guard; this only keeps an ordinary repeat from being an error.
        if (earnings.existsByOrderIdAndBeneficiaryType(o.id(), type)) return;
        earnings.save(new Earning(o.id(), o.number(), type, beneficiaryId, percent, Split.of(gross, percent)));
    }

    @Transactional(readOnly = true)
    public Page<EarningView> list(BeneficiaryType type, UUID beneficiaryId, PageQuery page) {
        return Page.of(earnings.findByBeneficiaryTypeAndBeneficiaryId(
                        type, beneficiaryId, page.pageable(Sort.by(Sort.Direction.DESC, "createdAt")))
                .map(EarningView::of));
    }
}
