package dev.santhoshle.term5250.web.config;

import java.net.InetAddress;
import java.net.UnknownHostException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Access control for the web client.
 *
 * <p>The 5250 host still asks for its own credentials on the sign-on screen. This layer
 * decides who may reach the terminal at all: with {@code tn5250.web.username} and
 * {@code tn5250.web.password} set, every request needs HTTP Basic credentials. Without them
 * the app is open, which is only allowed while it listens on this computer alone.
 */
@Configuration
public class WebSecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(WebSecurityConfig.class);

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, WebAccessProperties access,
                                                    Environment environment) throws Exception {
        String address = environment.getProperty("server.address");
        validate(access, address);
        if (access.authEnabled() && !isLoopback(address) && !tlsConfigured(environment)) {
            log.warn("Login is required but this server is not using HTTPS: passwords travel in "
                + "clear text unless a TLS-terminating proxy sits in front. See the README.");
        }

        if (access.authEnabled()) {
            http.authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .httpBasic(Customizer.withDefaults());
        } else {
            http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        }
        // There are no state-changing HTTP endpoints (the terminal runs over a WebSocket,
        // which checks the Origin header), so there is nothing for a CSRF token to protect.
        http.csrf(csrf -> csrf.disable())
            .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()));
        return http.build();
    }

    /**
     * With no login the app trusts the network path (loopback), so it also checks the Host
     * header, which stops DNS rebinding from a web page. With a login the credentials do that.
     */
    @Bean
    public FilterRegistrationBean<LocalHostFilter> localHostFilter(WebAccessProperties access) {
        FilterRegistrationBean<LocalHostFilter> registration = new FilterRegistrationBean<>(new LocalHostFilter());
        registration.setEnabled(!access.authEnabled());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /** Defined always, so Spring Boot does not invent a user with a random password. */
    @Bean
    public UserDetailsService userDetailsService(WebAccessProperties access, PasswordEncoder encoder) {
        if (!access.authEnabled()) {
            return new InMemoryUserDetailsManager();
        }
        String password = access.getPassword();
        String stored = password.startsWith("{") ? password : encoder.encode(password);
        return new InMemoryUserDetailsManager(
            User.withUsername(access.getUsername()).password(stored).roles("USER").build());
    }

    /**
     * Refuses a configuration that would leave the terminal open to the network.
     *
     * @throws IllegalStateException with a message saying what to set
     */
    static void validate(WebAccessProperties access, String serverAddress) {
        boolean hasUser = !access.getUsername().isBlank();
        boolean hasPassword = !access.getPassword().isBlank();
        if (hasUser != hasPassword) {
            throw new IllegalStateException(
                "Set both tn5250.web.username and tn5250.web.password, or neither.");
        }
        if (!access.authEnabled() && !isLoopback(serverAddress)) {
            throw new IllegalStateException("The web client would be open to the network without a "
                + "login. Set tn5250.web.username and tn5250.web.password, or set "
                + "server.address=127.0.0.1 to listen on this computer only.");
        }
        if (access.getMaxSessions() < 1) {
            throw new IllegalStateException("tn5250.web.max-sessions must be at least 1.");
        }
    }

    static boolean isLoopback(String address) {
        if (address == null || address.isBlank()) {
            return false;
        }
        try {
            return InetAddress.getByName(address.trim()).isLoopbackAddress();
        } catch (UnknownHostException e) {
            return false;
        }
    }

    private static boolean tlsConfigured(Environment environment) {
        boolean enabled = environment.getProperty("server.ssl.enabled", Boolean.class, true);
        return enabled && (environment.getProperty("server.ssl.key-store") != null
            || environment.getProperty("server.ssl.bundle") != null);
    }
}
