package in.dishdash.common.audit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuditEntryTest {
    @Test
    void redactsSensitiveKeysAtAnyDepth() {
        Object out = AuditEntry.redact(
                Map.of(
                        "name", "Asha",
                        "passwordHash", "x",
                        "nested",
                                Map.of(
                                        "refreshToken",
                                        "abc",
                                        "ok",
                                        1,
                                        "list",
                                        List.of(Map.of("totpSecret", "s", "keep", true)))),
                0);
        assertThat(out)
                .isEqualTo(Map.of(
                        "name", "Asha",
                        "passwordHash", "[REDACTED]",
                        "nested",
                                Map.of(
                                        "refreshToken",
                                        "[REDACTED]",
                                        "ok",
                                        1,
                                        "list",
                                        List.of(Map.of("totpSecret", "[REDACTED]", "keep", true)))));
    }

    @Test
    void passesPlainValuesThrough() {
        assertThat(AuditEntry.redact(5, 0)).isEqualTo(5);
        assertThat(AuditEntry.redact(null, 0)).isNull();
    }
}
