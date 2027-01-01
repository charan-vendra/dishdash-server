package in.dishdash.gateway;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import io.micrometer.observation.ObservationPredicate;
import java.time.Duration;
import org.springframework.cloud.circuitbreaker.resilience4j.ReactiveResilience4JCircuitBreakerFactory;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JConfigBuilder;
import org.springframework.cloud.client.circuitbreaker.Customizer;
import org.springframework.cloud.gateway.config.HttpClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.observation.ClientRequestObservationContext;
import org.springframework.http.server.reactive.observation.ServerRequestObservationContext;

@Configuration
public class Resilience {
    /** When half of the last 50 requests to a service could not be answered at all, stop trying for 5 seconds. */
    @Bean
    Customizer<ReactiveResilience4JCircuitBreakerFactory> circuitBreakers() {
        return factory -> factory.configureDefault(id -> new Resilience4JConfigBuilder(id)
                .circuitBreakerConfig(CircuitBreakerConfig.custom()
                        .slidingWindowSize(50)
                        .minimumNumberOfCalls(20)
                        .failureRateThreshold(50)
                        .waitDurationInOpenState(Duration.ofSeconds(5))
                        .automaticTransitionFromOpenToHalfOpenEnabled(true)
                        .build())
                // Long, because it includes a slow phone uploading a photo. A service that does not answer is given up on
                // sooner, by httpclient.response-timeout.
                .timeLimiterConfig(TimeLimiterConfig.custom()
                        .timeoutDuration(Duration.ofMinutes(5))
                        .build())
                .build());
    }

    /** Docker answers with addresses "good for ten minutes", but a recreated container has a new one at once. */
    @Bean
    HttpClientCustomizer forgetAddressesSoon() {
        return client -> client.resolver(dns -> dns.cacheMaxTimeToLive(Duration.ofSeconds(5)));
    }

    /** Health checks and Eureka heartbeats come every few seconds and would bury the real requests in traces and metrics. */
    @Bean
    ObservationPredicate onlyRealRequests() {
        return (name, context) -> {
            if (context instanceof ServerRequestObservationContext c) {
                String path = c.getCarrier().getURI().getPath();
                return !path.startsWith("/health") && !path.startsWith("/actuator");
            }
            return !(context instanceof ClientRequestObservationContext c
                    && c.getCarrier() != null
                    && c.getCarrier().getURI().getPath().startsWith("/eureka/"));
        };
    }
}
