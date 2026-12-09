package com.lottery.interfaces.security;

import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoders;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Three filter chains, checked in order:
 *
 * <ol>
 *   <li>{@code /ops/**}: read-only operations page, HTTP Basic with one configured operator
 *   <li>{@code /api/**}: stateless bearer JWT whose subject is the user id; {@code /api/v1/admin/**} also needs the
 *       {@code lottery-admin} role
 *   <li>everything else: health checks, metrics and API docs are public, the rest is denied. The actuator
 *       endpoints are served on the management port ({@code management.server.port}), which must stay internal.
 * </ol>
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableConfigurationProperties(LotterySecurityProperties.class)
public class SecurityConfiguration {

    @Bean
    @Order(1)
    SecurityFilterChain opsChain(HttpSecurity http, @Value("${lottery.ops.enabled:false}") boolean enabled)
            throws Exception {
        http.securityMatcher("/ops", "/ops/**");
        if (!enabled) {
            return http.authorizeHttpRequests(auth -> auth.anyRequest().denyAll())
                    .build();
        }
        return http.authorizeHttpRequests(auth -> auth.anyRequest().hasRole("LOTTERY_OPS"))
                .httpBasic(basic -> basic.realmName("Lottery Operations"))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .headers(headers -> headers.contentSecurityPolicy(csp -> csp.policyDirectives(
                        "default-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'")))
                .build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain apiChain(HttpSecurity http) throws Exception {
        JwtAuthenticationConverter authentication = new JwtAuthenticationConverter();
        authentication.setJwtGrantedAuthoritiesConverter(new RoleConverter());
        return http.securityMatcher("/api/**")
                .authorizeHttpRequests(auth -> auth.requestMatchers("/api/v1/admin/**")
                        .hasRole("LOTTERY_ADMIN")
                        .anyRequest()
                        .authenticated())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(authentication)))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Bearer tokens are not sent automatically by browsers, so CSRF protection is not needed here.
                .csrf(csrf -> csrf.disable())
                .build();
    }

    @Bean
    @Order(3)
    SecurityFilterChain defaultChain(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(auth -> auth.requestMatchers(
                                "/actuator/health/**",
                                "/actuator/info",
                                "/actuator/prometheus",
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html")
                        .permitAll()
                        .anyRequest()
                        .denyAll())
                .build();
    }

    @Bean
    JwtDecoder jwtDecoder(LotterySecurityProperties properties) {
        NimbusJwtDecoder decoder;
        OAuth2TokenValidator<Jwt> validator;
        if (properties.issuerUri() != null) {
            // Keycloak or any OpenID Connect provider: keys come from its JWKS endpoint and rotate without restart.
            String issuer = properties.issuerUri().toString();
            decoder = (NimbusJwtDecoder) JwtDecoders.fromIssuerLocation(issuer);
            validator = JwtValidators.createDefaultWithIssuer(issuer);
        } else {
            decoder = NimbusJwtDecoder.withSecretKey(new SecretKeySpec(secret(properties), "HmacSHA256"))
                    .macAlgorithm(MacAlgorithm.HS256)
                    .build();
            validator = JwtValidators.createDefault();
        }
        if (properties.audience() != null && !properties.audience().isBlank()) {
            validator = new DelegatingOAuth2TokenValidator<>(
                    validator,
                    new JwtClaimValidator<List<String>>(
                            "aud", audiences -> audiences != null && audiences.contains(properties.audience())));
        }
        decoder.setJwtValidator(validator);
        return decoder;
    }

    @Bean
    UserDetailsService opsUsers(
            @Value("${lottery.ops.enabled:false}") boolean enabled,
            @Value("${lottery.ops.username:}") String username,
            @Value("${lottery.ops.password:}") String password) {
        if (!enabled) {
            return new InMemoryUserDetailsManager();
        }
        if (username.isBlank() || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException(
                    "Set an operations username and a password of 12 or more characters (max 72 UTF-8 bytes)");
        }
        String encoded = "{bcrypt}" + new BCryptPasswordEncoder().encode(password);
        return new InMemoryUserDetailsManager(User.withUsername(username)
                .password(encoded)
                .roles("LOTTERY_OPS")
                .build());
    }

    private static byte[] secret(LotterySecurityProperties properties) {
        byte[] key = properties.jwtSecret() == null
                ? new byte[0]
                : properties.jwtSecret().getBytes(StandardCharsets.UTF_8);
        if (key.length < 32) {
            throw new IllegalStateException(
                    "Set lottery.security.issuer-uri, or lottery.security.jwt-secret with at least 32 bytes");
        }
        return key;
    }
}
