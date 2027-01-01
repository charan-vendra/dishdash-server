package in.dishdash.payout.web;

import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.paging.Page;
import in.dishdash.common.paging.PageQuery;
import in.dishdash.common.web.QueryParams;
import in.dishdash.payout.account.AccountDtos.AccountInput;
import in.dishdash.payout.account.AccountDtos.AccountView;
import in.dishdash.payout.account.AccountService;
import in.dishdash.payout.account.BeneficiaryType;
import in.dishdash.payout.earning.EarningService;
import in.dishdash.payout.earning.EarningService.EarningView;
import in.dishdash.payout.payout.PayoutDtos.PayoutView;
import in.dishdash.payout.payout.PayoutDtos.Summary;
import in.dishdash.payout.payout.PayoutService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

/** The same operations for restaurants and delivery partners; they differ only in "who am I paid as". */
@RequiredArgsConstructor
abstract class BeneficiaryController {
    private final BeneficiaryType type;
    private final AccountService accounts;
    private final EarningService earnings;
    private final PayoutService payouts;

    abstract UUID beneficiary(AuthenticatedUser user);

    @GetMapping("/account")
    AccountView account(AuthenticatedUser user) {
        return accounts.get(type, beneficiary(user));
    }

    /** An admin verifies it before any payout. */
    @PutMapping("/account")
    AccountView saveAccount(AuthenticatedUser user, @Valid @RequestBody AccountInput dto) {
        return accounts.save(type, beneficiary(user), dto);
    }

    @GetMapping("/summary")
    Summary summary(AuthenticatedUser user) {
        return payouts.summary(type, beneficiary(user));
    }

    @GetMapping("/earnings")
    Page<EarningView> earnings(AuthenticatedUser user, @QueryParams PageQuery page) {
        return earnings.list(type, beneficiary(user), page);
    }

    @GetMapping("/history")
    Page<PayoutView> history(AuthenticatedUser user, @QueryParams PageQuery page) {
        return payouts.list(null, type, beneficiary(user), page);
    }
}
