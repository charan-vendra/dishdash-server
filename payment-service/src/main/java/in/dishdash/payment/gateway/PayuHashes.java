package in.dishdash.payment.gateway;

import in.dishdash.common.crypto.Hashes;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The hash formulas from docs.payu.in (SHA-512 over fields joined with "|"). */
final class PayuHashes {
    private PayuHashes() {}

    /** key|txnid|amount|productinfo|firstname|email|udf1..udf5||||||salt (udf1-5 unused). */
    static String request(Map<String, String> f, String salt) {
        return Hashes.sha512Hex(
                join(f, "key", "txnid", "amount", "productinfo", "firstname", "email") + "|".repeat(11) + salt);
    }

    /** [additionalCharges|]salt|status||||||udf5|udf4|udf3|udf2|udf1|email|firstname|productinfo|amount|txnid|key */
    static String response(Map<String, String> f, String salt, String additionalCharges) {
        String core = salt + "|" + f.get("status") + "|".repeat(6)
                + join(f, "udf5", "udf4", "udf3", "udf2", "udf1", "email", "firstname", "productinfo", "amount",
                        "txnid", "key");
        return Hashes.sha512Hex(
                additionalCharges == null || additionalCharges.isEmpty() ? core : additionalCharges + "|" + core);
    }

    /** key|command|var1|salt */
    static String command(String key, String command, String var1, String salt) {
        return Hashes.sha512Hex(String.join("|", key, command, var1, salt));
    }

    private static String join(Map<String, String> f, String... names) {
        return Stream.of(names).map(n -> f.getOrDefault(n, "")).collect(Collectors.joining("|"));
    }
}
