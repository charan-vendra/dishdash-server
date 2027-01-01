package in.dishdash.identity.admin;

import in.dishdash.common.crypto.Hashes;
import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** RFC 6238 one-time codes (SHA-1, 6 digits, 30 seconds): Google Authenticator, Authy, 1Password. */
public final class Totp {
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final Pattern SIX_DIGITS = Pattern.compile("^\\d{6}$");
    private static final long STEP_MS = 30_000;

    private Totp() {}

    public static String generateSecret() {
        byte[] b = new byte[20];
        new SecureRandom().nextBytes(b);
        return base32Encode(b);
    }

    public static String code(String secretBase32, long timeMs) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(base32Decode(secretBase32), "HmacSHA1"));
            byte[] h = mac.doFinal(
                    ByteBuffer.allocate(8).putLong(Math.floorDiv(timeMs, STEP_MS)).array());
            int binary = ByteBuffer.wrap(h).getInt(h[h.length - 1] & 0x0f) & 0x7fffffff;
            return "%06d".formatted(binary % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Accepts the current step and one either side, for clocks that drift. */
    public static boolean verify(String secretBase32, String code, long nowMs) {
        if (code == null || !SIX_DIGITS.matcher(code).matches()) return false;
        boolean ok = false;
        // No early exit: the time taken must not show which step matched.
        for (int w = -1; w <= 1; w++) ok |= Hashes.safeEquals(code(secretBase32, nowMs + w * STEP_MS), code);
        return ok;
    }

    public static String uri(String issuer, String label, String secret) {
        return "otpauth://totp/%s:%s?secret=%s&issuer=%s".formatted(enc(issuer), enc(label), secret, enc(issuer));
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    static String base32Encode(byte[] in) {
        StringBuilder out = new StringBuilder();
        int bits = 0;
        int value = 0;
        for (byte b : in) {
            value = ((value << 8) | (b & 0xff)) & 0xffff;
            bits += 8;
            while (bits >= 5) {
                out.append(ALPHABET.charAt((value >>> (bits - 5)) & 31));
                bits -= 5;
            }
        }
        if (bits > 0) out.append(ALPHABET.charAt((value << (5 - bits)) & 31));
        return out.toString();
    }

    static byte[] base32Decode(String input) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int bits = 0;
        int value = 0;
        for (char c : input.replaceAll("=+$", "").toUpperCase(Locale.ROOT).toCharArray()) {
            int i = ALPHABET.indexOf(c);
            if (i < 0) throw new IllegalArgumentException("Invalid base32 character");
            value = ((value << 5) | i) & 0xffff;
            bits += 5;
            if (bits >= 8) {
                out.write((value >>> (bits - 8)) & 255);
                bits -= 8;
            }
        }
        return out.toByteArray();
    }
}
