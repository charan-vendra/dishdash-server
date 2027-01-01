package in.dishdash.payout.web;

import in.dishdash.common.auth.AuthenticatedUser;
import in.dishdash.common.auth.UserType;
import in.dishdash.common.auth.UserTypes;
import in.dishdash.common.clients.RestaurantClient;
import in.dishdash.payout.account.AccountService;
import in.dishdash.payout.account.BeneficiaryType;
import in.dishdash.payout.earning.EarningService;
import in.dishdash.payout.payout.PayoutService;
import java.util.UUID;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@UserTypes(UserType.RESTAURANT_STAFF)
@RequestMapping("/api/v1/restaurant/payouts")
public class RestaurantPayoutController extends BeneficiaryController {
    private final RestaurantClient restaurants;

    RestaurantPayoutController(
            AccountService accounts, EarningService earnings, PayoutService payouts, RestaurantClient restaurants) {
        super(BeneficiaryType.RESTAURANT, accounts, earnings, payouts);
        this.restaurants = restaurants;
    }

    @Override
    UUID beneficiary(AuthenticatedUser user) {
        return restaurants.ownedBy(user.id()).restaurantId();
    }
}
