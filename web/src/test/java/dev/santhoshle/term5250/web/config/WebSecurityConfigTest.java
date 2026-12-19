package dev.santhoshle.term5250.web.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class WebSecurityConfigTest {

    private static WebAccessProperties access(String user, String password) {
        WebAccessProperties access = new WebAccessProperties();
        access.setUsername(user);
        access.setPassword(password);
        return access;
    }

    @Test
    void openAccessIsAllowedOnlyOnLoopback() {
        assertDoesNotThrow(() -> WebSecurityConfig.validate(access("", ""), "127.0.0.1"));
        assertDoesNotThrow(() -> WebSecurityConfig.validate(access("", ""), "localhost"));
        assertThrows(IllegalStateException.class, () -> WebSecurityConfig.validate(access("", ""), "0.0.0.0"));
        assertThrows(IllegalStateException.class, () -> WebSecurityConfig.validate(access("", ""), null));
        assertThrows(IllegalStateException.class, () -> WebSecurityConfig.validate(access("", ""), "192.168.1.20"));
    }

    @Test
    void aLoginAllowsAnyAddress() {
        assertDoesNotThrow(() -> WebSecurityConfig.validate(access("bob", "secret"), "0.0.0.0"));
    }

    @Test
    void aLoginNeedsBothParts() {
        assertThrows(IllegalStateException.class, () -> WebSecurityConfig.validate(access("bob", ""), "127.0.0.1"));
        assertThrows(IllegalStateException.class, () -> WebSecurityConfig.validate(access("", "secret"), "127.0.0.1"));
    }

    @Test
    void sessionLimitMustBePositive() {
        WebAccessProperties access = access("", "");
        access.setMaxSessions(0);

        assertThrows(IllegalStateException.class, () -> WebSecurityConfig.validate(access, "127.0.0.1"));
    }

    @Test
    void loopbackDetection() {
        assertTrue(WebSecurityConfig.isLoopback("::1"));
        assertFalse(WebSecurityConfig.isLoopback(" "));
    }
}
