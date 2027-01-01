package in.dishdash.gateway;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("dishdash.gateway")
public record GatewayProperties(
        String environment,
        List<String> corsOrigins,
        int trustedProxyHops,
        Boolean enableDocs,
        String swaggerUiVersion,
        String realtimeUrl,
        int ratePerSecond,
        int rateBurst) {
    public GatewayProperties {
        corsOrigins = corsOrigins == null
                ? List.of()
                : corsOrigins.stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    public boolean docs() {
        return Boolean.TRUE.equals(enableDocs) || !"production".equals(environment);
    }
}
