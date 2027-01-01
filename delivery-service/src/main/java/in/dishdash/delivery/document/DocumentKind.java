package in.dishdash.delivery.document;

import in.dishdash.delivery.partner.VehicleType;
import java.util.List;

public enum DocumentKind {
    ID_PROOF,
    DRIVING_LICENCE,
    VEHICLE_RC;

    /** Papers that must be on file before an admin may approve a partner. Bicycles need no licence or RC. */
    public static List<DocumentKind> requiredFor(VehicleType vehicle) {
        return vehicle == VehicleType.BICYCLE ? List.of(ID_PROOF) : List.of(values());
    }
}
