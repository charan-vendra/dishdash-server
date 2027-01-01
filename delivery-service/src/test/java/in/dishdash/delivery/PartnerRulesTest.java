package in.dishdash.delivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import in.dishdash.common.error.AppException;
import in.dishdash.delivery.document.DocumentKind;
import in.dishdash.delivery.partner.PartnerStatus;
import in.dishdash.delivery.partner.PartnerStatus.Action;
import in.dishdash.delivery.partner.VehicleType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PartnerRulesTest {
    @Test
    void onlyTheseStatusChangesExist() {
        assertThat(PartnerStatus.PENDING_VERIFICATION.after(Action.APPROVE)).contains(PartnerStatus.ACTIVE);
        assertThat(PartnerStatus.PENDING_VERIFICATION.after(Action.REJECT)).contains(PartnerStatus.REJECTED);
        assertThat(PartnerStatus.REJECTED.after(Action.RESUBMIT)).contains(PartnerStatus.PENDING_VERIFICATION);
        assertThat(PartnerStatus.ACTIVE.after(Action.SUSPEND)).contains(PartnerStatus.SUSPENDED);
        assertThat(PartnerStatus.SUSPENDED.after(Action.REACTIVATE)).contains(PartnerStatus.ACTIVE);
        long legal = java.util.Arrays.stream(PartnerStatus.values())
                .flatMap(s -> java.util.Arrays.stream(Action.values()).filter(a -> s.after(a).isPresent()))
                .count();
        assertThat(legal).isEqualTo(5);
    }

    @ParameterizedTest
    @ValueSource(strings = {"AP39AB1234", "ap 39 ab 1234", "ap39-ab 1234"})
    void platesAreNormalised(String input) {
        assertThat(VehicleType.SCOOTER.checkPlate(input)).isEqualTo("AP39AB1234");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "1234", "AP39AB12345", "APX9AB1234", "AP39ABCD1234"})
    void wrongPlatesAreRefused(String input) {
        refused(VehicleType.MOTORCYCLE, input);
    }

    @Test
    void aBicycleHasNoPlate() {
        assertThat(VehicleType.BICYCLE.checkPlate(null)).isNull();
        refused(VehicleType.BICYCLE, "AP39AB1234");
        refused(VehicleType.SCOOTER, null);
    }

    @Test
    void aBicycleNeedsOnlyAnIdProof() {
        assertThat(DocumentKind.requiredFor(VehicleType.BICYCLE)).containsExactly(DocumentKind.ID_PROOF);
        assertThat(DocumentKind.requiredFor(VehicleType.SCOOTER)).containsExactly(DocumentKind.values());
    }

    private static void refused(VehicleType type, String plate) {
        assertThat(catchThrowableOfType(AppException.class, () -> type.checkPlate(plate)).code())
                .isEqualTo("INVALID_VEHICLE_NUMBER");
    }
}
