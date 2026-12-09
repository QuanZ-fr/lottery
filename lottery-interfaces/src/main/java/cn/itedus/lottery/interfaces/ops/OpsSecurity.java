package cn.itedus.lottery.interfaces.ops;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class OpsSecurity {

    @Bean
    UserDetailsService opsUsers(@Value("${lottery.ops.enabled:false}") boolean enabled,
                               @Value("${lottery.ops.username:}") String username,
                               @Value("${lottery.ops.password:}") String password) {
        if (!enabled) {
            return new InMemoryUserDetailsManager();
        }
        if (username.trim().isEmpty() || password.length() < 12
                || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException("Set an operations username and a password of 12 or more characters (max 72 UTF-8 bytes)");
        }

        String encoded = "{bcrypt}" + new BCryptPasswordEncoder().encode(password);
        return new InMemoryUserDetailsManager(User.withUsername(username).password(encoded).roles("LOTTERY_OPS").build());
    }

    @Bean
    SecurityFilterChain opsFilterChain(HttpSecurity http,
                                      @Value("${lottery.ops.enabled:false}") boolean enabled) throws Exception {
        http.requestMatchers().antMatchers("/ops", "/ops/**");
        if (!enabled) {
            http.authorizeRequests().anyRequest().permitAll();
            return http.build();
        }

        http.authorizeRequests().anyRequest().hasRole("LOTTERY_OPS");
        http.httpBasic().realmName("Lottery Operations");
        http.sessionManagement().sessionCreationPolicy(SessionCreationPolicy.STATELESS);
        http.requestCache().disable();
        http.headers().contentSecurityPolicy("default-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'");
        return http.build();
    }
}
