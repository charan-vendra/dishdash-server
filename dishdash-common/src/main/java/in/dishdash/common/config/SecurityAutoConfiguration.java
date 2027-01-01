package in.dishdash.common.config;

import in.dishdash.common.auth.*;
import in.dishdash.common.clients.IdentityClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.annotation.Order;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.config.observation.SecurityObservationSettings;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.AuthenticationEntryPointFailureHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.client.RestTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Two doors. /internal/** and the actuator are for other DishDash services (service token). Everything else is an OAuth2
 * resource server: a Bearer JWT signed by identity-service, checked against its published key. Closed by default.
 */
@AutoConfiguration(
        before = WebAutoConfiguration.class,
        beforeName = {
            "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration",
            "org.springframework.boot.security.oauth2.server.resource.autoconfigure.servlet.OAuth2ResourceServerAutoConfiguration"
        })
public class SecurityAutoConfiguration {

    /** One trace line per request is enough; not also one for each step of the security filters. */
    @Bean
    SecurityObservationSettings noSecurityObservations() {
        return SecurityObservationSettings.noObservations();
    }

    @Bean
    InternalTokens internalTokens(
            DishDashProperties p, @Value("${spring.application.name}") String service, Clock clock) {
        return new InternalTokens(p.security().internalSecret(), service, clock);
    }

    @Bean
    SecurityErrorWriter securityErrorWriter(JsonMapper json) {
        return new SecurityErrorWriter(json);
    }

    /** Lazy, because Spring MVC needs this while it is being set up, and the client needs Spring MVC. */
    @Bean
    @ConditionalOnMissingBean
    AdminAccessResolver adminAccessResolver(@Lazy IdentityClient identity, Clock clock) {
        return new RemoteAdminAccessResolver(identity, clock);
    }

    @Bean
    @LoadBalanced
    @ConditionalOnMissingBean(JwtDecoder.class)
    RestTemplate jwksRestTemplate() {
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofSeconds(2));
        f.setReadTimeout(Duration.ofSeconds(3));
        return new RestTemplate(f);
    }

    @Bean
    @ConditionalOnMissingBean
    JwtDecoder jwtDecoder(DishDashProperties p, RestTemplate jwksRestTemplate) {
        return withClockSkew(NimbusJwtDecoder.withJwkSetUri(p.security().jwksUri())
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .restOperations(jwksRestTemplate)
                .build());
    }

    /** Access tokens live 15 minutes; allow five seconds of clock difference between machines, not Spring's 60. */
    public static NimbusJwtDecoder withClockSkew(NimbusJwtDecoder decoder) {
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(Duration.ofSeconds(5))));
        return decoder;
    }

    @Bean
    @Order(1)
    SecurityFilterChain internalChain(HttpSecurity http, InternalTokens tokens, SecurityErrorWriter errors)
            throws Exception {
        return stateless(http, errors)
                .securityMatcher("/internal/**", "/actuator/**")
                .addFilterBefore(new InternalTokenFilter(tokens), AuthorizationFilter.class)
                .authorizeHttpRequests(a -> a.requestMatchers(
                                "/actuator/health/**", "/actuator/info", "/actuator/prometheus")
                        .permitAll()
                        .anyRequest()
                        .hasRole("SERVICE"))
                .build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain apiChain(HttpSecurity http, DishDashProperties p, SecurityErrorWriter errors)
            throws Exception {
        PathPatternRequestMatcher.Builder paths = PathPatternRequestMatcher.withDefaults();
        RequestMatcher open = new OrRequestMatcher(java.util.stream.Stream.concat(
                        java.util.stream.Stream.of("/health/**", "/error", "/v3/api-docs/**"),
                        p.security().publicPaths().stream())
                .<RequestMatcher>map(paths::matcher)
                .toList());
        // On a public route a stale token is ignored: an app refreshing its session often still sends the old one.
        DefaultBearerTokenResolver standard = new DefaultBearerTokenResolver();
        BearerTokenResolver resolver = req -> open.matches(req) ? null : standard.resolve(req);
        return stateless(http, errors)
                .authorizeHttpRequests(
                        a -> a.requestMatchers(open).permitAll().anyRequest().authenticated())
                .oauth2ResourceServer(o -> o.bearerTokenResolver(resolver)
                        .authenticationEntryPoint(errors)
                        .accessDeniedHandler(errors)
                        .jwt(j -> j.jwtAuthenticationConverter(new JwtToUserConverter()))
                        .withObjectPostProcessor(new ObjectPostProcessor<BearerTokenAuthenticationFilter>() {
                            @Override
                            public <O extends BearerTokenAuthenticationFilter> O postProcess(O filter) {
                                var onFailure = new AuthenticationEntryPointFailureHandler(errors);
                                onFailure.setRethrowAuthenticationServiceException(false); // 503, see SecurityErrorWriter
                                filter.setAuthenticationFailureHandler(onFailure);
                                return filter;
                            }
                        }))
                .build();
    }

    /** No cookies, so no sessions and nothing for CSRF to protect. CORS is the gateway's job. */
    private static HttpSecurity stateless(HttpSecurity http, SecurityErrorWriter errors) throws Exception {
        return http.csrf(AbstractHttpConfigurer::disable)
                .cors(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(e -> e.authenticationEntryPoint(errors).accessDeniedHandler(errors));
    }
}
