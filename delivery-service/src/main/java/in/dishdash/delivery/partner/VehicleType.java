package in.dishdash.delivery.partner;

import in.dishdash.common.error.AppException;
import java.util.Locale;
import java.util.regex.Pattern;

public enum VehicleType {
    BICYCLE,
    SCOOTER,
    MOTORCYCLE;

    /** Plates look like AP39AB1234; kept loose on purpose. */
    private static final Pattern PLATE = Pattern.compile("^[A-Z]{2}\\d{1,2}[A-Z]{0,3}\\d{1,4}$");

    /** The plate without spaces or dashes; null for a bicycle, which has none. */
    public String checkPlate(String input) {
        String plate = input == null || input.isEmpty()
                ? null
                : input.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        if (this == BICYCLE) {
            if (plate != null && !plate.isEmpty())
                throw AppException.badRequest("INVALID_VEHICLE_NUMBER", "A bicycle has no registration number");
            return null;
        }
        if (plate == null || !PLATE.matcher(plate).matches())
            throw AppException.badRequest(
                    "INVALID_VEHICLE_NUMBER", "Enter the registration number, like AP39AB1234");
        return plate;
    }
}
