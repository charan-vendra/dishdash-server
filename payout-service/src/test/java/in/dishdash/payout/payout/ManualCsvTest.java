package in.dishdash.payout.payout;

import static org.assertj.core.api.Assertions.assertThat;

import in.dishdash.payout.account.BeneficiaryType;
import in.dishdash.payout.account.PayoutMethod;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ManualCsvTest {
    static final Instant AT = Instant.parse("2026-11-10T20:30:00Z"); // 02:00 the next day in India

    static ManualCsv.Row bank(String holder) {
        return new ManualCsv.Row(
                UUID.fromString("01a1c9fa-2df0-75dd-822a-e50cf7ac91ca"), BeneficiaryType.RESTAURANT, holder,
                PayoutMethod.BANK, "123456789012", "SBIN0001234", null, "3500.00", 42, AT);
    }

    @Test
    void quotesOnlyWhatNeedsIt() {
        assertThat(ManualCsv.cell("Kalyani")).isEqualTo("Kalyani");
        assertThat(ManualCsv.cell("")).isEmpty();
        assertThat(ManualCsv.cell("Sai, Ram & Co")).isEqualTo("\"Sai, Ram & Co\"");
        assertThat(ManualCsv.cell("The \"best\" biryani")).isEqualTo("\"The \"\"best\"\" biryani\"");
        assertThat(ManualCsv.cell("two\nlines")).isEqualTo("\"two\nlines\"");
        assertThat(ManualCsv.cell(" padded ")).isEqualTo("\" padded \"");
    }

    @ParameterizedTest
    @ValueSource(strings = {"=1+1", "+91", "-2", "@SUM(A1)", "\tcmd"})
    void defusesFormulas(String evil) {
        assertThat(ManualCsv.cell(evil)).matches("(?s)^\"?'.*");
    }

    @Test
    void writesOneLinePerPayout() {
        String csv = ManualCsv.of(List.of(
                bank("Kalyani Biryani House"),
                new ManualCsv.Row(
                        UUID.fromString("01a1c9fb-0000-0000-0000-000000000000"), BeneficiaryType.COURIER,
                        "Suresh Kumar", PayoutMethod.UPI, null, null, "suresh@okhdfc", "600.00", 9, AT)));
        assertThat(csv)
                .isEqualTo(ManualCsv.HEADER + "\r\n"
                        + "01a1c9fa-2df0-75dd-822a-e50cf7ac91ca,Restaurant,Kalyani Biryani House,BANK,123456789012,"
                        + "SBIN0001234,,3500.00,42,2026-11-11 02:00:00,DishDash 01a1c9fa\r\n"
                        + "01a1c9fb-0000-0000-0000-000000000000,Delivery partner,Suresh Kumar,UPI,,,suresh@okhdfc,"
                        + "600.00,9,2026-11-11 02:00:00,DishDash 01a1c9fb\r\n");
        assertThat(ManualCsv.of(List.of())).isEqualTo(ManualCsv.HEADER + "\r\n");
        assertThat(ManualCsv.of(List.of(bank("=cmd|\"/c calc\"!A1")))).contains("\"'=cmd|\"\"/c calc\"\"!A1\"");
    }
}
