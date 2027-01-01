package in.dishdash.media;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class PurposeTest {
    static final byte[] PNG = {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0, 0, 0, 0};
    static final byte[] JPG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, (byte) 0xe0, 0, 0};

    private static byte[] text(String s) {
        return s.getBytes(StandardCharsets.ISO_8859_1);
    }

    @Test
    void recognisesFilesByTheirFirstBytes() {
        assertThat(Purpose.matches("image/png", PNG)).isTrue();
        assertThat(Purpose.matches("image/jpeg", JPG)).isTrue();
        assertThat(Purpose.matches("image/webp", text("RIFF\1\2\3\4WEBP"))).isTrue();
        assertThat(Purpose.matches("application/pdf", text("%PDF-1.7 ..."))).isTrue();
    }

    @Test
    void refusesDisguises() {
        assertThat(Purpose.matches("image/png", JPG)).isFalse();
        assertThat(Purpose.matches("image/jpeg", text("<script>alert(1)</script>"))).isFalse();
        assertThat(Purpose.matches("image/webp", text("RIFF\1\2\3\4WAVE"))).isFalse();
        assertThat(Purpose.matches("image/gif", text("GIF89a"))).isFalse();
        assertThat(Purpose.matches("image/png", new byte[0])).isFalse();
    }

    @Test
    void onlyPublicPurposesHavePublicKeys() {
        assertThat(Purpose.isPublicKey("menu-image/u/x.png")).isTrue();
        assertThat(Purpose.isPublicKey("partner-document/u/x.png")).isFalse();
        assertThat(Purpose.isPublicKey("anything/else")).isFalse();
        assertThat(Purpose.isPublicKey("menu-image")).isFalse();
    }
}
