package in.dishdash.payout.payout;

import in.dishdash.common.crypto.Encryptor;
import in.dishdash.common.money.Money;
import in.dishdash.common.paging.Page;
import in.dishdash.common.paging.PageQuery;
import in.dishdash.common.time.Times;
import in.dishdash.payout.PayoutProperties;
import in.dishdash.payout.account.AccountRepository;
import in.dishdash.payout.account.BeneficiaryType;
import in.dishdash.payout.account.PayoutAccount;
import in.dishdash.payout.earning.Earning;
import in.dishdash.payout.earning.EarningRepository;
import in.dishdash.payout.payout.PayoutDtos.PayoutView;
import in.dishdash.payout.payout.PayoutDtos.RunResult;
import in.dishdash.payout.payout.PayoutDtos.Summary;
import in.dishdash.payout.provider.ManualPayoutProvider;
import in.dishdash.payout.provider.PayoutProvider;
import in.dishdash.payout.provider.PayoutProvider.Answer;
import in.dishdash.payout.provider.PayoutProvider.Status;
import in.dishdash.payout.provider.PayoutProvider.Transfer;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
@RequiredArgsConstructor
public class PayoutService {
    private final PayoutRepository payouts;
    private final EarningRepository earnings;
    private final AccountRepository accounts;
    private final PayoutProvider provider;
    private final PayoutProperties settings;
    private final Encryptor encryptor;
    private final TransactionTemplate tx;
    private final Clock clock;

    public Summary summary(BeneficiaryType type, UUID id) {
        return new Summary(
                Money.format(earnings.owed(type, id)),
                Money.format(payouts.total(type, id, PayoutStatus.PROCESSING)),
                Money.format(payouts.total(type, id, PayoutStatus.PAID)),
                Money.format(settings.minimum(type)));
    }

    /** Null filters match everything. */
    public Page<PayoutView> list(PayoutStatus status, BeneficiaryType type, UUID beneficiaryId, PageQuery page) {
        return Page.of(payouts.findAll(
                        PayoutRepository.matching(status, type, beneficiaryId),
                        page.pageable(Sort.by(Sort.Direction.DESC, "createdAt")))
                .map(PayoutView::of));
    }

    // ── the daily run

    /** 02:00 India time, after the previous evening's orders are all delivered. */
    @Scheduled(cron = "0 0 2 * * *", zone = "Asia/Kolkata")
    @SchedulerLock(name = "payouts.run-daily", lockAtLeastFor = "PT1M", lockAtMostFor = "PT1H")
    public void daily() {
        RunResult r = runDaily();
        log.info("Daily payouts: {} started, {} skipped", r.started(), r.skipped());
    }

    /**
     * Pays everyone whose owed earnings reached their minimum and whose account an admin has verified. Smaller balances
     * carry over. Each one is handled on its own, so one failure never blocks the rest.
     */
    public RunResult runDaily() {
        int started = 0;
        int skipped = 0;
        for (BeneficiaryType type : BeneficiaryType.values()) {
            for (UUID id : earnings.owingAtLeast(type, settings.minimum(type))) {
                try {
                    if (!canBePaid(type, id)) {
                        skipped++;
                        continue;
                    }
                    Payout p = tx.execute(s -> start(type, id));
                    if (p == null) continue;
                    started++;
                    submit(p);
                } catch (RuntimeException e) {
                    log.error("Payout for {} {} failed: {}", type, id, e.getMessage());
                }
            }
        }
        return new RunResult(started, skipped);
    }

    private boolean canBePaid(BeneficiaryType type, UUID id) {
        boolean verified = accounts.findByBeneficiaryTypeAndBeneficiaryId(type, id)
                .filter(PayoutAccount::isVerified)
                .isPresent();
        // Manual payouts wait for a person: do not pile a second one on top of one nobody has paid yet.
        return verified
                && !(ManualPayoutProvider.NAME.equals(provider.name())
                        && payouts.existsByBeneficiaryTypeAndBeneficiaryIdAndProviderAndStatus(
                                type, id, ManualPayoutProvider.NAME, PayoutStatus.PROCESSING));
    }

