package in.dishdash.common.auth;

import static org.assertj.core.api.Assertions.assertThat;

import in.dishdash.common.testing.MutableClock;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class InternalTokensTest {
    private final MutableClock clock = new MutableClock();
    private final InternalTokens tokens = new InternalTokens("a".repeat(40), "order-service", clock);

    @Test
    void acceptsItsOwnForAboutAMinute() {
        String t = tokens.issue();
        assertThat(tokens.valid(t)).isTrue();
        clock.advance(Duration.ofMinutes(2));
        assertThat(tokens.valid(t)).isFalse();
    }

    @Test
    void refusesOtherSecretsAndRubbish() {
        String foreign = new InternalTokens("b".repeat(40), "order-service", clock).issue();
        assertThat(tokens.valid(foreign)).isFalse();
        assertThat(tokens.valid(null)).isFalse();
        assertThat(tokens.valid("")).isFalse();
        assertThat(tokens.valid("a.b.c")).isFalse();
        assertThat(tokens.valid(tokens.issue() + "x")).isFalse();
    }
}
