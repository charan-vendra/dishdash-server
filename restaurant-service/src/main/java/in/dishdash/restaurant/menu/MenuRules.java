package in.dishdash.restaurant.menu;

import in.dishdash.common.money.Money;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Optional;

/** Limits of a menu, and what counts as a price and as a photo address. */
public final class MenuRules {
    public static final int CATEGORIES = 30;
    public static final int ITEMS = 500;

    private MenuRules() {}

    /** A positive amount (or zero when {@code allowZero}), at most 2 decimals, and not absurdly large. */
    public static Optional<String> priceProblem(String input, boolean allowZero) {
        Optional<BigDecimal> price = Money.parse(input);
        if (price.isEmpty()) return Optional.of("must be an amount like 249 or 249.50");
        if (!allowZero && price.get().signum() == 0) return Optional.of("must be greater than zero");
        if (price.get().compareTo(Money.MAX_MENU_PRICE) > 0) return Optional.of("is too large");
        return Optional.empty();
    }

    /**
     * Photos are https, except while files live in the development storage (served over plain http). Anything else,
     * including javascript: and data: addresses, is refused.
     */
    public static Optional<String> imageProblem(String url, boolean allowHttp) {
        try {
            URI u = new URI(url);
            if (u.getHost() == null && !"http".equals(u.getScheme()) && !"https".equals(u.getScheme()))
                return Optional.of(
                        u.getScheme() == null
                                ? "The image address is not valid"
                                : "The image address must start with https://");
            if (u.getHost() == null) return Optional.of("The image address is not valid");
            if ("https".equalsIgnoreCase(u.getScheme())) return Optional.empty();
            if ("http".equalsIgnoreCase(u.getScheme()) && allowHttp) return Optional.empty();
            return Optional.of("The image address must start with https://");
        } catch (URISyntaxException e) {
            return Optional.of("The image address is not valid");
        }
    }
}
