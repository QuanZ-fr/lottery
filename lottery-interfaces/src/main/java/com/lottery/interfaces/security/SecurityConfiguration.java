package com.lottery.interfaces.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

/**
 * Three filter chains, checked in order:
 * <ol>
 *     <li>{@code /ops/**}: operations console, HTTP Basic with one configured operator</li>
 *     <li>{@code /api/**}: draw API, stateless bearer JWT (HS256) whose subject is the user id</li>
 *     <li>everything else: health check and API docs are public, the rest is denied</li>
 * </ol>
 */
@Configuration
@EnableWebSecurity
public class SecurityConfiguration {

    @Bean
    @Order(1)
    SecurityFilterChain opsChain(HttpSecurity http, @Value("${lottery.ops.enabled:false}") boolean enabled) throws Exception {
        http.securityMatcher("/ops", "/ops/**");
        if (!enabled) {
            return http.authorizeHttpRequests(auth -> auth.anyRequest().denyAll()).build();
        }
        return http
                .authorizeHttpRequests(auth -> auth.anyRequest().hasRole("LOTTERY_OPS"))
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
        return http
                .securityMatcher("/api/**")
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Bearer tokens are not sent automatically by browsers, so CSRF protection is not needed here.
                .csrf(csrf -> csrf.disable())
                .build();
    }

    @Bean
    @Order(3)
    SecurityFilterChain defaultChain(HttpSecurity http) throws Exception {
        return http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .anyRequest().denyAll())
                .build();
    }

    @Bean
    JwtDecoder jwtDecoder(@Value("${lottery.security.jwt-secret}") String secret) {
        byte[] key = secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < 32) {
            throw new IllegalStateException("lottery.security.jwt-secret must be at least 32 bytes for HS256");
        }
        return NimbusJwtDecoder.withSecretKey(new SecretKeySpec(key, "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256).build();
    }

    @Bean
    UserDetailsService opsUsers(@Value("${lottery.ops.enabled:false}") boolean enabled,
                                @Value("${lottery.ops.username:}") String username,
                                @Value("${lottery.ops.password:}") String password) {
        if (!enabled) {
            return new InMemoryUserDetailsManager();
        }
        if (username.isBlank() || password.length() < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException(
                    "Set an operations username and a password of 12 or more characters (max 72 UTF-8 bytes)");
        }
        String encoded = "{bcrypt}" + new BCryptPasswordEncoder().encode(password);
        return new InMemoryUserDetailsManager(User.withUsername(username).password(encoded).roles("LOTTERY_OPS").build());
    }
}
