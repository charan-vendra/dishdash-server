package in.dishdash.common.config;

import feign.RequestInterceptor;
import feign.Retryer;
import feign.codec.ErrorDecoder;
import in.dishdash.common.auth.InternalTokens;
import in.dishdash.common.clients.FeignSupport;
import in.dishdash.common.clients.IdentityClient;
import in.dishdash.common.error.AppException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.time.Duration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JCircuitBreakerFactory;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JConfigBuilder;
import org.springframework.cloud.client.circuitbreaker.Customizer;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.json.JsonMapper;

@AutoConfiguration(before = SecurityAutoConfiguration.class)
@EnableFeignClients(basePackageClasses = IdentityClient.class)
public class ClientsAutoConfiguration {

    @Bean
    RequestInterceptor internalIdentity(InternalTokens tokens) {
        return FeignSupport.identify(tokens);
    }

    @Bean
    Retryer retryReads() {
        return new FeignSupport.RetryReads();
    }

    @Bean
    ErrorDecoder internalErrors(JsonMapper json) {
        return new FeignSupport.Errors(json);
    }

    /**
     * When half of the last 20 calls to a service failed, stop calling it for 10 seconds instead of piling up threads.
     * A refusal (AppException) is a normal answer and never counts as a failure.
     */
    @Bean
    Customizer<Resilience4JCircuitBreakerFactory> circuitBreakerDefaults() {
        return factory -> factory.configureDefault(id -> new Resilience4JConfigBuilder(id)
                .circuitBreakerConfig(CircuitBreakerConfig.custom()
                        .slidingWindowSize(20)
                        .minimumNumberOfCalls(10)
                        .failureRateThreshold(50)
                        .waitDurationInOpenState(Duration.ofSeconds(10))
                        .permittedNumberOfCallsInHalfOpenState(3)
                        .automaticTransitionFromOpenToHalfOpenEnabled(true)
                        .ignoreExceptions(AppException.class)
                        .build())
                .build());
    }
}
