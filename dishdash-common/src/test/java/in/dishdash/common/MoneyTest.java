package in.dishdash.common;

import static org.assertj.core.api.Assertions.assertThat;

import in.dishdash.common.money.Money;
import in.dishdash.common.money.Phones;
import in.dishdash.common.time.Times;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MoneyTest {
    @ParameterizedTest
    @CsvSource({"249, 249.00", "249.5, 249.50", "0.10, 0.10", "' 12.34 ', 12.34"})
    void alwaysHasTwoDecimals(String in, String out) {
        assertThat(Money.format(Money.parse(in).orElseThrow())).isEqualTo(out);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "-1", "1.234", "abc", "1e3", "1,000", " ", "12345678901", ".5"})
    void refusesAnythingElse(String in) {
        assertThat(Money.parse(in)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"99.90, 0.05, 5.00", "10.05, 3, 30.15", "0.01, 0.5, 0.01"})
    void roundsHalfUpToThePaisa(String amount, String factor, String result) {
        assertThat(Money.times(new BigDecimal(amount), factor)).isEqualTo(new BigDecimal(result));
    }

    @ParameterizedTest
    @ValueSource(strings = {"9848022338", "98480 22338", "+91 98480-22338", "919848022338", "09848022338"})
    void normalisesPhones(String in) {
        assertThat(Phones.normalizeIndianMobile(in)).contains("+919848022338");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "12345", "5848022338", "98480223381", "+1 202 555 0100", "abcdefghij"})
    void refusesOtherPhones(String in) {
        assertThat(Phones.normalizeIndianMobile(in)).isEmpty();
    }

    @Test
    void timesHaveExactlyThreeDecimals() {
        assertThat(Times.iso(Instant.parse("2026-11-11T10:00:00Z"))).isEqualTo("2026-11-11T10:00:00.000Z");
        assertThat(Times.iso(Instant.parse("2026-11-11T10:00:00.123456Z"))).isEqualTo("2026-11-11T10:00:00.123Z");
    }
}
