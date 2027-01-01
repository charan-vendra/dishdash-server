package in.dishdash.payout.payout;

import in.dishdash.payout.account.BeneficiaryType;
import in.dishdash.payout.account.PayoutMethod;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The file an admin uses to pay by hand (bank bulk upload, or reading the UPI ids one by one). */
final class ManualCsv {
    static final String HEADER = "payout_id,pay_to,account_holder,method,account_number,ifsc,upi_id,amount_inr,orders,"
            + "created_at_ist,narration";

    private static final DateTimeFormatter IST =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.of("Asia/Kolkata"));
    private static final Pattern FORMULA = Pattern.compile("^[=+\\-@\\t\\r]");
    private static final Pattern SPECIAL = Pattern.compile("[\",\\r\\n]");

    private ManualCsv() {}

    /** {@code accountNumber} is the full number, decrypted only for this export. */
    record Row(
            UUID payoutId,
            BeneficiaryType beneficiaryType,
            String holderName,
            PayoutMethod method,
            String accountNumber,
            String ifsc,
            String upiId,
            String amount,
            long orderCount,
            Instant createdAt) {
        private String line() {
            return Stream.of(
                            payoutId,
                            beneficiaryType == BeneficiaryType.RESTAURANT ? "Restaurant" : "Delivery partner",
                            holderName,
                            method,
                            accountNumber == null ? "" : accountNumber,
                            ifsc == null ? "" : ifsc,
                            upiId == null ? "" : upiId,
                            amount,
                            orderCount,
                            IST.format(createdAt),
                            // Short reference for the bank statement, so a credit can be matched to its payout.
                            "DishDash " + payoutId.toString().substring(0, 8))
                    .map(v -> cell(v.toString()))
                    .collect(Collectors.joining(","));
        }
    }

    /**
     * A spreadsheet runs anything that starts with = + - @ as a formula, and names in this file come from users. A leading
     * apostrophe makes the cell plain text. Quotes, commas and line breaks are escaped as CSV requires.
     */
    static String cell(String value) {
        String s = FORMULA.matcher(value).find() ? "'" + value : value;
        return SPECIAL.matcher(s).find() || !s.equals(s.strip()) ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

    static String of(List<Row> rows) {
        return Stream.concat(Stream.of(HEADER), rows.stream().map(Row::line))
                .collect(Collectors.joining("\r\n", "", "\r\n"));
    }
}
