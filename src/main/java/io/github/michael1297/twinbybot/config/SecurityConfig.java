package io.github.michael1297.twinbybot.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;

import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;

/**
 * Two doors. The phone's REST API under /api checks {@code X-Device-Token} itself ({@link DeviceTokenInterceptor}):
 * no session, no CSRF. The web pages use a form login whose password is the same device token; the browser keeps a
 * remember-me cookie, so the login survives a server restart. Actuator's health endpoint is open for monitoring.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    /** The only web user; the login form sends this name in a hidden field. */
    public static final String OWNER = "owner";

    private static final Duration REMEMBER_FOR = Duration.ofDays(30);

    @Bean
    @Order(1)
    SecurityFilterChain apiSecurity(HttpSecurity http) throws Exception {
        return http
                .securityMatcher("/api/**", "/actuator/**")
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(AbstractHttpConfigurer::disable)
                .build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain webSecurity(HttpSecurity http, UserDetailsService users, DeviceToken token) throws Exception {
        return http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/login", "/app.css", "/favicon.*", "/error").permitAll()
                        .anyRequest().authenticated())
                .formLogin(form -> form.loginPage("/login").permitAll())
                // Back to the page that asked for the login, without the "?continue" marker in its address.
                .requestCache(cache -> cache.requestCache(savedPageWithoutMarker()))
                // Signed with a key derived from the token: a new token signs everyone out.
                .rememberMe(remember -> remember
                        .key(DigestUtils.sha256Hex("twinby-remember-me:" + token.value()))
                        .alwaysRemember(true)
                        .tokenValiditySeconds((int) REMEMBER_FOR.toSeconds())
                        .userDetailsService(users))
                .logout(logout -> logout.logoutSuccessUrl("/login?logout"))
                .build();
    }

    private static HttpSessionRequestCache savedPageWithoutMarker() {
        HttpSessionRequestCache cache = new HttpSessionRequestCache();
        cache.setMatchingRequestParameterName(null);
        return cache;
    }

    @Bean
    UserDetailsService users(DeviceToken token, PasswordEncoder encoder) {
        return new InMemoryUserDetailsManager(User.withUsername(OWNER)
                .password(encoder.encode(token.value()))
                .roles("OWNER")
                .build());
    }

    /**
     * SHA-256 of the token, compared in constant time. Unsalted on purpose: the hash must be the same after a restart,
     * because the remember-me cookie is signed with it. The token is long and random, and the hash stays in memory.
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new PasswordEncoder() {
            @Override
            public String encode(CharSequence raw) {
                return DigestUtils.sha256Hex(raw.toString());
            }

            @Override
            public boolean matches(CharSequence raw, String encoded) {
                return raw != null && encoded != null && MessageDigest.isEqual(
                        encode(raw).getBytes(StandardCharsets.US_ASCII), encoded.getBytes(StandardCharsets.US_ASCII));
            }
        };
    }
}
