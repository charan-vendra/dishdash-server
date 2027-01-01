package in.dishdash.payout.web;

import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.auth.UserTypes;
import in.dishdash.payout.account.AccountService;
import in.dishdash.payout.account.BeneficiaryType;
import in.dishdash.payout.earning.EarningService;
import in.dishdash.payout.payout.PayoutService;
import java.util.UUID;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@UserTypes(UserType.DELIVERY_PARTNER)
@RequestMapping("/api/v1/delivery/payouts")
public class CourierPayoutController extends BeneficiaryController {
    CourierPayoutController(AccountService accounts, EarningService earnings, PayoutService payouts) {
        super(BeneficiaryType.COURIER, accounts, earnings, payouts);
    }

    @Override
    UUID beneficiary(AuthenticatedUser user) {
        return user.id();
    }
}
