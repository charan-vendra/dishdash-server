package in.dishdash.payout.web;

import in.dishdash.common.auth.AdminOnly;
import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.paging.Page;
import in.dishdash.common.web.QueryParams;
import in.dishdash.common.web.RequestContext;
import in.dishdash.payout.account.AccountDtos;
import in.dishdash.payout.account.AccountDtos.AccountView;
import in.dishdash.payout.account.AccountDtos.Reason;
import in.dishdash.payout.account.AccountService;
import in.dishdash.payout.account.AccountStatus;
import in.dishdash.payout.payout.ManualPayoutService;
import in.dishdash.payout.payout.PayoutDtos.AdminQuery;
import in.dishdash.payout.payout.PayoutDtos.ManualQueue;
import in.dishdash.payout.payout.PayoutDtos.MarkPaid;
import in.dishdash.payout.payout.PayoutDtos.PaidResults;
import in.dishdash.payout.payout.PayoutDtos.PayoutView;
import in.dishdash.payout.payout.PayoutDtos.RunResult;
import in.dishdash.payout.payout.PayoutService;
import jakarta.validation.Valid;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/payouts")
@RequiredArgsConstructor
public class AdminPayoutController {
    private final AccountService accounts;
    private final PayoutService payouts;
    private final ManualPayoutService manual;
    private final Clock clock;

    @AdminOnly("settlements.view")
    @GetMapping("/accounts")
    Page<AccountView> accounts(@QueryParams AccountDtos.AdminQuery q) {
        return accounts.list(q);
    }

    @AdminOnly("settlements.process")
    @PostMapping("/accounts/{id}/verify")
    AccountView verify(@PathVariable UUID id, AuthenticatedUser user, RequestContext ctx) {
        return accounts.review(id, AccountStatus.VERIFIED, null, user.id(), ctx);
    }

    @AdminOnly("settlements.process")
    @PostMapping("/accounts/{id}/reject")
    AccountView reject(
            @PathVariable UUID id, @Valid @RequestBody Reason dto, AuthenticatedUser user, RequestContext ctx) {
        return accounts.review(id, AccountStatus.REJECTED, dto.reason(), user.id(), ctx);
    }

    @AdminOnly("settlements.view")
    @GetMapping
    Page<PayoutView> list(@QueryParams AdminQuery q) {
        return payouts.list(q.status, q.type, null, q);
    }

    /** Runs the daily payout now (it also runs by itself every day). */
    @AdminOnly("settlements.process")
    @PostMapping("/run")
    RunResult run() {
        return payouts.runDaily();
    }

    // ── manual payouts: pay by bank or UPI yourself, then record it here

    @AdminOnly("settlements.view")
    @GetMapping("/manual")
    ManualQueue manualQueue() {
        return manual.queue();
    }

    @AdminOnly("settlements.process")
    @GetMapping("/manual/export")
    ResponseEntity<String> manualExport(AuthenticatedUser user, RequestContext ctx) {
        String csv = manual.export(user.id(), ctx);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType("text/csv; charset=utf-8"))
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"dishdash-payouts-%s.csv\""
                                .formatted(LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC)))
                .body(csv);
    }

    @AdminOnly("settlements.process")
    @PostMapping("/manual/paid")
    PaidResults manualPaid(@Valid @RequestBody MarkPaid dto, AuthenticatedUser user, RequestContext ctx) {
        return new PaidResults(manual.markPaid(dto.items(), user.id(), ctx));
    }

    @AdminOnly("settlements.process")
    @PostMapping("/manual/{id}/failed")
    Map<String, Boolean> manualFailed(
            @PathVariable UUID id, @Valid @RequestBody Reason dto, AuthenticatedUser user, RequestContext ctx) {
        manual.markFailed(id, dto.reason(), user.id(), ctx);
        return Map.of("recorded", true);
    }
}
