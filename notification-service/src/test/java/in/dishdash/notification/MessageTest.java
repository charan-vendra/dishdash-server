package in.dishdash.notification;

import static org.assertj.core.api.Assertions.assertThat;

import in.dishdash.notification.push.Message;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class MessageTest {
    private static final Pattern TELUGU = Pattern.compile("[\\u0C00-\\u0C7F]");

    @Test
    void fillsInNumbersAndNames() {
        assertThat(Message.RESTAURANT_NEW_ORDER.render("en", Map.of("number", 1042)).title())
                .isEqualTo("New order #1042");
        assertThat(Message.CUSTOMER_COURIER_ASSIGNED
                        .render("en", Map.of("number", 7, "courier", "Suresh $1"))
                        .body())
                .isEqualTo("Suresh $1 will bring order #7.");
    }

    @ParameterizedTest
    @EnumSource(Message.class)
    void teluguIsTeluguAndSaysTheSameThings(Message m) {
        Map<String, String> marks = Map.of("number", "<n>", "courier", "<c>");
        Message.Text en = m.render("en", marks);
        Message.Text te = m.render("te", marks);
        assertThat(te.title()).containsPattern(TELUGU);
        assertThat(te.body()).containsPattern(TELUGU);
        for (String mark : List.of("<n>", "<c>"))
            assertThat((te.title() + te.body()).contains(mark)).isEqualTo((en.title() + en.body()).contains(mark));
        assertThat(en.title() + en.body() + te.title() + te.body()).doesNotContain("{", "}");
    }
}
