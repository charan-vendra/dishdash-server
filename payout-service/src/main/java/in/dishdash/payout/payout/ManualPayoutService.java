package in.dishdash.payout.payout;

import static in.dishdash.common.audit.AuditEntry.fields;

import in.dishdash.common.audit.Audit;
import in.dishdash.common.audit.AuditEntry;
import in.dishdash.common.crypto.Encryptor;
import in.dishdash.common.error.AppException;
import in.dishdash.common.money.Money;
import in.dishdash.common.time.Times;
import in.dishdash.common.web.RequestContext;
import in.dishdash.payout.account.AccountRepository;
import in.dishdash.payout.account.PayoutAccount;
import in.dishdash.payout.earning.EarningRepository;
import in.dishdash.payout.earning.EarningRepository.OrderCount;
import in.dishdash.payout.payout.PayoutDtos.ManualPayout;
import in.dishdash.payout.payout.PayoutDtos.ManualQueue;
import in.dishdash.payout.payout.PayoutDtos.PaidItem;
import in.dishdash.payout.payout.PayoutDtos.PaidResult;
import in.dishdash.payout.payout.PayoutDtos.PayoutView;
import in.dishdash.payout.provider.ManualPayoutProvider;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** An admin pays by bank or UPI and records it here. */
@Service
@RequiredArgsConstructor
public class ManualPayoutService {
    private static final String MANUAL = ManualPayoutProvider.NAME;
    private static final Limit MOST = Limit.of(500);

    private final PayoutRepository payouts;
    private final EarningRepository earnings;
    private final AccountRepository accounts;
    private final Encryptor encryptor;
    private final Audit audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    /** {@code account} is null if it was removed, which should not happen. */
    private record Entry(Payout payout, PayoutAccount account, long orders) {
        boolean verified() {
            return account != null && account.isVerified();
        }
    }

    /** Oldest first. */
    private List<Entry> waiting() {
        List<Payout> open = payouts.findByStatusAndProviderOrderByCreatedAt(PayoutStatus.PROCESSING, MANUAL, MOST);
        if (open.isEmpty()) return List.of();
        Map<String, PayoutAccount> byOwner =
                accounts.findByBeneficiaryIdIn(open.stream().map(Payout::getBeneficiaryId).toList()).stream()
                        .collect(Collectors.toMap(
                                a -> a.getBeneficiaryType() + ":" + a.getBeneficiaryId(), Function.identity()));
        Map<UUID, Long> orders = earnings.countOrders(open.stream().map(Payout::getId).toList()).stream()
                .collect(Collectors.toMap(OrderCount::payoutId, OrderCount::orders));
        return open.stream()
                .map(p -> new Entry(
                        p,
                        byOwner.get(p.getBeneficiaryType() + ":" + p.getBeneficiaryId()),
                        orders.getOrDefault(p.getId(), 0L)))
                .toList();
    }

    private static String total(List<Entry> entries) {
        return Money.format(
                entries.stream().map(e -> e.payout.getAmount()).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    @Transactional(readOnly = true)
    public ManualQueue queue() {
        List<Entry> all = waiting();
        return new ManualQueue(
                all.stream()
                        .map(e -> {
                            PayoutAccount a = e.account;
                            return new ManualPayout(
                                    PayoutView.of(e.payout),
                                    a == null ? null : a.getHolderName(),
                                    a == null ? null : a.getMethod(),
                                    a == null ? null : a.getAccountLast4(),
                                    a == null ? null : a.getIfsc(),
                                    a == null ? null : a.getUpiId(),
                                    e.verified(),
                                    e.orders);
                        })
                        .toList(),
                all.size(),
                total(all));
    }

    /**
     * Full bank or UPI details for every waiting payout whose account is verified. This is the only place full account
     * numbers leave the system, so the export is recorded in the audit log.
     */
    @Transactional
    public String export(UUID adminId, RequestContext ctx) {
        List<Entry> ready = waiting().stream().filter(Entry::verified).toList();
        audit.record(AuditEntry.admin(adminId, "payout.manual_exported", ctx)
                .target("payout", null)
                .after(fields(
                        "count", ready.size(),
                        "total", total(ready),
                        "payoutIds", ready.stream().map(e -> e.payout.getId()).toList())));
        return ManualCsv.of(ready.stream()
                .map(e -> new ManualCsv.Row(
                        e.payout.getId(),
                        e.payout.getBeneficiaryType(),
                        e.account.getHolderName(),
                        e.account.getMethod(),
                        e.account.getAccountNumberEnc() == null
                                ? null
                                : encryptor.decrypt(e.account.getAccountNumberEnc()),
                        e.account.getIfsc(),
                        e.account.getUpiId(),
                        e.payout.amountText(),
                        e.orders,
                        e.payout.getCreatedAt()))
                .toList());
    }

    /**
     * Each payout is its own step: one that is no longer waiting does not stop the others, and is reported back. One whose
     * account is no longer verified is refused, because the money would go to details nobody has checked.
     */
    public List<PaidResult> markPaid(List<PaidItem> items, UUID adminId, RequestContext ctx) {
        // The same payout twice in one request: the first reference counts.
        Map<UUID, PaidItem> once = items.stream()
                .collect(Collectors.toMap(
                        PaidItem::payoutId, Function.identity(), (a, b) -> a, java.util.LinkedHashMap::new));
        return once.values().stream()
                .map(i -> {
                    String problem = tx.execute(s -> markPaid(i, adminId, ctx));
                    return new PaidResult(i.payoutId(), problem == null, problem);
                })
                .toList();
    }

    /** Null when it was marked, otherwise why not. */
    private String markPaid(PaidItem item, UUID adminId, RequestContext ctx) {
        Payout p = payouts.findById(item.payoutId())
                .filter(x -> MANUAL.equals(x.getProvider()) && x.getStatus() == PayoutStatus.PROCESSING)
                .orElse(null);
        if (p == null) return "NOT_AWAITING_PAYMENT";
        if (accounts.findByBeneficiaryTypeAndBeneficiaryId(p.getBeneficiaryType(), p.getBeneficiaryId())
                .filter(PayoutAccount::isVerified)
                .isEmpty()) return "ACCOUNT_NOT_VERIFIED";
        if (payouts.paid(p.getId(), MANUAL, item.reference(), Times.now(clock)) == 0)
            return "NOT_AWAITING_PAYMENT"; // a parallel request got there first
        audit.record(AuditEntry.admin(adminId, "payout.manual_paid", ctx)
                .target("payout", p.getId())
                .before(fields("status", PayoutStatus.PROCESSING))
                .after(fields(
                        "status", PayoutStatus.PAID, "amount", p.amountText(), "reference", item.reference())));
        return null;
    }

    /** The admin could not pay this one. Its earnings go back and the next daily run tries again. */
    @Transactional
    public void markFailed(UUID payoutId, String reason, UUID adminId, RequestContext ctx) {
        if (payouts.failed(payoutId, MANUAL, reason) == 0)
            throw AppException.conflict(
                    "NOT_AWAITING_PAYMENT", "This payout is not waiting for a manual payment");
        earnings.release(payoutId);
        audit.record(AuditEntry.admin(adminId, "payout.manual_failed", ctx)
                .target("payout", payoutId)
                .before(fields("status", PayoutStatus.PROCESSING))
                .after(fields("status", PayoutStatus.FAILED, "reason", reason)));
    }
}
