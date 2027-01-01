package in.dishdash.common.config;

import in.dishdash.common.auth.AdminAccessResolver;
import in.dishdash.common.redis.RateLimiter;
import in.dishdash.common.time.Times;
import in.dishdash.common.web.*;
import io.micrometer.observation.ObservationPredicate;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.convert.converter.Converter;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.format.FormatterRegistry;
import org.springframework.http.client.observation.ClientRequestObservationContext;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.type.LogicalType;

@AutoConfiguration
@EnableConfigurationProperties(DishDashProperties.class)
@Import({ApiExceptionHandler.class, HealthController.class})
public class WebAutoConfiguration {
    private static final Pattern UUID_TEXT = Pattern.compile("^[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}$");

    @Bean
    @ConditionalOnMissingBean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** Health checks and Eureka heartbeats come every few seconds and would bury the real requests in traces and metrics. */
    @Bean
    ObservationPredicate onlyRealRequests() {
        return (name, context) -> {
            if (context instanceof ServerRequestObservationContext c) {
                String path = c.getCarrier().getRequestURI();
                return !path.startsWith("/health") && !path.startsWith("/actuator");
            }
            return !(context instanceof ClientRequestObservationContext c
                    && c.getCarrier() != null
                    && c.getCarrier().getURI().getPath().startsWith("/eureka/"));
        };
    }

    /** Production must not run on the secrets that are printed in this repository. */
    @Bean
    InitializingBean refuseDevSecrets(DishDashProperties p) {
        return () -> {
            String secret = p.security().internalSecret();
            if (secret == null || secret.length() < 32)
                throw new IllegalStateException("INTERNAL_AUTH_SECRET must be at least 32 characters");
            if (p.isProduction() && secret.startsWith("dev-only"))
                throw new IllegalStateException("INTERNAL_AUTH_SECRET is required in production");
        };
    }

    @Bean
    RequestIdFilter requestIdFilter() {
        return new RequestIdFilter();
    }

    @Bean
    RateLimiter rateLimiter(StringRedisTemplate redis) {
        return new RateLimiter(redis);
    }

    /** The API is strict about what it accepts: unknown fields and wrong types are errors, never guessed at. */
    @Bean
    JsonMapperBuilderCustomizer strictJson() {
        return b -> b.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS, MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .withCoercionConfig(LogicalType.Textual, c -> c.setCoercion(
                                CoercionInputShape.Integer, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
                .addModule(new SimpleModule("dishdash").addSerializer(Instant.class, new ValueSerializer<>() {
                    @Override
                    public void serialize(Instant v, JsonGenerator g, SerializationContext c) {
                        g.writeString(Times.iso(v));
                    }
                }));
    }

    @Bean
    WebMvcConfigurer dishDashWeb(AdminAccessResolver access, RateLimiter limiter, JsonMapper json, Validator validator) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry r) {
                String[] own = {"/internal/**", "/actuator/**", "/health/**", "/error", "/files/**", "/v3/api-docs/**"};
                r.addInterceptor(new ThrottleInterceptor(limiter)).excludePathPatterns(own);
                r.addInterceptor(new AuthorizationInterceptor(access)).excludePathPatterns(own);
            }

            @Override
            public void addArgumentResolvers(List<HandlerMethodArgumentResolver> r) {
                r.add(new ContextArgumentResolver());
                r.add(new QueryParamsResolver(json, validator));
            }

            @Override
            public void addFormatters(FormatterRegistry r) {
                // UUID.fromString accepts "1-1-1-1-1"; an id in a path must be a real one.
                r.addConverter(String.class, UUID.class, (Converter<String, UUID>) s -> {
                    if (!UUID_TEXT.matcher(s).matches()) throw new IllegalArgumentException("Not a UUID");
                    return UUID.fromString(s);
                });
            }
        };
    }
}
