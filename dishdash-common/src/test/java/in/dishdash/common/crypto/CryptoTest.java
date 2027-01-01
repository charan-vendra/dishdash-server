package in.dishdash.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class CryptoTest {
    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void encryptsDifferentlyEachTimeAndDecrypts() {
        Encryptor e = new Encryptor(KEY);
        String a = e.encrypt("JBSWY3DPEHPK3PXP");
        assertThat(a).isNotEqualTo(e.encrypt("JBSWY3DPEHPK3PXP"));
        assertThat(e.decrypt(a)).isEqualTo("JBSWY3DPEHPK3PXP");
    }

    @Test
    void refusesTamperedDataAndOtherKeys() {
        String sealed = new Encryptor(KEY).encrypt("secret");
        byte[] bytes = Base64.getDecoder().decode(sealed);
        bytes[bytes.length - 1] ^= 1;
        String tampered = Base64.getEncoder().encodeToString(bytes);
        assertThatThrownBy(() -> new Encryptor(KEY).decrypt(tampered)).hasMessage("Decryption failed");
        byte[] other = new byte[32];
        other[0] = 1;
        assertThatThrownBy(() -> new Encryptor(Base64.getEncoder().encodeToString(other)).decrypt(sealed))
                .hasMessage("Decryption failed");
        assertThatThrownBy(() -> new Encryptor("c2hvcnQ=")).hasMessageContaining("32 bytes");
    }

    /** Written by the previous (Node) server with an all-zero key: moved data must stay readable. */
    @Test
    void readsWhatTheOldServerWrote() {
        assertThat(new Encryptor(KEY).decrypt("BwcHBwcHBwcHBwcHDFXbh3EbZjWL4gonzwF3Bxu6x6ZIUmhHx9gXMlCmjIW34lM=")).isEqualTo("from the old server");
    }

    @Test
    void tokensAreUrlSafeAndUnique() {
        assertThat(Hashes.randomToken()).matches("^[\\w-]{43}$").isNotEqualTo(Hashes.randomToken());
        assertThat(Hashes.safeEquals("ab", "abcd")).isFalse();
        assertThat(Hashes.safeEquals("ab", "ab")).isTrue();
        assertThat(Hashes.sha256Hex("a")).startsWith("ca978112ca1bbdca");
    }
}
