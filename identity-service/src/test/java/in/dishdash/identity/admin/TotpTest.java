package in.dishdash.identity.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TotpTest {
    // RFC 6238 appendix B; its 8-digit codes end in these.
    private static final String RFC =
            Totp.base32Encode("12345678901234567890".getBytes(StandardCharsets.UTF_8));

    @ParameterizedTest
    @CsvSource({"59,287082", "1111111109,081804", "1111111111,050471", "1234567890,005924", "2000000000,279037"})
    void matchesTheRfc(long seconds, String code) {
        assertThat(Totp.code(RFC, seconds * 1000)).isEqualTo(code);
    }

    @Test
    void base32RoundTrips() {
        byte[] b = "hello world!!".getBytes(StandardCharsets.UTF_8);
        assertThat(Totp.base32Decode(Totp.base32Encode(b))).isEqualTo(b);
        assertThatThrownBy(() -> Totp.base32Decode("not*base32")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void toleratesOneStepOfDriftOnly() {
        String secret = Totp.generateSecret();
        long now = 1_700_000_000_000L;
        String code = Totp.code(secret, now);
        assertThat(Totp.verify(secret, code, now)).isTrue();
        assertThat(Totp.verify(secret, code, now + 30_000)).isTrue();
        assertThat(Totp.verify(secret, code, now + 90_000)).isFalse();
        assertThat(Totp.verify(secret, "12345", now)).isFalse();
        assertThat(Totp.verify(secret, "abcdef", now)).isFalse();
    }

    @Test
    void buildsAnOtpauthUri() {
        assertThat(Totp.uri("DishDash Admin", "a@b.com", "ABC"))
                .isEqualTo("otpauth://totp/DishDash%20Admin:a%40b.com?secret=ABC&issuer=DishDash%20Admin");
    }

    @Test
    void passwordPolicy() {
        assertThat(PasswordPolicy.problems("correct-horse-battery-9")).isEmpty();
        assertThat(PasswordPolicy.problems("abc123")).contains("must be at least 12 characters");
        assertThat(PasswordPolicy.problems("123456789012")).contains("must contain a letter");
        assertThat(PasswordPolicy.problems("abcdefghijkl")).contains("must contain a digit");
        assertThat(PasswordPolicy.problems("a1".repeat(65))).contains("must be at most 128 characters");
    }
}