    /** Bundles everything still owed into one new payout. Null if a parallel run just did. */
    private Payout start(BeneficiaryType type, UUID id) {
        List<Earning> owed = earnings.lockOwed(type, id);
        BigDecimal total = owed.stream().map(Earning::getNet).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.signum() <= 0) return null;
        Payout p = payouts.saveAndFlush(new Payout(type, id, total, provider.name()));
        if (earnings.claim(p.getId(), owed.stream().map(Earning::getId).toList()) != owed.size())
            throw new IllegalStateException("Earnings changed while the payout was being prepared");
        return p;
    }

    /**
     * Sends one payout. If the provider cannot be reached the transfer is NOT repeated (it may have gone through): the payout
     * stays PROCESSING, and {@link #reconcile} reads its real state from the provider.
     */
    private void submit(Payout p) {
        PayoutAccount a = accounts.findByBeneficiaryTypeAndBeneficiaryId(p.getBeneficiaryType(), p.getBeneficiaryId())
                .filter(PayoutAccount::isVerified)
                .orElse(null);
        if (a == null) {
            fail(p, "Payout account is not verified");
            return;
        }
        Transfer transfer = new Transfer(
                p.getId(),
                p.amountText(),
                a.getHolderName(),
                a.getMethod(),
                a.getAccountNumberEnc() == null ? null : encryptor.decrypt(a.getAccountNumberEnc()),
                a.getIfsc(),
                a.getUpiId());
        Answer r;
        try {
            r = provider.transfer(transfer);
        } catch (RuntimeException e) {
            log.error("Could not confirm payout {} was sent: {}. It stays PROCESSING.", p.getId(), e.getMessage());
            return;
        }
        if (r.accepted()) payouts.submitted(p.getId(), Times.now(clock));
        else fail(p, "Refused by the payout provider: " + r.message());
    }

    // ── what really happened

    @Scheduled(fixedDelayString = "PT10M", initialDelayString = "PT1M")
    @SchedulerLock(name = "payouts.reconcile")
    public void reconcileOpen() {
        reconcile();
    }

    /** Reads every unfinished payout's real state from the provider. Safe to repeat. */
    public int reconcile() {
        // Only this provider's: a manual payout left over from before a switch to PayU is not PayU's to read.
        List<Payout> open = payouts.findByStatusAndProviderOrderByCreatedAt(
                PayoutStatus.PROCESSING, provider.name(), Limit.of(100));
        open.forEach(this::reconcile);
        return open.size();
    }

    private void reconcile(Payout p) {
        try {
            Status r = provider.fetchStatus(p.getId());
            switch (r.state()) {
                case SUCCESS -> payouts.paid(p.getId(), p.getProvider(), r.bankReference(), Times.now(clock));
                case FAILED -> fail(p, or(r.message(), "Transfer failed"));
                case REVERSED -> reverse(p, or(r.message(), "Reversed by the bank"));
                case PENDING -> {}
            }
        } catch (RuntimeException e) {
            log.warn("Could not read payout {} from the provider: {}", p.getId(), e.getMessage());
        }
    }

    /** Its earnings are owed again. */
    private void fail(Payout p, String reason) {
        tx.executeWithoutResult(s -> {
            if (payouts.failed(p.getId(), p.getProvider(), reason) == 1) earnings.release(p.getId());
        });
    }

    /** The bank sent the money back: pay again, but only after an admin re-verifies the account. */
    private void reverse(Payout p, String reason) {
        tx.executeWithoutResult(s -> {
            if (payouts.reversed(p.getId(), reason, Times.now(clock)) == 0) return;
            earnings.release(p.getId());
            accounts.sendBack(
                    p.getBeneficiaryType(),
                    p.getBeneficiaryId(),
                    "The last transfer was returned by the bank. Check the account details.");
        });
    }

    /** A webhook has no signature we can check, so it only tells us WHICH payout to ask the provider about. */
    public void handleWebhook(Map<String, ?> body) {
        provider.payoutIdFromWebhook(body)
                .flatMap(payouts::findById)
                .filter(p -> p.getProvider().equals(provider.name()))
                .ifPresent(this::reconcile);
    }

    private static String or(String s, String otherwise) {
        return s == null || s.isEmpty() ? otherwise : s;
    }
}
