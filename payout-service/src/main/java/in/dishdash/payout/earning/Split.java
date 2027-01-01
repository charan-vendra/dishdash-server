package in.dishdash.payout.earning;

import in.dishdash.common.money.Money;
import java.math.BigDecimal;

/**
 * What DishDash keeps and what the beneficiary is paid. Commission is rounded half-up to the paisa and the net is the exact
 * remainder, so the two always add back up to the gross.
 */
record Split(BigDecimal gross, BigDecimal commission, BigDecimal net) {
    static Split of(String gross, BigDecimal percent) {
        BigDecimal g = Money.round(new BigDecimal(gross));
        BigDecimal commission = Money.round(g.multiply(percent).movePointLeft(2));
        return new Split(g, commission, g.subtract(commission));
    }
}
