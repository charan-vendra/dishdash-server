package in.dishdash.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class GatewayPropertiesTest {
    static GatewayProperties of(String environment, Boolean docs, List<String> origins) {
        return new GatewayProperties(environment, origins, 0, docs, "1", "ws://x", 1, 1);
    }

    @Test
    void docsAreHiddenInProductionUnlessAskedFor() {
        assertThat(of("development", null, null).docs()).isTrue();
        assertThat(of("production", null, null).docs()).isFalse();
        assertThat(of("production", true, null).docs()).isTrue();
    }

    @Test
    void originsAreTrimmed() {
        assertThat(of("x", null, List.of("https://a.com", " https://b.com ", "")).corsOrigins())
                .containsExactly("https://a.com", "https://b.com");
    }
}
