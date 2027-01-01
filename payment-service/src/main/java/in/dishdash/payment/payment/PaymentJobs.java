package in.dishdash.payment.payment;

import in.dishdash.common.events.OnDomainEvent;
import in.dishdash.common.events.StoredEvent;
import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** What happens without anyone asking. Each job runs on one replica at a time. */
@Component
@RequiredArgsConstructor
public class PaymentJobs {
    private final PaymentService payments;
    private final RefundService refunds;

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT20S")
    @SchedulerLock(name = "payments.expire-unpaid")
    public void expireUnpaid() {
        payments.expireUnpaid();
    }

    @Scheduled(fixedDelayString = "PT5M", initialDelayString = "PT40S")
    @SchedulerLock(name = "payments.retry-refunds")
    public void retryRefunds() {
        refunds.retry();
    }

    /** Banks can take days, so this only asks; it is cheap and safe to repeat. */
    @Scheduled(fixedDelayString = "PT15M", initialDelayString = "PT1M")
    @SchedulerLock(name = "payments.settle-refunds")
    public void settleRefunds() {
        refunds.settle();
    }

    /** A rejected or cancelled order that was paid online is refunded: the only refund case in this release. */
    @OnDomainEvent("orders.order.rejected")
    public void onRejected(StoredEvent e) {
        refunds.forOrder(e.aggregateUuid());
    }

    @OnDomainEvent("orders.order.cancelled")
    public void onCancelled(StoredEvent e) {
        refunds.forOrder(e.aggregateUuid());
    }
}
