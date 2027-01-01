package in.dishdash.payout.earning;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SplitTest {
    @ParameterizedTest
    @CsvSource({
        "538.00, 10, 53.80, 484.20",
        "40.00, 5, 2.00, 38.00",
        "33.35, 10, 3.34, 30.01", // 3.335 rounds half-up
        "0.00, 10, 0.00, 0.00",
        "100.00, 0, 0.00, 100.00",
    })
    void keepsTheCommissionAndPaysTheRest(String gross, BigDecimal percent, BigDecimal commission, BigDecimal net) {
        assertThat(Split.of(gross, percent)).isEqualTo(new Split(new BigDecimal(gross), commission, net));
    }

    @Test
    void thePartsAlwaysAddUp() {
        for (String gross : new String[] {"0.01", "1.05", "99.99", "249.50", "1234.57"})
            for (String percent : new String[] {"5", "10", "12.5"}) {
                Split s = Split.of(gross, new BigDecimal(percent));
                assertThat(s.commission().add(s.net())).isEqualByComparingTo(gross);
            }
    }
}
