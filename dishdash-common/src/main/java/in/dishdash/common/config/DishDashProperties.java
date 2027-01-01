package in.dishdash.common.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Settings every service has (see dishdash-common.yml for the environment variables behind them). */
@ConfigurationProperties("dishdash")
public record DishDashProperties(
        @DefaultValue("development") String environment,
        @DefaultValue("false") boolean allowDevAdapters,
        @DefaultValue Security security,
        @DefaultValue Events events) {

    /** {@code publicPaths}: this service's routes that need no sign-in. Everything else does. */
    public record Security(String internalSecret, String jwksUri, @DefaultValue({}) List<String> publicPaths) {}

    public record Events(@DefaultValue("true") boolean autoStart, @DefaultValue("1000") long pollMs) {}

    public boolean isProduction() {
        return "production".equals(environment);
    }

    /**
     * Dev adapters pretend (nothing is sent, no money moves), so production refuses to start with one unless
     * ALLOW_DEV_ADAPTERS=true says this is a staging system.
     */
    public void refuseDevInProduction(String setting, String value) {
        if (isProduction() && "dev".equals(value) && !allowDevAdapters)
            throw new IllegalStateException(
                    setting + "=dev in production requires ALLOW_DEV_ADAPTERS=true (staging only)");
    }

    /** For settings that become mandatory because of another one. */
    public static String require(String name, String value, String because) {
        if (value == null || value.isBlank()) throw new IllegalStateException(name + " is required when " + because);
        return value;
    }
}
