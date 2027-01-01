package in.dishdash.common.money;

import java.util.Optional;
import java.util.regex.Pattern;

public final class Phones {
    private static final Pattern MOBILE = Pattern.compile("^[6-9]\\d{9}$");

    private Phones() {}

    /**
     * Normalises an Indian mobile number to E.164 (+91XXXXXXXXXX). Accepts 9848022338, 09848022338, 919848022338 and
     * +91 98480 22338. Empty if invalid.
     */
    public static Optional<String> normalizeIndianMobile(String input) {
        if (input == null) return Optional.empty();
        String digits = input.replaceAll("[\\s()-]", "");
        if (digits.startsWith("+")) digits = digits.substring(1);
        if (digits.startsWith("91") && digits.length() == 12) digits = digits.substring(2);
        else if (digits.startsWith("0") && digits.length() == 11) digits = digits.substring(1);
        return MOBILE.matcher(digits).matches() ? Optional.of("+91" + digits) : Optional.empty();
    }
}
