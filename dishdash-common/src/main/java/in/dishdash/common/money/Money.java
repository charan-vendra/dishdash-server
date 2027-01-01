package in.dishdash.common.money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.util.regex.Pattern;

/** Money is never a floating-point number: BigDecimal in code, a two-decimal string ("249.00") on the wire. INR only. */
public final class Money {
    private static final Pattern TWO_DP = Pattern.compile("^\\d{1,8}(\\.\\d{1,2})?$");
    public static final BigDecimal ZERO = new BigDecimal("0.00");
    /** Largest single menu price accepted (guards against typos like 1000000). */
    public static final BigDecimal MAX_MENU_PRICE = new BigDecimal("100000.00");

    private Money() {}

    /** Parses a non-negative amount with at most 2 decimals, e.g. "249", "249.5", "249.50". */
    public static Optional<BigDecimal> parse(String input) {
        if (input == null || !TWO_DP.matcher(input.trim()).matches()) return Optional.empty();
        return Optional.of(round(new BigDecimal(input.trim())));
    }

    /** Rounds half-up to the paisa. */
    public static BigDecimal round(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    /** Multiplies by a whole quantity or a rate, rounding half-up to the paisa. */
    public static BigDecimal times(BigDecimal value, String factor) {
        return round(value.multiply(new BigDecimal(factor)));
    }

    public static BigDecimal times(BigDecimal value, int factor) {
        return round(value.multiply(BigDecimal.valueOf(factor)));
    }

    /** Always two decimals: "249.00". */
    public static String format(BigDecimal value) {
        return value == null ? "0.00" : round(value).toPlainString();
    }
}
