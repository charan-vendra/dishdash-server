package in.dishdash.common.demo;

import in.dishdash.common.config.DishDashProperties;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * DEMO DATA (DEMO_SEED=true). The accounts live in identity-service and their restaurants in restaurant-service, so both
 * work out the same id from the phone number.
 */
public final class DemoOwners {
    public record Owner(String phone, String restaurant) {
        public UUID id() {
            return UUID.nameUUIDFromBytes(("dishdash-demo:" + phone).getBytes(StandardCharsets.UTF_8));
        }
    }

    public static final List<Owner> ALL = List.of(
            new Owner("+919000010001", "Kalyani Biryani House"),
            new Owner("+919000010002", "Andhra Meals Mess"),
            new Owner("+919000010003", "Vizag Seafood Shack"),
            new Owner("+919000010004", "Tiffin Tales"));

    private DemoOwners() {}

    public static void refuseInProduction(DishDashProperties app) {
        if (app.isProduction() && !"true".equals(System.getenv("ALLOW_DEMO_SEED")))
            throw new IllegalStateException(
                    "Refusing to seed demo data in production (set ALLOW_DEMO_SEED=true only for staging)");
    }
}
