package in.dishdash.common;

import com.github.f4b6a3.uuid.UuidCreator;
import java.util.UUID;

/** Time-ordered ids (UUIDv7): unique without coordination, and they index well. */
public final class Ids {
    private Ids() {}

    public static UUID next() {
        return UuidCreator.getTimeOrderedEpoch();
    }
}
